/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:UseSerializers(AbsolutePathAsStringSerializer::class)

package org.jetbrains.kotlin.buildtools.internal.wasm.operations

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jetbrains.kotlin.build.DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS
import org.jetbrains.kotlin.build.report.BuildReporter
import org.jetbrains.kotlin.build.report.metrics.endMeasureGc
import org.jetbrains.kotlin.build.report.metrics.startMeasureGc
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.wasm.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.wasm.WasmHistoryBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.arguments.CompilerPhase
import org.jetbrains.kotlin.buildtools.internal.arguments.WasmArgumentsImpl
import org.jetbrains.kotlin.buildtools.internal.arguments.absolutePathStringOrThrow
import org.jetbrains.kotlin.buildtools.internal.daemon.cast
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.CompilerMode
import org.jetbrains.kotlin.daemon.common.IncrementalCompilationOptions
import org.jetbrains.kotlin.daemon.common.MultiModuleICSettings
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import org.jetbrains.kotlin.incremental.*
import org.jetbrains.kotlin.incremental.multiproject.EmptyModulesApiHistory
import org.jetbrains.kotlin.incremental.multiproject.ModulesApiHistoryJs
import org.jetbrains.kotlin.incremental.storage.FileLocations
import java.nio.file.Path

@Serializable
internal class WasmKlibCompilationOperationImpl : BaseCompilationOperationImpl<WasmArgumentsImpl, @Contextual KotlinWasmCompilerArguments>,
    WasmKlibCompilationOperation, WasmKlibCompilationOperation.Builder,
    DeepCopyable<WasmKlibCompilationOperationImpl> {
    override val sources: List<Path>
    override val destination: Path
    override val compilerArguments: WasmArgumentsImpl
    private val compilerVersion: String
    internal var incrementalCompilation: WasmIncrementalCompilationConfiguration? = null

    constructor(
        sources: List<Path>,
        destination: Path,
        compilerArguments: WasmArgumentsImpl = WasmArgumentsImpl(),
        compilerVersion: String,
    ) : super() {
        this.sources = sources
        this.destination = destination
        this.compilerArguments = compilerArguments
        this.compilerVersion = compilerVersion
    }

    @Suppress("UNCHECKED_CAST")
    private constructor(other: WasmKlibCompilationOperationImpl) : super(other) {
        this.sources = other.sources
        this.destination = other.destination
        this.compilerArguments = other.compilerArguments.deepCopy()
        this.compilerVersion = other.compilerVersion
        this.incrementalCompilation = (other.incrementalCompilation as? DeepCopyable<WasmIncrementalCompilationConfiguration>)?.deepCopy() ?: other.incrementalCompilation
    }

    override fun historyBasedIcConfigurationBuilder(
        rootProjectDir: Path,
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        modulesInformation: List<IncrementalModule>,
    ): WasmHistoryBasedIncrementalCompilationConfiguration.Builder {
        return WasmHistoryBasedIncrementalCompilationConfigurationImpl(workingDirectory, sourcesChanges, modulesInformation).also {
            it.rootProjectDir = rootProjectDir
        }
    }

    override fun snapshotBasedIcConfigurationBuilder(
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        dependenciesSnapshotFiles: List<Path>,
    ): WasmSnapshotBasedIncrementalCompilationConfiguration.Builder {
        return WasmSnapshotBasedIncrementalCompilationConfigurationImpl(workingDirectory, sourcesChanges, dependenciesSnapshotFiles)
    }

    override fun toBuilder(): WasmKlibCompilationOperation.Builder = deepCopy()

    override fun deepCopy(): WasmKlibCompilationOperationImpl = WasmKlibCompilationOperationImpl(this)

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: WasmKlibCompilationOperation.Option<V>): V = when (key.id) {
        "INCREMENTAL_COMPILATION" -> incrementalCompilation
        else -> throwPropertyNotFound(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: WasmKlibCompilationOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "INCREMENTAL_COMPILATION" -> incrementalCompilation = value.cast()
            else -> throwPropertyNotFound(key.id)
        }
    }

    override fun build(): WasmKlibCompilationOperation = deepCopy()

    override fun getRootProjectDir(): Path? {
        return (incrementalCompilation as? BaseIncrementalCompilationConfigurationImpl)?.rootProjectDir
    }

    override val compilerPhase: CompilerPhase get() = CompilerPhase.KLIB_COMPILATION

    override fun createAndPrepareCompilerArguments(): KotlinWasmCompilerArguments =
        compilerArguments.toCompilerArguments().also { compilerArguments ->
            compilerArguments.outputDir = destination.absolutePathStringOrThrow()
        }

    override val targetPlatform: CompileService.TargetPlatform = CompileService.TargetPlatform.WASM

    override fun getIcOptionsOrNull(
        reportCategories: Array<Int>,
        reportSeverity: Int,
        requestedCompilationResults: Array<Int>,
        arguments: KotlinWasmCompilerArguments,
    ): IncrementalCompilationOptions? {
        return when (val aggregatedIcConfiguration: WasmIncrementalCompilationConfiguration? = incrementalCompilation) {
            is WasmHistoryBasedIncrementalCompilationConfigurationImpl -> {
                val sourcesChanges = aggregatedIcConfiguration.sourcesChanges
                val classpathChanges = ClasspathChanges.NotAvailableForJSCompiler

                IncrementalCompilationOptions(
                    sourcesChanges,
                    classpathChanges = classpathChanges,
                    workingDir = aggregatedIcConfiguration.workingDirectory.toFile(),
                    compilerMode = CompilerMode.INCREMENTAL_COMPILER,
                    targetPlatform = targetPlatform,
                    reportCategories = reportCategories,
                    reportSeverity = reportSeverity,
                    requestedCompilationResults = requestedCompilationResults,
                    outputFiles = aggregatedIcConfiguration.outputDirs?.map { it.toFile() },
                    multiModuleICSettings = MultiModuleICSettings(
                        aggregatedIcConfiguration.historyFile.toFile(),
                        false
                    ),
                    modulesInfo = aggregatedIcConfiguration.modulesInformation.toIncrementalModuleInfo(
                        aggregatedIcConfiguration.rootProjectBuildDir
                    ),
                    rootProjectDir = aggregatedIcConfiguration.rootProjectDir?.toFile(),
                    buildDir = aggregatedIcConfiguration.moduleBuildDir?.toFile(),
                    icFeatures = aggregatedIcConfiguration.extractIncrementalCompilationFeatures(),
                    useJvmFirRunner = false,
                    configurationInputs = makeConfigurationInputs(aggregatedIcConfiguration),
                )
            }
            is WasmSnapshotBasedIncrementalCompilationConfigurationImpl -> {
                IncrementalCompilationOptions(
                    aggregatedIcConfiguration.sourcesChanges,
                    classpathChanges = aggregatedIcConfiguration.classpathChanges,
                    workingDir = aggregatedIcConfiguration.workingDirectory.toFile(),
                    compilerMode = CompilerMode.INCREMENTAL_COMPILER,
                    targetPlatform = targetPlatform,
                    reportCategories = reportCategories,
                    reportSeverity = reportSeverity,
                    requestedCompilationResults = requestedCompilationResults,
                    outputFiles = aggregatedIcConfiguration.outputDirs?.map { it.toFile() },
                    multiModuleICSettings = null,
                    modulesInfo = null,
                    rootProjectDir = aggregatedIcConfiguration.rootProjectDir?.toFile(),
                    buildDir = aggregatedIcConfiguration.moduleBuildDir?.toFile(),
                    icFeatures = aggregatedIcConfiguration.extractIncrementalCompilationFeatures(),
                    useJvmFirRunner = false,
                    configurationInputs = makeConfigurationInputs(aggregatedIcConfiguration),
                )
            }
            null -> null
            else -> error(unexpectedIcConfigurationMessage(aggregatedIcConfiguration))
        }
    }

    private fun makeConfigurationInputs(
        icConfiguration: BaseIncrementalCompilationConfigurationImpl,
    ): ConfigurationInputs? {
        return if (icConfiguration.trackConfigurationInputs) {
            ConfigurationInputs(
                buildMap {
                    if (icConfiguration is WasmHistoryBasedIncrementalCompilationConfigurationImpl) {
                        put("rootProjectBuildDir", "${icConfiguration.rootProjectBuildDir}")
                        put("historyFileDir", "${icConfiguration.historyFileDir}")
                    }
                    put("rootProjectDir", "${icConfiguration.rootProjectDir}")
                    put("moduleBuildDir", "${icConfiguration.moduleBuildDir}")
                    put("outputDirs", "${icConfiguration.outputDirs}")
                    put(
                        "unsafeIncrementalCompilationForMultiplatform",
                        "${icConfiguration.unsafeIncrementalCompilationForMultiplatform}"
                    )
                    put("monotonousIncrementalCompileSetExpansion", "${icConfiguration.monotonousIncrementalCompileSetExpansion}")
                    put("kotlinVersion", compilerVersion)
                },
                compilerArguments.toCompilationInputs(),
            )
        } else {
            null
        }
    }

    override fun shouldCompileIncrementally(): Boolean {
        return when (val icConfig = incrementalCompilation) {
            is WasmHistoryBasedIncrementalCompilationConfiguration -> {
                true
            }
            is WasmSnapshotBasedIncrementalCompilationConfigurationImpl -> {
                true
            }
            null -> { // no IC configuration -> non-incremental compilation
                false
            }
            else -> error(unexpectedIcConfigurationMessage(icConfig))
        }
    }

    override fun createCompiler(): CLICompiler<KotlinWasmCompilerArguments> {
        return KotlinWasmCompiler()
    }

    override fun KotlinWasmCompilerArguments.addSources() {
        freeArgs += sources.map { it.absolutePathStringOrThrow() }
    }

    override fun compileIncrementallyInProcess(
        arguments: KotlinWasmCompilerArguments,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult {
        val icConfiguration = incrementalCompilation
        requireNotNull(icConfiguration) { "Missing INCREMENTAL_COMPILATION option." }
        check(icConfiguration is BaseIncrementalCompilationConfigurationImpl) { unexpectedIcConfigurationMessage(icConfiguration) }

        val projectDir = icConfiguration.rootProjectDir?.toFile()
        val buildDir = icConfiguration.moduleBuildDir?.toFile()

        @Suppress("DEPRECATION")
        check(
            extractKotlinSourcesFromFreeCompilerArguments(
                arguments, DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS, includeJavaSources = false
            ).isEmpty()
        ) {
            "Unexpected Kotlin sources found in free compiler arguments. Only pass sources through `WasmKlibCompilationOperation.sources`."
        }

        val kotlinSources = sources.map { it.toFile() }

        val metricsReporter = getMetricsReporter()
        metricsReporter.startMeasureGc()
        val buildReporter = BuildReporter(
            icReporter = BuildToolsApiBuildICReporter(
                kotlinLogger = logger,
                rootProjectDir = projectDir,
                buildMetricsReporter = metricsReporter,
            ), buildMetricsReporter = metricsReporter
        )

        val icFeatures = icConfiguration.extractIncrementalCompilationFeatures()
        val incrementalCompiler = when (icConfiguration) {
            is WasmHistoryBasedIncrementalCompilationConfigurationImpl -> IncrementalJsCompilerRunner(
                icConfiguration.workingDirectory.toFile(),
                buildReporter,
                icConfiguration.historyFile.toFile(),
                ModulesApiHistoryJs(
                    (icConfiguration.rootProjectDir ?: icConfiguration.workingDirectory).toFile(),
                    icConfiguration.modulesInformation.toIncrementalModuleInfo(
                        icConfiguration.rootProjectBuildDir
                    )
                ),
                icFeatures,
                executionContext.classloadersCache?.asPluginsLoader(),
                getLookupTrackerAdapter()
            )
            is WasmSnapshotBasedIncrementalCompilationConfigurationImpl -> IncrementalJsCompilerRunner(
                icConfiguration.workingDirectory.toFile(),
                buildReporter,
                buildHistoryFile = null,
                EmptyModulesApiHistory,
                icFeatures,
                executionContext.classloadersCache?.asPluginsLoader(),
                getLookupTrackerAdapter(),
                icConfiguration.classpathChanges,
            )
            else -> error(unexpectedIcConfigurationMessage(icConfiguration))
        }

        arguments.incrementalCompilation = true
        logCompilerArguments(logger, arguments, compilerArgumentsLogLevel)

        val fileLocations = if (projectDir != null && buildDir != null) {
            FileLocations(projectDir, buildDir)
        } else null
        val compilationResult = incrementalCompiler.compile(
            kotlinSources,
            arguments,
            messageCollector,
            icConfiguration.sourcesChanges().asChangedFiles,
            fileLocations,
            makeConfigurationInputs(icConfiguration)
        ).asCompilationResult

        metricsReporter.endMeasureGc()
        populateMetricsCollector(metricsReporter)

        return compilationResult
    }

    private fun unexpectedIcConfigurationMessage(icConfiguration: WasmIncrementalCompilationConfiguration): String =
        "Unexpected incremental compilation configuration: ${icConfiguration::class}. In this version, it must be an instance of WasmHistoryBasedIncrementalCompilationConfiguration or WasmSnapshotBasedIncrementalCompilationConfiguration for incremental compilation, or null for non-incremental compilation."

    private fun WasmIncrementalCompilationConfiguration.sourcesChanges(): SourcesChanges =
        when (this) {
            is WasmHistoryBasedIncrementalCompilationConfigurationImpl -> sourcesChanges
            is WasmSnapshotBasedIncrementalCompilationConfigurationImpl -> sourcesChanges
            else -> error(unexpectedIcConfigurationMessage(this))
        }

    private fun BaseIncrementalCompilationConfigurationImpl.extractIncrementalCompilationFeatures(): IncrementalCompilationFeatures {
        return IncrementalCompilationFeatures(
            usePreciseJavaTracking = false,
            preciseCompilationResultsBackup = this.backupClasses,
            keepIncrementalCompilationCachesInMemory = this.keepIcCachesInMemory,
            enableUnsafeIncrementalCompilationForMultiplatform = this.unsafeIncrementalCompilationForMultiplatform,
            enableMonotonousIncrementalCompileSetExpansion = this.monotonousIncrementalCompileSetExpansion,
            enableErrorRecoveryRound = false,
        )
    }
}

private fun List<IncrementalModule>.toIncrementalModuleInfo(rootProjectBuildDir: Path? = null): IncrementalModuleInfo {
    val map: Map<IncrementalModule, IncrementalModuleEntry> = associateWith {
        IncrementalModuleEntry(
            it.output.absolutePathStringOrThrow(),
            it.name,
            it.buildDir.toFile(),
            (it.buildHistoryDir ?: it.buildDir).resolve(IncrementalCompilerRunner.BUILD_HISTORY_FILE_NAME).toFile(),
        )
    }
    return IncrementalModuleInfo(
        rootProjectBuildDir?.toFile(),
        map.mapKeys { it.key.output.toFile() },
        buildMap {
            map.forEach { [_, it] -> (getOrPut(it.name) { mutableSetOf() } as MutableSet<IncrementalModuleEntry>).add(it) }
        },
        emptyMap(),
        map.mapKeys { it.key.output.toFile() }.toMap(),
    )
}

