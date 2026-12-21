/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test

import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.impl.PsiFileFactoryImpl
import kotlinx.coroutines.runBlocking
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.idea.KotlinLanguage
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtScript
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptDiagnosticsMessageCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerIsolated
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerWithEnvironmentFactory
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.failure
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.reporter
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.resolve.ScriptLightVirtualFile
import org.jetbrains.kotlin.scripting.scriptFileName
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.tryConstructClassFromStringArgs
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.reflect.KClass
import kotlin.script.experimental.api.CompiledScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.api.asSuccess
import kotlin.script.experimental.api.onSuccess
import kotlin.script.experimental.api.valueOr
import kotlin.script.experimental.api.with
import kotlin.script.experimental.host.FileBasedScriptSource
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.getMergedScriptText
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.jvm
import kotlin.test.assertEquals

const val NUM_4_LINE = "num: 4"

const val FIB_SCRIPT_OUTPUT_TAIL =
    """
fib(1)=1
fib(0)=1
fib(2)=2
fib(1)=1
fib(3)=3
fib(1)=1
fib(0)=1
fib(2)=2
fib(4)=5
"""

fun captureOut(body: () -> Unit): String {
    val outStream = ByteArrayOutputStream()
    val prevOut = System.out
    System.setOut(PrintStream(outStream))
    try {
        body()
    } finally {
        System.out.flush()
        System.setOut(prevOut)
    }
    return outStream.toString()
}

fun String.linesSplitTrim() =
    split('\n', '\r').map(String::trim).filter(String::isNotBlank)

fun assertEqualsTrimmed(expected: String, actual: String) =
    assertEquals(expected.linesSplitTrim(), actual.linesSplitTrim())

// TODO: rewrite tests to avoid emulated old behavior
fun compileScript(
    script: SourceCode,
    scriptDefinition: ScriptDefinition,
    hostConfiguration: ScriptingHostConfiguration = defaultJvmScriptingHostConfiguration,
    parentClassLoader: ClassLoader? = null,
    messageCollector: MessageCollector? = null,
): Pair<KClass<*>?, ExitCode> {
    val compileResult =
        ScriptJvmK2CompilerIsolated(hostConfiguration).compile(script, scriptDefinition.compilationConfiguration)
    for (report in compileResult.reports) {
        messageCollector?.reporter(report.severity, report.render(withSeverity = false))
    }

    return loadScriptClass(compileResult, scriptDefinition, parentClassLoader)
}

/**
 * Compiles the [script] as the CLI does: with the script definitions and the classpath of the [configuration], to which the scripting
 * plugin must be loaded.
 */
fun compileScript(
    script: SourceCode,
    configuration: CompilerConfiguration,
    parentClassLoader: ClassLoader? = null,
): Pair<KClass<*>?, ExitCode> {
    val scriptDefinition = configuration.getCompilerExtensions(ScriptDefinitionProvider).firstOrNull()?.findDefinition(script)
        ?: return null to ExitCode.COMPILATION_ERROR
    val compileResult = JvmCompilerEnvironmentFactory(configuration).use {
        ScriptJvmK2CompilerWithEnvironmentFactory(it).compile(script, scriptDefinition.compilationConfiguration)
    }
    @OptIn(MessageCollectorAccess::class)
    val messageCollector = configuration.messageCollector
    for (report in compileResult.reports) {
        messageCollector.reporter(report.severity, report.render(withSeverity = false))
    }
    return loadScriptClass(compileResult, scriptDefinition, parentClassLoader)
}

private fun loadScriptClass(
    compileResult: ResultWithDiagnostics<CompiledScript>,
    scriptDefinition: ScriptDefinition,
    parentClassLoader: ClassLoader?,
): Pair<KClass<*>?, ExitCode> {
    val compiledScript = compileResult.onSuccess {
        runBlocking {
            it.getClass(scriptDefinition.evaluationConfiguration.with {
                jvm {
                    baseClassLoader(parentClassLoader)
                }
            })
        }
    }.valueOr {
        return null to ExitCode.COMPILATION_ERROR
    }
    return compiledScript to ExitCode.OK
}

// TODO: rewrite tests to avoid emulated old behavior
fun compileAndExecuteScript(
    script: SourceCode,
    scriptDefinition: ScriptDefinition,
    scriptArgs: List<String>,
    hostConfiguration: ScriptingHostConfiguration = defaultJvmScriptingHostConfiguration,
    messageCollector: MessageCollector? = null,
): ExitCode {
    val compileResult = compileScript(script, scriptDefinition, hostConfiguration, messageCollector = messageCollector)
    val compiled = compileResult.first
    val code = compileResult.second

    if (compiled == null || code != ExitCode.OK) return code

    val instance = tryConstructClassFromStringArgs(compiled.java, scriptArgs) ?: when {
        scriptArgs.isEmpty() -> compiled.java.constructors.singleOrNull { it.parameterCount == 0 }?.newInstance()
        else -> null
    }
    return if (instance != null) ExitCode.OK else ExitCode.INTERNAL_ERROR
}

/**
 * Makes a PSI [KtFile] of the [script] on the [project], reporting a failure to the [messageCollector] if the script
 * text cannot be represented as a PSI file containing a script.
 */
fun makeScriptKtFile(
    script: SourceCode,
    scriptCompilationConfiguration: ScriptCompilationConfiguration,
    project: Project,
    messageCollector: ScriptDiagnosticsMessageCollector,
): ResultWithDiagnostics<KtFile> {
    val psiFileFactory: PsiFileFactoryImpl = PsiFileFactory.getInstance(project) as PsiFileFactoryImpl
    val scriptText = getMergedScriptText(script, scriptCompilationConfiguration)
    val virtualFile = ScriptLightVirtualFile(
        script.scriptFileName(script, scriptCompilationConfiguration),
        (script as? FileBasedScriptSource)?.file?.path,
        scriptText
    )
    val ktFile = psiFileFactory.trySetupPsiForFile(virtualFile, KotlinLanguage.INSTANCE, true, false) as KtFile?
    return when {
        ktFile == null -> failure(script, messageCollector, "Unable to make PSI file from script")
        ktFile.declarations.firstIsInstanceOrNull<KtScript>() == null -> failure(script, messageCollector, "Not a script file")
        else -> ktFile.asSuccess()
    }
}
