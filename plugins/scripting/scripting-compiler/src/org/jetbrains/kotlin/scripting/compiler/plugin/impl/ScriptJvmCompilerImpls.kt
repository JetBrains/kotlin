/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.messages.SyntaxErrorReporter
import org.jetbrains.kotlin.cli.common.renderDiagnosticInternalName
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.prepareIncrementalCompilationContextAndLibrariesClasspath
import org.jetbrains.kotlin.cli.jvm.compiler.toVfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase.createLibraryListForJvm
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.pipeline.*
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.modules.TargetId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtScript
import org.jetbrains.kotlin.scripting.compiler.plugin.ScriptCompilerProxy
import org.jetbrains.kotlin.scripting.compiler.plugin.configureFirSession
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.ScriptsCompilationDependencies
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.uniqueLocationId
import org.jetbrains.kotlin.scripting.compiler.plugin.irLowerings.ScriptResultFieldData
import org.jetbrains.kotlin.scripting.compiler.plugin.irLowerings.scriptResultFieldDataAttr
import org.jetbrains.kotlin.scripting.compiler.plugin.services.scriptDefinitionProviderService
import org.jetbrains.kotlin.scripting.definitions.K1SpecificScriptingServiceAccessor
import org.jetbrains.kotlin.scripting.definitions.ScriptConfigurationsProvider
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinitionProvider
import org.jetbrains.kotlin.scripting.resolve.KtFileScriptSource
import org.jetbrains.kotlin.scripting.resolve.getImportedScriptKtFile
import org.jetbrains.kotlin.scripting.resolve.getKtFile
import org.jetbrains.kotlin.scripting.resolve.resolvedImportScripts
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.topologicalSort
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.impl._languageVersion
import kotlin.script.experimental.jvm.*
import kotlin.script.experimental.jvm.impl.KJvmCompiledScript

@Deprecated("Use ScriptJvmK2CompilerIsolated")
class ScriptJvmCompilerFromEnvironment(val environment: KotlinCoreEnvironment) : ScriptCompilerProxy {

    @OptIn(MessageCollectorAccess::class) // write access
    override fun compile(
        script: SourceCode,
        scriptCompilationConfiguration: ScriptCompilationConfiguration
    ): ResultWithDiagnostics<CompiledScript> =
        withMessageCollector(script = script) { messageCollector ->
            withScriptCompilationCache(script, scriptCompilationConfiguration, messageCollector) {

                val initialConfiguration = scriptCompilationConfiguration.refineBeforeParsing(script).valueOr {
                    return@withScriptCompilationCache it
                }

                @Suppress("DEPRECATION")
                val context = createCompilationContextFromEnvironment(initialConfiguration, environment, messageCollector)

                val previousMessageCollector = environment.configuration[CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY]
                try {
                    environment.configuration.messageCollector = messageCollector

                    compileImpl(script, context, context.baseScriptCompilationConfiguration, messageCollector)
                } finally {
                    if (previousMessageCollector != null)
                        environment.configuration.messageCollector = previousMessageCollector
                }
            }
        }
}

internal fun withScriptCompilationCache(
    script: SourceCode,
    scriptCompilationConfiguration: ScriptCompilationConfiguration,
    messageCollector: ScriptDiagnosticsMessageCollector,
    body: () -> ResultWithDiagnostics<CompiledScript>
): ResultWithDiagnostics<CompiledScript> {
    val cache = scriptCompilationConfiguration[ScriptCompilationConfiguration.hostConfiguration]
        ?.let {
            if (it[ScriptingHostConfiguration.jvm.disableCompilationCache] == true) null
            else it[ScriptingHostConfiguration.jvm.compilationCache]
        }

    val cached = cache?.get(script, scriptCompilationConfiguration)

    return cached?.asSuccess(messageCollector.diagnostics)
        ?: body().also {
            if (cache != null && it is ResultWithDiagnostics.Success) {
                cache.store(it.value, script, scriptCompilationConfiguration)
            }
        }
}

