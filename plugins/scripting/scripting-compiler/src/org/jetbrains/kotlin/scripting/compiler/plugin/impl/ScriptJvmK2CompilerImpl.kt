/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.fir.reportToMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.jvmTarget
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionConfiguration
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirScript
import org.jetbrains.kotlin.fir.lightTree.AbstractTree2Fir
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.pipeline.AllModulesFrontendOutput
import org.jetbrains.kotlin.fir.pipeline.createNonPsiFirBuilder
import org.jetbrains.kotlin.fir.pipeline.resolveAndCheckFir
import org.jetbrains.kotlin.fir.pipeline.runPlatformCheckers
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirProviderImpl
import org.jetbrains.kotlin.fir.scopes.kotlinScopeProvider
import org.jetbrains.kotlin.fir.syntax.sourcesToPathsMapper
import org.jetbrains.kotlin.modules.TargetId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.ScriptNames
import org.jetbrains.kotlin.readSourceFileWithMapping
import org.jetbrains.kotlin.scripting.compiler.plugin.ScriptCompilerProxy
import org.jetbrains.kotlin.scripting.compiler.plugin.configureFirSession
import org.jetbrains.kotlin.scripting.compiler.plugin.scriptCompilerHostConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.getOrStoreRefinedCompilationConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.getRefinedOrBaseCompilationConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.definitions.scriptRefinedCompilationConfigurationsCache
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.collectScriptsCompilationDependenciesRecursively
import org.jetbrains.kotlin.syntax.KmpSourcesToPathsMapper
import org.jetbrains.kotlin.syntax.NonPsiSourcesToPathsMapper
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.impl._languageVersion
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration

class ScriptJvmK2CompilerIsolated(val hostConfiguration: ScriptingHostConfiguration) : ScriptCompilerProxy {
    override fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> =
        withMessageCollector { messageCollector ->
            val configWithEffectiveHost = scriptCompilationConfiguration.with {
                hostConfiguration(
                    effectiveHostConfiguration(
                        this@ScriptJvmK2CompilerIsolated.hostConfiguration,
                        scriptCompilationConfiguration,
                    )
                )
            }
            withScriptCompilationCache(script, configWithEffectiveHost, messageCollector) {
                withK2ScriptCompiler(
                    configWithEffectiveHost,
                    messageCollector
                ) {
                    if (messageCollector.hasErrors()) failure(messageCollector)
                    else it.compile(script)
                }
            }
        }
}

class ScriptJvmK2CompilerFromEnvironment(
    val environment: KotlinCoreEnvironment,
    val hostConfiguration: ScriptingHostConfiguration,
) : ScriptCompilerProxy {
    override fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> =
        withMessageCollector(script = script) { messageCollector ->
            val effectiveHostConfig = effectiveHostConfiguration(hostConfiguration, scriptCompilationConfiguration)
            val configWithEffectiveHost = scriptCompilationConfiguration.with { hostConfiguration(effectiveHostConfig) }
            withScriptCompilationCache(script, configWithEffectiveHost, messageCollector) {
                val compiler = ScriptJvmK2CompilerImpl(
                    createCompilerStateFromEnvironment(environment, messageCollector, configWithEffectiveHost, effectiveHostConfig),
                    SourceCode::convertScriptToFir
                )
                if (messageCollector.hasErrors()) failure(messageCollector)
                else compiler.compile(script)
            }
        }
}

class ScriptJvmK2CompilerWithEnvironmentFactory(
    private val environmentFactory: JvmCompilerEnvironmentFactory,
    private val hostConfiguration: ScriptingHostConfiguration = environmentFactory.configuration.scriptCompilerHostConfiguration(),
) : ScriptCompilerProxy {
    override fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> =
        withMessageCollector(script = script) { messageCollector ->
            val effectiveHostConfig = effectiveHostConfiguration(hostConfiguration, scriptCompilationConfiguration)
            val configWithEffectiveHost = scriptCompilationConfiguration.with { hostConfiguration(effectiveHostConfig) }
            withScriptCompilationCache(script, configWithEffectiveHost, messageCollector) {
                val compiler = ScriptJvmK2CompilerImpl(
                    createCompilerState(environmentFactory, messageCollector, configWithEffectiveHost, effectiveHostConfig),
                    SourceCode::convertScriptToFir
                )
                if (messageCollector.hasErrors()) failure(messageCollector)
                else compiler.compile(script)
            }
        }
}

