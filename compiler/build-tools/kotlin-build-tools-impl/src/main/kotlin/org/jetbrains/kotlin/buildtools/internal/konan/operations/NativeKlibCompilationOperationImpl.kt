/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.konan.operations

import org.jetbrains.kotlin.build.DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS
import org.jetbrains.kotlin.build.report.BuildReporter
import org.jetbrains.kotlin.build.report.metrics.endMeasureGc
import org.jetbrains.kotlin.build.report.metrics.startMeasureGc
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.ProjectId
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.konan.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.konan.NativeHistoryBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.konan.NativeIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.konan.operations.NativeKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.MODULE_BUILD_DIR
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.MONOTONOUS_INCREMENTAL_COMPILE_SET_EXPANSION
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.OUTPUT_DIRS
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.ROOT_PROJECT_DIR
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.TRACK_CONFIGURATION_INPUTS
import org.jetbrains.kotlin.buildtools.internal.BaseIncrementalCompilationConfigurationImpl.Companion.UNSAFE_INCREMENTAL_COMPILATION_FOR_MULTIPLATFORM
import org.jetbrains.kotlin.buildtools.internal.arguments.NativeArgumentsImpl
import org.jetbrains.kotlin.buildtools.internal.arguments.absolutePathStringOrThrow
import org.jetbrains.kotlin.buildtools.internal.konan.NativeHistoryBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.konan.NativeHistoryBasedIncrementalCompilationConfigurationImpl.Companion.HISTORY_FILE_DIR
import org.jetbrains.kotlin.buildtools.internal.konan.NativeHistoryBasedIncrementalCompilationConfigurationImpl.Companion.ROOT_PROJECT_BUILD_DIR
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.cli.bc.IncrementalNativeCompilerRunner
import org.jetbrains.kotlin.cli.bc.K2Native
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.CompilerMode
import org.jetbrains.kotlin.daemon.common.IncrementalCompilationOptions
import org.jetbrains.kotlin.daemon.common.MultiModuleICSettings
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.ConfigurationInputs
import org.jetbrains.kotlin.incremental.IncrementalCompilerRunner
import org.jetbrains.kotlin.incremental.IncrementalModuleEntry
import org.jetbrains.kotlin.incremental.IncrementalModuleInfo
import org.jetbrains.kotlin.incremental.extractKotlinSourcesFromFreeCompilerArguments
import org.jetbrains.kotlin.incremental.multiproject.ModulesApiHistoryJs
import org.jetbrains.kotlin.incremental.storage.FileLocations
import java.nio.file.Path