@OptIn(K1SpecificScriptingServiceAccessor::class)
private fun compileImpl(
    script: SourceCode,
    context: SharedScriptCompilationContext,
    initialConfiguration: ScriptCompilationConfiguration,
    messageCollector: ScriptDiagnosticsMessageCollector
): ResultWithDiagnostics<CompiledScript> {
    val project = context.environment.project
    val mainKtFile =
        getScriptKtFile(
            script,
            context.baseScriptCompilationConfiguration,
            project,
            messageCollector
        )
            .valueOr { return it }

    if (messageCollector.hasErrors()) return failure(messageCollector)

    val mainKtSource = KtFileScriptSource(mainKtFile)
    val [sourceFiles, sourceDependencies] =
        collectRefinedSourcesAndUpdateEnvironment(context, mainKtSource, messageCollector) { source ->
            context.scriptConfigurationsProvider?.let {
                it.project = project
                it.getScriptCompilationConfiguration(source, initialConfiguration)
            }
        }

    if (messageCollector.hasErrors() || sourceDependencies.any { it.sourceDependencies is ResultWithDiagnostics.Failure }) {
        return failure(messageCollector)
    }

    // TODO(KT-84516): cleanup
    val compilerConfiguration = context.environment.configuration.copy().apply {
        @OptIn(MessageCollectorAccess::class) // write access
        this.messageCollector = messageCollector
        diagnosticsCollector = DiagnosticsCollectorImpl()
    }
    val getScriptConfiguration = { sourceCode: SourceCode ->
        val refinedConfiguration = context.scriptConfigurationsProvider?.let {
            it.project = project
            it.getScriptCompilationConfiguration(sourceCode, context.baseScriptCompilationConfiguration)
                ?.valueOrNull()?.configuration
        } ?: context.baseScriptCompilationConfiguration
        refinedConfiguration.with {
            _languageVersion(compilerConfiguration.languageVersionSettings.languageVersion.versionString)
            // Adjust definitions so all compiler dependencies are saved in the resulting compilation configuration, so evaluation
            // performed with the expected classpath
            // TODO: make this logic obsolete by injecting classpath earlier in the pipeline
            val depsFromConfiguration = get(dependencies)?.flatMapTo(HashSet()) { (it as? JvmDependency)?.classpath ?: emptyList() }
            val depsFromCompiler = compilerConfiguration.getList(CLIConfigurationKeys.CONTENT_ROOTS)
                .mapNotNull {
                    when {
                        it is JvmClasspathRoot && !it.isSdkRoot -> it.file
                        it is JvmModulePathRoot -> it.file
                        else -> null
                    }
                }
            if (!depsFromConfiguration.isNullOrEmpty()) {
                val missingDeps = depsFromCompiler.filter { !depsFromConfiguration.contains(it) }
                if (missingDeps.isNotEmpty()) {
                    dependencies.append(JvmDependency(missingDeps))
                }
            } else {
                dependencies.append(JvmDependency(depsFromCompiler))
            }
        }
    }

    val definition =
        ScriptDefinition.FromConfigurations(
            context.baseScriptCompilationConfiguration[ScriptCompilationConfiguration.hostConfiguration]
                ?: defaultJvmScriptingHostConfiguration,
            context.baseScriptCompilationConfiguration,
            null
        )
    val ktFiles = sourceFiles.map { it.getImportedScriptKtFile(definition, project) }

    val syntaxErrors = ktFiles.fold(false) { errorsFound, ktFile ->
        SyntaxErrorReporter.reportSyntaxErrors(ktFile, compilerConfiguration.diagnosticsCollector).isHasErrors or errorsFound
    }

    if (syntaxErrors || CheckCompilationErrors.CheckDiagnosticCollector.checkHasErrorsAndReportToMessageCollector(compilerConfiguration)) {
        return failure(messageCollector)
    }

    return doCompileWithK2(
        context, mainKtSource, sourceFiles, ktFiles, sourceDependencies, definition, messageCollector, getScriptConfiguration
    )
}