class ScriptJvmK2CompilerImpl(
    private val state: ScriptCompilerState,
    private val convertToFir: SourceCode.(FirSession, BaseDiagnosticsCollector) -> FirFile
) {

    fun compile(script: SourceCode) = compile(script, state.baseScriptCompilationConfiguration)

    private class ErrorReportingContext(
        val messageCollector: ScriptDiagnosticsMessageCollector,
        val diagnosticsCollector: BaseDiagnosticsCollector,
        val renderDiagnosticName: Boolean,
    )

    fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> = context(
        ErrorReportingContext(
            state.messageCollector,
            DiagnosticsCollectorImpl(),
            state.compilerConfiguration.getBoolean(CLIConfigurationKeys.RENDER_DIAGNOSTIC_INTERNAL_NAME)
        )
    ) {
        if (state.compilerConfiguration.languageVersionSettings.languageVersion.major < 2)
            makeFailureResult("This script compiler implementatione is not compatible with Kotlin 1.9 and earlier")
        else scriptCompilationConfiguration.refineAll(script)
            .onSuccess {
                compileImpl(script, it)
            }
    }

    private fun ScriptCompilationConfiguration.refineAll(
        script: SourceCode,
    ): ResultWithDiagnostics<ScriptCompilationConfiguration> =
        refineAllWithFirAnnotationSession(
            script, state.hostConfiguration,
            { _, scriptCompilationConfiguration -> state.getOrCreateSessionForAnnotationResolution(scriptCompilationConfiguration) },
            convertToFir
        ).onSuccess {
            it.with {
                _languageVersion(state.compilerConfiguration.languageVersionSettings.languageVersion.versionString)
            }.asSuccess()
        }

    context(reportingCtx: ErrorReportingContext)
    private fun failure(
        diagnosticsCollector: BaseDiagnosticsCollector,
        vararg diagnostics: ScriptDiagnostic
    ): ResultWithDiagnostics.Failure {
        diagnosticsCollector.reportToMessageCollector(reportingCtx.messageCollector, reportingCtx.renderDiagnosticName)
        return ResultWithDiagnostics.Failure(*reportingCtx.messageCollector.diagnostics.toTypedArray<ScriptDiagnostic>(), *diagnostics)
    }

    @OptIn(LegacyK2CliPipeline::class, DirectDeclarationsAccess::class, SessionConfiguration::class)
    context(reportingCtx: ErrorReportingContext)
    private fun compileImpl(
        script: SourceCode,
        scriptRefinedCompilationConfiguration: ScriptCompilationConfiguration,
    ): ResultWithDiagnostics<CompiledScript> {

        val compilerConfiguration = state.compilerConfiguration.copy().apply {
            jvmTarget = selectJvmTarget(scriptRefinedCompilationConfiguration, reportingCtx.messageCollector)
            @OptIn(MessageCollectorAccess::class) // write access
            messageCollector = reportingCtx.messageCollector
            diagnosticsCollector = reportingCtx.diagnosticsCollector
        }

        state.hostConfiguration[ScriptingHostConfiguration.scriptRefinedCompilationConfigurationsCache]
            ?.storeRefinedCompilationConfiguration(
                script,
                scriptRefinedCompilationConfiguration.asSuccess()
            )

        val allSourceFiles = mutableListOf(script)
        (
            val classpath, val newSources = sources, val sourceDependencies
        ) =
            collectScriptsCompilationDependenciesRecursively(allSourceFiles) { importedScript ->
                state.hostConfiguration.getOrStoreRefinedCompilationConfiguration(importedScript) { source, baseConfig ->
                    baseConfig.refineAll(source)
                }
            }.valueOr { return it }
        // The imported scripts should be analyzed before the main one.
        allSourceFiles.addAll(0, newSources)

        state.applyRefinedCompilerOptions(compilerConfiguration, allSourceFiles, reportingCtx.messageCollector, ::getRefinedConfiguration)

        if (reportingCtx.messageCollector.hasErrors()) return failure(reportingCtx.diagnosticsCollector)

        configureLibrarySessionIfNeeded(state, compilerConfiguration, classpath)

        val compilerEnvironment = ModuleCompilerEnvironment(state.environment.classpathEnvironment, reportingCtx.diagnosticsCollector)
        val renderDiagnosticName = compilerConfiguration.getBoolean(CLIConfigurationKeys.RENDER_DIAGNOSTIC_INTERNAL_NAME)
        val targetId = TargetId(script.name ?: "main", "java-production")

        val moduleData = state.moduleDataProvider.addNewScriptModuleData(Name.special("<script-${script.name ?: "main"}>"))

        val session = createScriptSourceSession(
            moduleData, state.extensionRegistrars, compilerConfiguration, state.sessionFactoryContext, state.hostConfiguration
        )

        state.hostConfiguration[ScriptingHostConfiguration.configureFirSession]?.also {
            it.invoke(session)
        }

        val sourcesToFir = allSourceFiles.associateWith { it.convertToFir(session, reportingCtx.diagnosticsCollector) }

        if (reportingCtx.diagnosticsCollector.hasErrors) return failure(reportingCtx.diagnosticsCollector)
        if (reportingCtx.messageCollector.hasErrors()) return failure(reportingCtx.diagnosticsCollector)

        val outputs = listOf(resolveAndCheckFir(session, sourcesToFir.values.toList(), reportingCtx.diagnosticsCollector)).also {
            it.runPlatformCheckers(reportingCtx.diagnosticsCollector)
        }
        val frontendOutput = AllModulesFrontendOutput(outputs)

        val [irInput, backendOutput] = generateCodeIfNoErrors(
            compilerConfiguration, targetId, frontendOutput, compilerEnvironment, reportingCtx.messageCollector, renderDiagnosticName
        ).valueOr { return it }

        return makeCompiledScript(
            backendOutput,
            script,
            {
                sourcesToFir[it]?.declarations?.firstIsInstanceOrNull<FirScript>()
                    ?.let { it.symbol.packageFqName().child(ScriptNames.getScriptTargetClassName(it.name)) }
            },
            sourceDependencies,
            ::getRefinedConfiguration,
            extractResultFields(irInput.irModuleFragment)
        ).onSuccess { compiledScript ->
            ResultWithDiagnostics.Success(compiledScript, reportingCtx.messageCollector.diagnostics)
        }
    }

    private fun getRefinedConfiguration(script: SourceCode): ScriptCompilationConfiguration =
        state.hostConfiguration.getRefinedOrBaseCompilationConfiguration(script).valueOrThrow() // TODO: errors? orBase?

}

