/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.environment.setIdeaIoUseFallback
import java.io.File
import kotlin.system.exitProcess

/**
 * Entry point of the multi-unit hot compiler daemon.
 *
 * Usage:
 * ```
 * java ... org.jetbrains.kotlin.hot.HotProjectMainKt \
 *   --hot-project=<descriptor.json> \
 *   [--hot-koder=http://localhost:8090] [--hot-status=<file>] [--hot-control=<file>] \
 *   [--hot-work=<dir>] [--hot-host=<addr>] [--hot-debounce=<ms>] [--hot-poll=<ms>] [--hot-once]
 * ```
 *
 * The descriptor ([HotProjectDescriptor]) declares the library registry, one compilation
 * unit per compiler invocation (full `kotlinc` argument lists) and the inter-unit
 * dependency edges. The daemon:
 *
 *  1. builds ONE project environment over the union classpath (each library is parsed
 *     once and lives in memory for the whole daemon lifetime),
 *  2. creates one [HotUnitSession] per unit with resident library tiers shared across
 *     units with the same library set,
 *  3. runs one cold wave: every unit compiles top-to-bottom; each green unit's classes
 *     are committed to its output directory (which downstream units compile against)
 *     and its KIR artifact is pushed to the running KoDeR application, if one is targeted,
 *  4. watches all units' sources; a change runs a wave over the changed unit and — when
 *     an upstream output actually changed — its dependents,
 *  5. serves the control API: source submission (whole files or unified diffs), library
 *     load/unload, unit descriptor replacement, per-unit or whole-project compiles.
 */