@OptIn(LegacyK2CliPipeline::class, K1SpecificScriptingServiceAccessor::class)
private fun doCompileWithK2(
    context: SharedScriptCompilationContext,
    script: SourceCode,
    sourceFiles: List<SourceCode>,
    ktFiles: List<KtFile>,
    sourceDependencies: List<ScriptsCompilationDependencies.SourceDependencies>,
    definition: ScriptDefinition?,
    messageCollector: ScriptDiagnosticsMessageCollector,
    getScriptConfiguration: (SourceCode) -> ScriptCompilationConfiguration,
): ResultWithDiagnostics<KJvmCompiledScript> {

    val configuration = context.environment.configuration

    val targetId = TargetId(
        configuration[CommonConfigurationKeys.MODULE_NAME] ?: JvmProtoBufUtil.DEFAULT_MODULE_NAME,
        "java-production"
    )

    val renderDiagnosticName = configuration.renderDiagnosticInternalName
    val diagnosticsReporter = DiagnosticsCollectorImpl()

    val projectEnvironment = context.environment.toVfsBasedProjectEnvironment()
    val compilerEnvironment = ModuleCompilerEnvironment(projectEnvironment, diagnosticsReporter)

    val [librariesClasspath, incrementalCompilationContext] =
        prepareIncrementalCompilationContextAndLibrariesClasspath(configuration, projectEnvironment)

    val session = JvmFrontendPipelinePhase.prepareJvmSessions(
        // We need a single session for all scripts here. So the session factory is invoked
        // without sources at all in order to prevent creating separate sessions for sources
        // and scripts.
        sources = GroupedKtSources.EMPTY,
        rootModuleName = Name.special("<${targetId.name}>"),
        configuration,
        projectEnvironment,
        librariesClasspath,
        libraryList = createLibraryListForJvm(
            moduleName = targetId.name,
            configuration = configuration,
            friendPaths = emptyList()
        ),
        incrementalCompilationContext,
    ).single().session

    (configuration.scriptingHostConfiguration as? ScriptingHostConfiguration)?.get(ScriptingHostConfiguration.configureFirSession)?.also {
        it.invoke(session)
    }

    @Suppress("DEPRECATION")
    val scriptDefinitionProviderService = session.scriptDefinitionProviderService

    @Suppress("DEPRECATION")
    scriptDefinitionProviderService?.run {
        definitionProvider = context.environment.configuration.getCompilerExtensions(ScriptDefinitionProvider).firstOrNull()
        configurationProvider = context.environment.configuration.getCompilerExtensions(ScriptConfigurationsProvider).firstOrNull()
    }

    val rawFir = session.buildFirFromKtFiles(ktFiles) //.reversed()

    val ktFilesByLocation = sourceFiles.zip(ktFiles).associate { it.first.uniqueLocationId() to it.second }

    val orderedRawFir =
        if (scriptDefinitionProviderService == null) rawFir
        else {
            val importedKtFiles = sourceDependencies.mapNotNull { dependencies ->
                ktFilesByLocation[dependencies.script.uniqueLocationId()]?.let { ktFile ->
                    ktFile to dependencies.sourceDependencies.valueOrNull().orEmpty().mapNotNull { ktFilesByLocation[it.uniqueLocationId()] }
                }
            }.toMap()
            val rawFirDeps = rawFir.associateWith { firFile ->
                importedKtFiles[(firFile.sourceFile as? KtPsiSourceFile)?.psiFile].orEmpty().mapNotNull { importedKtFile ->
                    rawFir.find { (it.sourceFile as? KtPsiSourceFile)?.psiFile == importedKtFile }
                }
            }

            class CycleDetected(val node: FirFile) : Throwable()

            try {
                topologicalSort(
                    rawFir, reportCycle = { throw CycleDetected(it) }
                ) {
                    rawFirDeps[this] ?: emptyList()
                }.reversed()
            } catch (e: CycleDetected) {
                return ResultWithDiagnostics.Failure(
                    ScriptDiagnostic(
                        ScriptDiagnostic.unspecifiedError,
                        "Unable to handle recursive script dependencies, cycle detected on file ${e.node.name}",
                        sourcePath = e.node.sourceFile?.path
                    )
                )
            }
        }

    val [scopeSession, fir] = session.runResolution(orderedRawFir)
    // checkers
    session.runCheckers(scopeSession, fir, diagnosticsReporter, MppCheckerKind.Common)
    session.runCheckers(scopeSession, fir, diagnosticsReporter, MppCheckerKind.Platform)

    val analysisResults = AllModulesFrontendOutput(listOf(SingleModuleFrontendOutput(session, scopeSession, fir)))

    val [irInput, backendOutput] = generateCodeIfNoErrors(
        configuration, targetId, analysisResults, compilerEnvironment, messageCollector, renderDiagnosticName
    ).valueOr { return it }

    return makeCompiledScript(
        backendOutput,
        script,
        { source ->
            (ktFilesByLocation[source.uniqueLocationId()] ?: source.getKtFile(definition, context.environment.project))
                .declarations.firstIsInstanceOrNull<KtScript>()?.fqName
        },
        sourceDependencies,
        getScriptConfiguration,
        extractResultFields(irInput.irModuleFragment)
    ).onSuccess { compiledScript ->
        ResultWithDiagnostics.Success(compiledScript, messageCollector.diagnostics)
    }
}

internal fun extractResultFields(irModule: IrModuleFragment): MutableMap<FqName, ScriptResultFieldData> {
    val resultFields = mutableMapOf<FqName, ScriptResultFieldData>()
    irModule.files.forEach { file ->
        file.declarations.forEach { declaration ->
            (declaration as? IrClass)?.scriptResultFieldDataAttr?.let {
                resultFields[declaration.kotlinFqName] = it
            }
        }
    }
    return resultFields
}