/**
 * Runs [body] with a K2 script compiler that builds FIR via a non-PSI parse tree, see [convertScriptToFir].
 */
fun <T> withK2ScriptCompiler(
    scriptCompilationConfiguration: ScriptCompilationConfiguration,
    parentMessageCollector: MessageCollector? = null,
    body: (ScriptJvmK2CompilerImpl) -> T,
): T {
    val disposable = Disposer.newDisposable("Default disposable for scripting compiler")
    return try {
        body(
            ScriptJvmK2CompilerImpl(
                createIsolatedCompilerState(
                    ScriptDiagnosticsMessageCollector(parentMessageCollector), disposable,
                    scriptCompilationConfiguration,
                    scriptCompilationConfiguration[ScriptCompilationConfiguration.hostConfiguration] ?: defaultJvmScriptingHostConfiguration
                ),
                SourceCode::convertScriptToFir
            )
        )
    } finally {
        Disposer.dispose(disposable)
    }
}

@Deprecated(
    "The parse tree is selected by the session, use `withK2ScriptCompiler` instead",
    ReplaceWith("withK2ScriptCompiler(scriptCompilationConfiguration, parentMessageCollector, body)"),
)
fun <T> withK2ScriptCompilerWithLightTree(
    scriptCompilationConfiguration: ScriptCompilationConfiguration,
    parentMessageCollector: MessageCollector? = null,
    body: (ScriptJvmK2CompilerImpl) -> T,
): T = withK2ScriptCompiler(scriptCompilationConfiguration, parentMessageCollector, body)

@Deprecated(
    "The parse tree is selected by the session, use `convertScriptToFir` instead",
    ReplaceWith("convertScriptToFir(session, diagnosticsReporter)"),
)
fun SourceCode.convertToFirViaLightTree(session: FirSession, diagnosticsReporter: BaseDiagnosticsCollector): FirFile =
    convertScriptToFir(session, diagnosticsReporter)

fun SourceCode.convertScriptToFir(session: FirSession, diagnosticsReporter: BaseDiagnosticsCollector): FirFile {
    val sourcesToPathsMapper = session.sourcesToPathsMapper
    require(sourcesToPathsMapper is NonPsiSourcesToPathsMapper<*>)
    val builder: AbstractTree2Fir =
        createNonPsiFirBuilder(isKmpTree = sourcesToPathsMapper is KmpSourcesToPathsMapper, session, session.kotlinScopeProvider, diagnosticsReporter)
    val [sanitizedText, linesMapping] = text.byteInputStream(Charsets.UTF_8).use {
        it.reader().readSourceFileWithMapping()
    }
    return builder.buildFirFile(sanitizedText, toKtSourceFile(), linesMapping).also { firFile ->
        (session.firProvider as FirProviderImpl).recordFile(firFile)
        sourcesToPathsMapper.registerFileSource(firFile.source!!, locationId ?: name!!, linesMapping)
    }
}