fun main(rawArgs: Array<String>) {
    val parsedOptions = HotOptions.parse(rawArgs)
    val options = parsedOptions.first
    val strayCompilerArgs = parsedOptions.second
    val projectFile = options.projectFile ?: run {
        System.err.println("[hot] --hot-project=<descriptor.json> is required")
        exitProcess(ExitCode.COMPILATION_ERROR.code)
    }
    if (strayCompilerArgs.isNotEmpty()) {
        System.err.println(
            "[hot] unexpected arguments outside --hot-* options: ${strayCompilerArgs.joinToString(" ")} " +
                    "(in multi-unit mode every compiler argument lives in the descriptor's unit \"args\")",
        )
        exitProcess(ExitCode.COMPILATION_ERROR.code)
    }

    // The application environment (PSI, jar file systems) is a process-wide singleton; pinning
    // it keeps it alive for the whole daemon instead of tearing it down between compiles.
    System.setProperty("kotlin.environment.keepalive", "true")
    setIdeaIoUseFallback()

    val descriptor = try {
        readHotProjectDescriptor(projectFile)
    } catch (t: Throwable) {
        System.err.println("[hot] malformed descriptor ${projectFile.absolutePath}: $t")
        exitProcess(ExitCode.COMPILATION_ERROR.code)
    }

    val workRoot = options.workDir
        ?: projectFile.absoluteFile.parentFile?.resolve("hot-work")
        ?: File("hot-work")
    workRoot.mkdirs()

    val rootDisposable = Disposer.newDisposable("hot-project-daemon")
    try {
        val session = try {
            HotProjectSession(descriptor, workRoot, rootDisposable)
        } catch (t: Throwable) {
            System.err.println("[hot] cannot start the hot project: $t")
            t.printStackTrace()
            exitProcess(ExitCode.COMPILATION_ERROR.code)
        }
        session.pushTarget.url = options.koderUrl

        // Transactions are serialized: the watch loop and every control endpoint share one lock.
        val transactionLock = Any()
        fun runWave(dirty: Set<String> = emptySet(), force: Boolean = false): String = synchronized(transactionLock) {
            val doc = session.compileWave(dirty, force)
            options.statusFile?.writeText(doc + "\n")
            doc
        }

        var controlServer: HotControlServer? = null
        if (options.controlFile != null && !options.once) {
            controlServer = HotControlServer.start(
                status = session::statusJson,
                compileNow = { runWave(force = true) },
                pushTarget = session.pushTarget,
                portFile = options.controlFile,
                onExit = {
                    System.err.println("[hot] exit requested via control API")
                    exitProcess(ExitCode.OK.code)
                },
                host = options.host ?: "127.0.0.1",
                // a new target is a NEW RECEIVER: the app process behind the URL starts
                // from the KIR files on disk and has seen nothing the daemon pushed to
                // earlier receivers, so the per-unit "already pushed" dedup must reset
                onTargetChanged = { session.resetPushedArtifacts() },
                extraRoutes = controlRoutes(session) { dirty, force -> runWave(dirty, force) },
            )
        }

        val watchRoots = session.units.values.associate { it.descriptor.name to it.watchRoots }
        val watcher = MultiSourceWatcher(watchRoots, options.debounceMs, options.pollMs)

        val cold = runWave(force = true)
        if (""""state":"RED"""" in cold) {
            if (options.once) exitProcess(ExitCode.COMPILATION_ERROR.code)
            System.err.println("[hot] cold wave failed — watching for fixes")
        }

        if (options.once) {
            exitProcess(if (""""state":"GREEN"""" in cold) ExitCode.OK.code else ExitCode.COMPILATION_ERROR.code)
        }

        System.err.println(
            "[hot] watching ${watchRoots.values.sumOf { it.size }} source root(s) of ${session.units.size} unit(s); " +
                    "debounce=${options.debounceMs}ms; control=${controlServer?.let { "on" } ?: "off"}",
        )
        while (true) {
            val changed = watcher.awaitChange()
            val pretty = changed.entries.joinToString { entry ->
                "${entry.key}: ${entry.value.joinToString { path -> path.substringAfterLast('/') }}"
            }
            System.err.println("[hot] change detected: $pretty")
            runWave(dirty = changed.keys)
        }
    } finally {
        Disposer.dispose(rootDisposable)
    }
}

/**
 * The multi-unit control routes: source submission (whole file or unified diff), the
 * library registry (load/unload), unit replacement/removal, and the unit listing.
 * Handlers that recompile use [wave] so transactions serialize with the watch loop.
 */
private fun controlRoutes(
    session: HotProjectSession,
    wave: (Set<String>, Boolean) -> String,
): List<HotControlRoute> {
    @Suppress("UNCHECKED_CAST")
    fun body(exchange: com.sun.net.httpserver.HttpExchange): Map<String, Any?> = try {
        HotJson.parse(exchange.requestBody.bufferedReader().readText()) as? Map<String, Any?>
            ?: emptyMap()
    } catch (t: Throwable) {
        throw IllegalArgumentException("Malformed JSON body: $t")
    }

    fun errorMessage(t: Throwable): String = HotJson.write(mapOf("error" to (t.message ?: t.toString())))

    fun respond(block: () -> String): String = try {
        block()
    } catch (t: Throwable) {
        System.err.println("[hot] control: $t")
        errorMessage(t)
    }

    return listOf(
        HotControlRoute("/hot/source") { exchange ->
            respond {
                val doc = body(exchange)
                val path = doc["path"] as? String ?: error("Provide \"path\"")
                val unit = doc["unit"] as? String
                val content = doc["content"] as? String
                val patch = doc["patch"] as? String
                when (unit) {
                    null -> {
                        val owner = session.submitSource(path, content, patch)
                        wave(setOf(owner), false)
                    }
                    else -> {
                        require(path.startsWith("/")) { "\"path\" must be absolute when \"unit\" is given" }
                        require(session.owningUnits(path) == listOf(unit)) {
                            "Unit '$unit' does not own '$path' (owners: ${session.owningUnits(path)})"
                        }
                        session.submitSource(path, content, patch)
                        wave(setOf(unit), false)
                    }
                }
            }
        },
        HotControlRoute("/hot/library/load") { exchange ->
            respond {
                val doc = body(exchange)
                session.loadLibrary(doc["path"] as? String ?: error("Provide \"path\""))
            }
        },
        HotControlRoute("/hot/library/unload") { exchange ->
            respond {
                val doc = body(exchange)
                val affected = session.unloadLibrary(doc["path"] as? String ?: error("Provide \"path\""))
                if (affected.isNotEmpty()) wave(affected, false) else session.statusJson()
            }
        },
        HotControlRoute("/hot/units") { exchange ->
            respond {
                when (exchange.requestMethod) {
                    "GET" -> HotJson.write(
                        mapOf(
                            "units" to session.units.values.map { unit ->
                                mapOf(
                                    "name" to unit.descriptor.name,
                                    "dependsOn" to unit.descriptor.dependsOn,
                                    "watchRoots" to unit.watchRoots.map { it.absolutePath },
                                    "outputDir" to unit.outputDir.absolutePath,
                                )
                            },
                        ),
                    )
                    "POST", "PUT" -> {
                        val doc = body(exchange)
                        val name = doc["name"] as? String ?: error("Provide \"name\"")
                        val remove = doc["remove"] as? Boolean ?: false
                        val affected = if (remove) {
                            session.removeUnit(name)
                        } else {
                            val args = doc["args"] as? List<*> ?: error("Provide \"args\" (the unit's compiler arguments)")
                            val dependsOn = (doc["dependsOn"] as? List<*>).orEmpty().map { it.toString() }
                            session.replaceUnit(name, args.map { it.toString() }, dependsOn)
                        }
                        if (affected.isNotEmpty()) wave(affected, false) else session.statusJson()
                    }
                    else -> error("Unsupported method ${exchange.requestMethod}")
                }
            }
        },
    )
}
