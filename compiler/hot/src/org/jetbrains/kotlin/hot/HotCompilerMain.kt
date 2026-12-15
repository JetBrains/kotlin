/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.hasFatalError
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.arguments.reportCliArgumentFatalDiagnostics
import org.jetbrains.kotlin.cli.common.environment.setIdeaIoUseFallback
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmConfigurationPipelinePhase
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.config.Services
import java.io.File
import kotlin.system.exitProcess

/**
 * Entry point of the hot compiler daemon.
 *
 * Usage (all `kotlinc` arguments plus the daemon's own `--hot-*` options):
 *
 * ```
 * java ... org.jetbrains.kotlin.hot.HotCompilerMain \
 *   <sources> -cp <classpath> -module-name <name> \
 *   -Xplugin=<kodee-plugin.jar> -P plugin:kodee:output-dir=<dir> \
 *   [--hot-koder=http://localhost:8090] [--hot-status=<file>] \
 *   [--hot-control=<file>] [--hot-debounce=<ms>] [--hot-poll=<ms>] [--hot-once]
 * ```
 *
 * The daemon performs one cold compile (full feature parity with `kotlinc`: the very same
 * configuration phase loads plugins and options), keeps the environment and library sessions
 * resident, and then recompiles on every source change. Green transactions push the compiler
 * plugin's artifact (e.g. a KIR dump) to the running KoDeR application; red transactions keep
 * the previous green state and wait for the next edit.
 */
fun main(rawArgs: Array<String>) {
    val parsed = HotOptions.parse(rawArgs)
    val options = parsed.first
    val compilerArgs = parsed.second

    val arguments = K2JVMCompilerArguments()
    parseCommandLineArguments(compilerArgs, arguments)
    if (arguments.diagnostics.hasFatalError) {
        val collector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, arguments.verbose)
        collector.reportCliArgumentFatalDiagnostics(arguments.diagnostics)
        exitProcess(ExitCode.COMPILATION_ERROR.code)
    }

    // The application environment (PSI, jar file systems) is a process-wide singleton; pinning
    // it keeps it alive for the whole daemon instead of tearing it down between compiles.
    System.setProperty("kotlin.environment.keepalive", "true")
    setIdeaIoUseFallback()

    val messageCollector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, arguments.verbose)
    val performanceManager = K2JVMCompiler().defaultPerformanceManager.apply {
        detailedPerf = arguments.detailedPerf
    }

    val rootDisposable = Disposer.newDisposable("hot-compiler-daemon")
    try {
        val argumentsArtifact = ArgumentsPipelineArtifact(
            arguments,
            Services.EMPTY,
            rootDisposable,
            GroupingMessageCollector(messageCollector, arguments.allWarningsAsErrors, arguments.reportAllWarnings),
            performanceManager,
        )
        val configurationArtifact = JvmConfigurationPipelinePhase.executePhaseIsolatedWithActions(argumentsArtifact)
            ?: exitProcess(ExitCode.COMPILATION_ERROR.code)

        val configuration = configurationArtifact.configuration
        val session = HotCompilerSession(
            configuration,
            rootDisposable,
            resolveArtifactFile(arguments, configuration),
            messageCollectorFactory = {
                GroupingMessageCollector(
                    PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, arguments.verbose),
                    arguments.allWarningsAsErrors,
                    arguments.reportAllWarnings,
                )
            },
        )
        val pushTarget = HotPushTarget(options.koderUrl)

        // Transactions are serialized: the watch loop and the control server's compile
        // endpoint share one lock, so two concurrent triggers can never interleave.
        val transactionLock = Any()
        var lastResult: HotResult? = null
        var lastPush: PushOutcome? = null
        fun runTransaction(): HotResult = synchronized(transactionLock) {
            val result = session.compileOnce()
            lastResult = result
            lastPush = if (result.isGreen) pushArtifact(result, pushTarget) else null
            report(result, lastPush, options)
            result
        }
        fun statusJson(): String = lastResult?.toJson(lastPush)
            ?: """{"generation":0,"state":"COLD","ms":0,"errors":0,"pushed":false}"""

        val controlServer = options.controlFile?.takeIf { !options.once }?.let { controlFile ->
            HotControlServer.start(
                status = ::statusJson,
                compileNow = { runTransaction(); statusJson() },
                pushTarget = pushTarget,
                portFile = controlFile,
                onExit = {
                    System.err.println("[hot] exit requested via control API")
                    exitProcess(ExitCode.OK.code)
                },
            )
        }

        val watcher = SourceWatcher(session.watchRoots, options.debounceMs, options.pollMs)

        val cold = runTransaction()
        if (!cold.isGreen) {
            // A red cold start is a broken project: report and let the user fix it, unless
            // watching is on and they want the daemon to wait for fixes.
            if (options.once) exitProcess(ExitCode.COMPILATION_ERROR.code)
            System.err.println("[hot] cold compile failed — watching for fixes")
        }

        if (options.once) {
            exitProcess(if (cold.isGreen) ExitCode.OK.code else ExitCode.COMPILATION_ERROR.code)
        }

        System.err.println("[hot] watching ${session.watchRoots.size} source roots; debounce=${options.debounceMs}ms")
        while (true) {
            val changed = watcher.awaitChange()
            System.err.println("[hot] change detected: ${changed.joinToString(", ")}")
            runTransaction()
        }
    } finally {
        Disposer.dispose(rootDisposable)
    }
}