internal class NativeKlibCompilationOperationImpl :
    BaseCompilationOperationImpl<NativeArgumentsImpl, K2NativeCompilerArguments>,
    NativeKlibCompilationOperation, NativeKlibCompilationOperation.Builder,
    DeepCopyable<NativeKlibCompilationOperationImpl> {
    override val options: Options
    override val sources: List<Path>
    override val destination: Path
    override val compilerArguments: NativeArgumentsImpl
    private val compilerVersion: String

    constructor(
        sources: List<Path>,
        destination: Path,
        compilerArguments: NativeArgumentsImpl = NativeArgumentsImpl(),
        compilerVersion: String,
    ) : super() {
        this.options = Options(NativeKlibCompilationOperation::class)
        this.sources = sources
        this.destination = destination
        this.compilerArguments = compilerArguments
        this.compilerVersion = compilerVersion
        initializeOptions(this::class, options)
    }

    private constructor(other: NativeKlibCompilationOperationImpl) : super(other) {
        this.options = other.options.deepCopy()
        this.sources = other.sources.toList()
        this.destination = other.destination
        this.compilerArguments = other.compilerArguments.deepCopy()
        this.compilerVersion = other.compilerVersion
    }

    override fun historyBasedIcConfigurationBuilder(
        rootProjectDir: Path,
        workingDirectory: Path,
        sourcesChanges: SourcesChanges,
        modulesInformation: List<IncrementalModule>,
    ): NativeHistoryBasedIncrementalCompilationConfiguration.Builder {
        return NativeHistoryBasedIncrementalCompilationConfigurationImpl(
            rootProjectDir, workingDirectory, sourcesChanges, modulesInformation
        )
    }

    override fun toBuilder(): NativeKlibCompilationOperation.Builder = deepCopy()

    override fun deepCopy(): NativeKlibCompilationOperationImpl = NativeKlibCompilationOperationImpl(this)

    @UseFromImplModuleRestricted
    override fun <V> get(key: NativeKlibCompilationOperation.Option<V>): V = options[key]

    @UseFromImplModuleRestricted
    override fun <V> set(key: NativeKlibCompilationOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        options[key] = value
    }

    override fun build(): NativeKlibCompilationOperation = deepCopy()

    private operator fun <V> get(key: Option<V>): V = options[key]

    class Option<V>(id: String, default: V) : BaseOptionWithDefault<V>(id, defaultValue = default)

    override fun executeCancellableImpl(
        projectId: ProjectId,
        executionPolicy: ExecutionPolicy,
        logger: KotlinLogger?,
        executionContext: ExecutionContext,
    ): CompilationResult {
        if (executionPolicy is DaemonExecutionPolicyImpl) {
            (logger ?: DefaultKotlinLogger).error(DAEMON_NOT_SUPPORTED_MESSAGE)
            return CompilationResult.COMPILATION_ERROR
        }
        checkKotlinNativeCompilerIsAvailable()
        return super.executeCancellableImpl(projectId, executionPolicy, logger, executionContext)
    }

    override fun getRootProjectDir(): Path? = null

    override fun createAndPrepareCompilerArguments(): K2NativeCompilerArguments =
        compilerArguments.toCompilerArguments().also { compilerArguments ->
            compilerArguments.produce = "library"
            compilerArguments.outputName = destination.absolutePathStringOrThrow()
        }

    // There is no Kotlin/Native entry in the daemon protocol yet, see executeCancellableImpl
    override val targetPlatform: CompileService.TargetPlatform
        get() = throw UnsupportedOperationException(DAEMON_NOT_SUPPORTED_MESSAGE)

    override fun getIcOptionsOrNull(
        reportCategories: Array<Int>,
        reportSeverity: Int,
        requestedCompilationResults: Array<Int>,
        arguments: K2NativeCompilerArguments,
    ): IncrementalCompilationOptions? {
        return when (val aggregatedIcConfiguration: NativeIncrementalCompilationConfiguration? = get(INCREMENTAL_COMPILATION)) {
            is NativeHistoryBasedIncrementalCompilationConfigurationImpl -> {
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
                    outputFiles = aggregatedIcConfiguration[OUTPUT_DIRS]?.map { it.toFile() },
                    multiModuleICSettings = MultiModuleICSettings(
                        aggregatedIcConfiguration.historyFile.toFile(),
                        false
                    ),
                    modulesInfo = aggregatedIcConfiguration.modulesInformation.toIncrementalModuleInfo(
                        aggregatedIcConfiguration[ROOT_PROJECT_BUILD_DIR]
                    ),
                    rootProjectDir = aggregatedIcConfiguration[ROOT_PROJECT_DIR]?.toFile(),
                    buildDir = aggregatedIcConfiguration[MODULE_BUILD_DIR]?.toFile(),
                    icFeatures = aggregatedIcConfiguration.extractIncrementalCompilationFeatures(),
                    useJvmFirRunner = false,
                    configurationInputs = makeConfigurationInputs(aggregatedIcConfiguration)
                )
            }
            null -> null
            else -> {
                error(
                    "Unexpected incremental compilation configuration: ${aggregatedIcConfiguration::class}. In this version, it must be an instance of JsHistoryBasedIncrementalCompilationConfiguration for incremental compilation, or null for non-incremental compilation."
                )
            }
        }
    }

    private fun makeConfigurationInputs(
        icConfiguration: NativeHistoryBasedIncrementalCompilationConfigurationImpl,
    ): ConfigurationInputs? {
        return if (icConfiguration[TRACK_CONFIGURATION_INPUTS]) {
            ConfigurationInputs(
                mapOf(
                    "rootProjectBuildDir" to "${icConfiguration[ROOT_PROJECT_BUILD_DIR]}",
                    "historyFileDir" to "${icConfiguration[HISTORY_FILE_DIR]}",
                    "rootProjectDir" to "${icConfiguration[ROOT_PROJECT_DIR]}",
                    "moduleBuildDir" to "${icConfiguration[MODULE_BUILD_DIR]}",
                    "outputDirs" to "${icConfiguration[OUTPUT_DIRS]}",
                    "unsafeIncrementalCompilationForMultiplatform" to "${icConfiguration[UNSAFE_INCREMENTAL_COMPILATION_FOR_MULTIPLATFORM]}",
                    "monotonousIncrementalCompileSetExpansion" to "${icConfiguration[MONOTONOUS_INCREMENTAL_COMPILE_SET_EXPANSION]}",
                    "kotlinVersion" to compilerVersion,
                ),
                // We return all the compiler arguments as arguments that affect the compilation result.
                // Later on we can filter out some that actually do not affect the compilation.
                compilerArguments.toCompilerArguments().toArgumentStrings(allowArgFileInValues = false).sorted(),
            )
        } else {
            null
        }
    }

    override fun shouldCompileIncrementally(): Boolean {
        return when (val icConfig = get(INCREMENTAL_COMPILATION)) {
            is NativeHistoryBasedIncrementalCompilationConfigurationImpl -> {
                true
            }
            null -> { // no IC configuration -> non-incremental compilation
                false
            }
            else -> error(
                "Unexpected incremental compilation configuration: ${icConfig::class}. In this version, it must be an instance of ${NativeHistoryBasedIncrementalCompilationConfigurationImpl::class} for incremental compilation, or null for non-incremental compilation."
            )
        }
    }

    override fun createCompiler(): CLICompiler<K2NativeCompilerArguments> = K2Native()

    override fun K2NativeCompilerArguments.addSources() {
        freeArgs += sources.map { it.absolutePathStringOrThrow() }
    }

    override fun compileIncrementallyInProcess(
        arguments: K2NativeCompilerArguments,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult {
        val icConfiguration = get(INCREMENTAL_COMPILATION)
        requireNotNull(icConfiguration) { "Missing INCREMENTAL_COMPILATION option." }
        check(icConfiguration is NativeHistoryBasedIncrementalCompilationConfigurationImpl) {
            "Unexpected incremental compilation configuration: ${icConfiguration::class}. In this version, it must be an instance of NativeHistoryBasedIncrementalCompilationConfiguration for incremental compilation, or null for non-incremental compilation."
        }

        val projectDir = icConfiguration[ROOT_PROJECT_DIR]?.toFile()
        val buildDir = icConfiguration[MODULE_BUILD_DIR]?.toFile()

        @Suppress("DEPRECATION")
        check(
            extractKotlinSourcesFromFreeCompilerArguments(
                arguments, DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS, includeJavaSources = false
            ).isEmpty()
        ) {
            "Unexpected Kotlin sources found in free compiler arguments. Only pass sources through `NativeKlibCompilationOperation.sources`."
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
        val incrementalCompiler = IncrementalNativeCompilerRunner(
            icConfiguration.workingDirectory.toFile(),
            buildReporter,
            icConfiguration.historyFile.toFile(),
            ModulesApiHistoryJs(
                (icConfiguration[ROOT_PROJECT_DIR] ?: icConfiguration.workingDirectory).toFile(),
                icConfiguration.modulesInformation.toIncrementalModuleInfo(
                    icConfiguration[ROOT_PROJECT_BUILD_DIR]
                )
            ),
            icFeatures,
            executionContext.classloadersCache?.asPluginsLoader(),
            getLookupTrackerAdapter()
        )

        arguments.incrementalCompilation = true
        logCompilerArguments(logger, arguments, compilerArgumentsLogLevel)

        val fileLocations = if (projectDir != null && buildDir != null) {
            FileLocations(projectDir, buildDir)
        } else null
        val compilationResult = incrementalCompiler.compile(
            kotlinSources,
            arguments,
            messageCollector,
            icConfiguration.sourcesChanges.asChangedFiles,
            fileLocations,
            makeConfigurationInputs(icConfiguration)
        ).asCompilationResult

        metricsReporter.endMeasureGc()
        populateMetricsCollector(metricsReporter)

        return compilationResult
    }

    companion object {
        val INCREMENTAL_COMPILATION: Option<NativeIncrementalCompilationConfiguration?> = Option("INCREMENTAL_COMPILATION", null)

        private const val DAEMON_NOT_SUPPORTED_MESSAGE =
            "Kotlin/Native compilation via the Kotlin daemon is not supported yet. Use the in-process execution policy."

        private const val K2NATIVE_CLASS_NAME = "org.jetbrains.kotlin.cli.bc.K2Native"

        /**
         * The Kotlin/Native compiler is not a dependency of the Build Tools API implementation (in particular, it is absent when the
         * implementation is built with Kotlin/Native disabled), so its presence is checked explicitly to report a clear reason
         * instead of a [NoClassDefFoundError] from the middle of the compilation.
         */
        private fun checkKotlinNativeCompilerIsAvailable() {
            try {
                Class.forName(K2NATIVE_CLASS_NAME, false, NativeKlibCompilationOperationImpl::class.java.classLoader)
            } catch (e: ClassNotFoundException) {
                throw IllegalStateException(
                    "The Kotlin/Native compiler is not available: class $K2NATIVE_CLASS_NAME is not on the classpath of the Kotlin Build Tools API implementation. " +
                            "Rebuild BTA with Kotlin/Native enabled.",
                    e
                )
            }
        }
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
