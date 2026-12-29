/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin

import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.defaultExtensionForScripts
import org.jetbrains.kotlin.cli.common.extensions.ScriptEvaluationExtension
import org.jetbrains.kotlin.cli.common.freeArgsForScript
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocation
import org.jetbrains.kotlin.cli.common.scriptMode
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors.CheckDiagnosticCollector
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.compiler.plugin.tryApplyPluginConfigurationUpdates
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.cli.reportException
import org.jetbrains.kotlin.cli.reportInfo
import org.jetbrains.kotlin.cli.reportLog
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.expressionToEvaluate
import org.jetbrains.kotlin.scripting.configuration.ScriptingConfigurationKeys
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import java.io.File
import java.io.Serializable
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.FileScriptSource
import kotlin.script.experimental.host.StringScriptSource
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.impl.internalScriptingRunSuspend
import kotlin.script.experimental.jvm.util.renderError

abstract class AbstractScriptEvaluationExtension : ScriptEvaluationExtension {

    abstract fun setupScriptConfiguration(configuration: CompilerConfiguration)

    abstract fun createScriptEvaluator(): ScriptEvaluator

    abstract fun createScriptCompiler(
        environmentFactory: JvmCompilerEnvironmentFactory,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ScriptCompilerProxy

    protected abstract fun ScriptEvaluationConfiguration.Builder.platformEvaluationConfiguration()

    override fun eval(configuration: CompilerConfiguration): ExitCode =
        JvmCompilerEnvironmentFactory(configuration).use { environmentFactory ->
            // the plugins discover the script definitions; the project environment updates the configuration if a plugin needs it,
            // so it must exist before anything is built from the configuration
            if (!configuration.tryApplyPluginConfigurationUpdates()) {
                environmentFactory.coreProjectEnvironment
            }
            eval(
                configuration,
                configuration.defaultExtensionForScripts,
                configuration.expressionToEvaluate,
                configuration.scriptMode,
                configuration.freeArgsForScript,
            ) { scriptCompilationConfiguration ->
                createScriptCompiler(environmentFactory, scriptCompilationConfiguration)
            }
        }

    private fun eval(
        configuration: CompilerConfiguration,
        defaultScriptExtensionFromArguments: String?,
        expressionToEvaluate: String?,
        scriptMode: Boolean,
        freeArgs: List<String>,
        createScriptCompiler: (ScriptCompilationConfiguration) -> ScriptCompilerProxy,
    ): ExitCode {
        val scriptDefinitionProvider = configuration.getCompilerExtensions(ScriptDefinitionProvider).firstOrNull()
        if (scriptDefinitionProvider == null) {
            configuration.report(CliDiagnostics.SCRIPTING_ERROR, "Unable to process the script, scripting plugin is not configured")
            return ExitCode.COMPILATION_ERROR
        }

        setupScriptConfiguration(configuration)

        val defaultScriptExtension = defaultScriptExtensionFromArguments?.let { if (it.startsWith('.')) it else ".$it" }

        val script = when {
            expressionToEvaluate != null -> {
                StringScriptSource(expressionToEvaluate, "script${defaultScriptExtension ?: ".kts"}")
            }
            scriptMode -> {
                val scriptFile = File(freeArgs.first()).normalize()

                fun invalidScript(error: String): ExitCode {
                    val extensionHint =
                        if (configuration.get(ScriptingConfigurationKeys.SCRIPT_DEFINITIONS)
                                ?.let { it.size == 1 && it.first().isDefault } == true
                        ) " (.kts)"
                        else ""
                    configuration.report(
                        CliDiagnostics.SCRIPTING_ERROR,
                        "$error; Specify path to the script file$extensionHint as the first argument"
                    )
                    return ExitCode.COMPILATION_ERROR
                }

                if (!scriptFile.exists()) return invalidScript("Script file not found: $scriptFile")

                if (scriptFile.isDirectory) return invalidScript("Script argument points to a directory: $scriptFile")

                var script = scriptFile.toScriptSource().takeIf {
                    scriptDefinitionProvider.isScript(it)
                }
                if (script == null && defaultScriptExtension != null) {
                    script = ExplicitlyNamedFileScriptSource(
                        scriptFile.name.removeSuffix(".kts") + defaultScriptExtension, scriptFile
                    ).takeIf {
                        scriptDefinitionProvider.isScript(it)
                    }
                }
                script ?: return invalidScript("Unrecognized script type: ${scriptFile.name}")
            }
            else -> {
                configuration.report(
                    CliDiagnostics.SCRIPTING_ERROR,
                    "Illegal set of arguments: either -script or -expression arguments expected at this point"
                )
                return ExitCode.COMPILATION_ERROR
            }
        }

        if (CheckDiagnosticCollector.checkHasErrorsAndReportToMessageCollector(configuration)) return ExitCode.COMPILATION_ERROR

        val definition = scriptDefinitionProvider.findDefinition(script) ?: scriptDefinitionProvider.getDefaultDefinition()

        val scriptCompilationConfiguration = definition.compilationConfiguration

        val scriptArgs =
            if (scriptMode) freeArgs.subList(1, freeArgs.size)
            else freeArgs

        val evaluationConfiguration = definition.evaluationConfiguration.with {
            constructorArgs(scriptArgs.toTypedArray())
            platformEvaluationConfiguration()

        }
        val scriptCompiler = createScriptCompiler(scriptCompilationConfiguration)
        return doEval(script, scriptCompiler, scriptCompilationConfiguration, evaluationConfiguration, configuration)
    }

    private fun doEval(
        script: SourceCode,
        scriptCompiler: ScriptCompilerProxy,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
        evaluationConfiguration: ScriptEvaluationConfiguration,
        configuration: CompilerConfiguration,
    ): ExitCode {

        @Suppress("DEPRECATION_ERROR")
        return internalScriptingRunSuspend {
            val compiledScript = scriptCompiler.compile(script, scriptCompilationConfiguration).valueOr {
                val lines = if (it.reports.isEmpty()) null else script.text.lines()
                for (report in it.reports) {
                    val location = report.location
                    val sourcePath = report.sourcePath
                    configuration.report(
                        report.severity,
                        report.render(withSeverity = false, withLocation = location == null || sourcePath == null),
                        if (location != null && sourcePath != null) {
                            CompilerMessageLocation.create(
                                sourcePath,
                                location.start.line, location.start.col,
                                lines?.getOrNull(location.start.line - 1)
                            )
                        } else null
                    )
                }
                return@internalScriptingRunSuspend ExitCode.COMPILATION_ERROR
            }

            val evalResult = createScriptEvaluator().invoke(compiledScript, evaluationConfiguration).valueOr {
                for (report in it.reports) {
                    configuration.report(report.severity, report.render(withSeverity = false), null)
                }
                return@internalScriptingRunSuspend ExitCode.INTERNAL_ERROR
            }

            when (evalResult.returnValue) {
                is ResultValue.Value -> {
                    println((evalResult.returnValue as ResultValue.Value).value)
                    ExitCode.OK
                }
                is ResultValue.Error -> {
                    val errorValue = evalResult.returnValue as ResultValue.Error
                    errorValue.renderError(System.err)
                    ExitCode.SCRIPT_EXECUTION_ERROR
                }
                else -> ExitCode.OK
            }
        }
    }
}

fun CompilerConfiguration.report(
    severity: ScriptDiagnostic.Severity,
    message: String,
    compilerMessageLocation: CompilerMessageLocation?,
) {
    when (severity) {
        ScriptDiagnostic.Severity.DEBUG -> reportLog(message, compilerMessageLocation)
        ScriptDiagnostic.Severity.INFO -> reportInfo(message, compilerMessageLocation)
        ScriptDiagnostic.Severity.WARNING -> report(CliDiagnostics.SCRIPTING_WARNING, message, compilerMessageLocation)
        ScriptDiagnostic.Severity.ERROR -> report(CliDiagnostics.SCRIPTING_ERROR, message, compilerMessageLocation)
        ScriptDiagnostic.Severity.FATAL -> reportException(message, compilerMessageLocation)
    }
}

open class ExplicitlyNamedFileScriptSource(
    override val name: String, file: File, preloadedText: String? = null
) : FileScriptSource(file, preloadedText), Serializable {

    companion object {
        @JvmStatic
        private val serialVersionUID = 0L
    }
}