private fun report(result: HotResult, push: PushOutcome?, options: HotOptions) {
    System.err.println(
        "[hot] #${result.generation} ${result.state.name} in ${result.durationMs} ms" +
                (result.artifact?.let { ", artifact ${it.path}" } ?: "") +
                (if (result.errors > 0) ", ${result.errors} error(s)" else "")
    )
    if (push != null && push.reloadMs != null) {
        System.err.println(
            "[hot] reload: ${push.reloadMs} ms in the VM " +
                    "(${push.functionsSwapped} fun(s) swapped, ${push.classesReshaped} class(es) reshaped, " +
                    "${push.instancesMigrated} instance(s) migrated); " +
                    "round trip ${result.durationMs + push.pushMs} ms"
        )
    }
    options.statusFile?.writeText(result.toJson(push) + "\n")
}

/**
 * Delivers a green artifact to the running KoDeR application (when one is targeted):
 * retries briefly, and reports the wall time of the whole push phase — including
 * any retries — plus the reload report of the successful attempt.
 */
private fun pushArtifact(result: HotResult, pushTarget: HotPushTarget): PushOutcome? {
    val artifact = result.artifact ?: run {
        System.err.println("[hot] green but no KIR artifact found — is the koder plugin's output-dir configured?")
        return null
    }
    val url = pushTarget.url ?: return null
    val bridge = KoderBridge(url)
    val startedAt = System.currentTimeMillis()
    var outcome = bridge.push(artifact)
    var attempts = 0
    while (!outcome.ok && attempts < 3) {
        Thread.sleep(500)
        attempts++
        outcome = bridge.push(artifact)
    }
    if (!outcome.ok) return outcome
    return PushOutcome(
        ok = true,
        pushMs = System.currentTimeMillis() - startedAt,
        reloadMs = outcome.reloadMs,
        functionsSwapped = outcome.functionsSwapped,
        classesReshaped = outcome.classesReshaped,
        instancesMigrated = outcome.instancesMigrated,
    )
}

/**
 * Computes the artifact file the koder plugin is expected to write: output directory from the
 * `plugin:kodee:output-dir` option (with the `KODEE_DUMP_DIR` env fallback; the pre-rename
 * `koder` spellings are still accepted), file name from the
 * module name, sanitized exactly like the dumper sanitizes the IR module fragment name.
 */
internal fun resolveArtifactFile(arguments: K2JVMCompilerArguments, configuration: org.jetbrains.kotlin.config.CompilerConfiguration): File? {
    val outputDir = arguments.pluginOptions
        .firstOrNull { it.startsWith("plugin:kodee:output-dir=") || it.startsWith("plugin:koder:output-dir=") }
        ?.substringAfter('=')
        ?: System.getenv("KODEE_DUMP_DIR")
        ?: System.getenv("KODER_DUMP_DIR")
        ?: return null
    val moduleName = sanitizeModuleName(configuration.moduleName ?: return null)
    return File(outputDir, "$moduleName.kir")
}

internal fun sanitizeModuleName(name: String): String = name.replace(Regex("[^A-Za-z0-9_+-]"), "")
