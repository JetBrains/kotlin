/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.IC_EVENT_COLLECTOR
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinCompilationProcessFailedException
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SharedApiClassesClassLoader
import org.jetbrains.kotlin.buildtools.api.UnsupportedToolchainException
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.metadata.KotlinMetadataPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.trackers.IcEvent
import org.jetbrains.kotlin.buildtools.icevents.encodeIcEvents
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.compilerRunner.GradleKotlinCompilerWorkArguments
import org.jetbrains.kotlin.compilerRunner.KotlinCompilerArgumentsLogLevel
import org.jetbrains.kotlin.compilerRunner.asFinishLogMessage
import org.jetbrains.kotlin.compilerRunner.compilerArgumentsForReports
import org.jetbrains.kotlin.compilerRunner.btapi.js.JsKlibBuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.js.JsKlibIncrementalConfigurationStrategy
import org.jetbrains.kotlin.compilerRunner.btapi.js.JsLinkingBuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.JvmBuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpJvmCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.JvmIncrementalConfigurationStrategy
import org.jetbrains.kotlin.compilerRunner.btapi.metadata.MetadataKlibBuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.wasm.WasmKlibBuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.wasm.WasmKlibIncrementalConfigurationStrategy
import org.jetbrains.kotlin.compilerRunner.btapi.wasm.WasmLinkingBuildOperationFactory
import org.jetbrains.kotlin.gradle.internal.ClassLoadersCachingBuildService
import org.jetbrains.kotlin.gradle.internal.ParentClassLoaderProvider
import org.jetbrains.kotlin.gradle.logging.*
import org.jetbrains.kotlin.gradle.plugin.BuildFinishedListenerService
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnosticsProblemsReporter
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinDiagnosticsException
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsCollector
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.plugin.internal.BuildIdService
import org.jetbrains.kotlin.gradle.plugin.internal.state.TaskExecutionResults
import org.jetbrains.kotlin.gradle.plugin.internal.state.getTaskLogger
import org.jetbrains.kotlin.gradle.report.TaskExecutionInfo
import org.jetbrains.kotlin.gradle.report.TaskExecutionResult
import org.jetbrains.kotlin.gradle.report.collectIcTags
import org.jetbrains.kotlin.gradle.tasks.*
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.writeText

internal abstract class BuildToolsApiCompilationWork @Inject constructor(
    private val fileSystemOperations: FileSystemOperations,
    private val objects: ObjectFactory,
) :
    WorkAction<BuildToolsApiCompilationWork.BuildToolsApiCompilationParameters> {
    internal interface BuildToolsApiCompilationParameters : WorkParameters, UsesKotlinToolingDiagnosticsParameters {
        val buildSessionService: Property<BuildSessionService>
        val buildIdService: Property<BuildIdService>
        val buildFinishedListenerService: Property<BuildFinishedListenerService>
        val classLoadersCachingService: Property<ClassLoadersCachingBuildService>
        val compilerWorkArguments: Property<GradleKotlinCompilerWorkArguments>
        val taskOutputsToRestore: ListProperty<File>
        val snapshotsDir: DirectoryProperty
        val metricsReporter: Property<BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>>
        val compilerDiagnosticsProblemsReporterFactory: Property<CompilerDiagnosticsProblemsReporter.Factory>
        val warningModeIsAll: Property<Boolean>
    }

    private val workArguments
        get() = parameters.compilerWorkArguments.get()

    private val taskPath
        get() = workArguments.taskPath

    private val compilerDiagnosticsProblemsReporter: CompilerDiagnosticsProblemsReporter
        get() = parameters.compilerDiagnosticsProblemsReporterFactory.get().getInstance(objects)

    private val metrics = if (workArguments.reportingSettings.buildReportOutputs.isNotEmpty()) {
        BuildMetricsReporterImpl()
    } else {
        DoNothingBuildMetricsReporter
    }

    private val icEventCollector = if (workArguments.icEventReport) {
        IcEventCollectorImpl()
    } else {
        null
    }

    // the files are backed up in the task action before any changes to the outputs
    private fun initializeBackup(log: KotlinLogger): TaskOutputsBackup? = if (parameters.snapshotsDir.isPresent) {
        TaskOutputsBackup(
            fileSystemOperations,
            parameters.snapshotsDir,
            parameters.taskOutputsToRestore.get(),
            log,
        )
    } else {
        null
    }

    /**
     * Fallback to in-process on any unexpected problem, like daemon communication exception or uncaught compiler exception.
     * Normally, valid [CompilationResult] does not lead to a fallback except [CompilationResult.COMPILER_INTERNAL_ERROR].
     */
    private fun compileInDaemon(
        buildSession: KotlinToolchains.BuildSession,
        runner: BtaCompilerRunner<*>,
        log: KotlinLogger,
        tryFallback: Boolean,
        compilerMessageRenderer: ProblemsApiCompilerMessageRenderer,
        // Tasks created via KotlinJvmFactory does not have collector available
        toolingDiagnosticsCollector: KotlinToolingDiagnosticsCollector?,
    ): Pair<CompilationResult, KotlinCompilerExecutionStrategy> {
        val fallback: (Throwable?, ExecutionPolicy?) -> Pair<CompilationResult, KotlinCompilerExecutionStrategy> = { t, executionPolicy ->
            val daemonLogPath = if (executionPolicy is ExecutionPolicy.WithDaemon) {
                executionPolicy[ExecutionPolicy.WithDaemon.LOGS_PATH]
            } else {
                null
            }

            toolingDiagnosticsCollector?.report(
                parameters,
                KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed(
                    t,
                    tryFallback,
                    daemonLogPath,
                )
            )

            if (tryFallback) {
                // We don't want to fail the build on Gradle 9.6+ because of error diagnostic from initial attempt
                compilerMessageRenderer.lowerErrorSeveritiesToWarning()

                val compilationResult = runner.performCompilation(
                    buildSession,
                    KotlinCompilerExecutionStrategy.IN_PROCESS,
                    log,
                    compilerMessageRenderer,
                )
                compilationResult.first to KotlinCompilerExecutionStrategy.IN_PROCESS
            } else {
                CompilationResult.COMPILER_INTERNAL_ERROR to KotlinCompilerExecutionStrategy.DAEMON
            }
        }

        return try {
            val daemonCompilationResult = runner.performCompilation(
                buildSession,
                KotlinCompilerExecutionStrategy.DAEMON,
                log,
                compilerMessageRenderer,
            )
            if (daemonCompilationResult.first != CompilationResult.COMPILER_INTERNAL_ERROR) {
                daemonCompilationResult.first to KotlinCompilerExecutionStrategy.DAEMON
            } else {
                fallback(null, daemonCompilationResult.second)
            }
        } catch (e: CompilerArgumentsParseException) {
            throw e
        } catch (e: UnsupportedToolchainException) {
            // The fallback would use the same compiler, so it cannot provide the toolchain either
            throw e
        } catch (t: Throwable) {
            fallback(t, null)
        }
    }

    /**
     * Fallback to in-process on any unexpected problem, like daemon communication exception or uncaught compiler exception.
     * Normally, valid [CompilationResult] does not lead to a fallback except [CompilationResult.COMPILER_INTERNAL_ERROR].
     */
    private fun compileInNativeImageDaemon(
        buildSession: KotlinToolchains.BuildSession,
        runner: BtaCompilerRunner<*>,
        nativeImageDistPath: Path,
        log: KotlinLogger,
        tryFallback: Boolean,
        compilerMessageRenderer: ProblemsApiCompilerMessageRenderer,
        // Tasks created via KotlinJvmFactory does not have collector available
        toolingDiagnosticsCollector: KotlinToolingDiagnosticsCollector?,
    ): Pair<CompilationResult, KotlinCompilerExecutionStrategy> {
        val fallback: (Throwable?, ExecutionPolicy?) -> Pair<CompilationResult, KotlinCompilerExecutionStrategy> = { t, executionPolicy ->
            val daemonLogPath = if (executionPolicy is ExecutionPolicy.NativeImageDaemon) {
                executionPolicy[ExecutionPolicy.NativeImageDaemon.LOGS_PATH]
            } else {
                null
            }

            toolingDiagnosticsCollector?.report(
                parameters,
                KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed(
                    t,
                    tryFallback,
                    daemonLogPath,
                )
            )

            if (tryFallback) {
                // We don't want to fail the build on Gradle 9.6+ because of error diagnostic from initial attempt
                compilerMessageRenderer.lowerErrorSeveritiesToWarning()

                val compilationResult = runner.performCompilation(
                    buildSession,
                    KotlinCompilerExecutionStrategy.IN_PROCESS,
                    log,
                    compilerMessageRenderer,
                )
                compilationResult.first to KotlinCompilerExecutionStrategy.IN_PROCESS
            } else {
                CompilationResult.COMPILER_INTERNAL_ERROR to KotlinCompilerExecutionStrategy.NATIVE_DAEMON
            }
        }

        return try {
            val daemonCompilationResult = runner.performCompilation(
                buildSession,
                KotlinCompilerExecutionStrategy.NATIVE_DAEMON,
                log,
                compilerMessageRenderer,
                nativeImageDistPath = nativeImageDistPath,
            )
            if (daemonCompilationResult.first != CompilationResult.COMPILER_INTERNAL_ERROR) {
                daemonCompilationResult.first to KotlinCompilerExecutionStrategy.NATIVE_DAEMON
            } else {
                fallback(null, daemonCompilationResult.second)
            }
        } catch (e: CompilerArgumentsParseException) {
            throw e
        } catch (e: UnsupportedToolchainException) {
            // The fallback would use the same compiler, so it cannot provide the toolchain either
            throw e
        } catch (t: Throwable) {
            fallback(t, null)
        }
    }

    private fun checkNativeImageDaemonIsSupported(kotlinToolchains: KotlinToolchains) {
        if (kotlinToolchains.has(CompilerVersionTrait.COMPILER_SUPPORTS_NATIVE_IMAGE_DAEMON)) return
        val compilerVersion = kotlinToolchains.getCompilerVersion()
        val minVersion = KotlinToolingDiagnostics.NativeImageDaemonUnsupportedCompilerVersion.NATIVE_IMAGE_DAEMON_MIN_COMPILER_VERSION
        parameters.toolingDiagnosticsCollector.orNull?.report(
            parameters,
            KotlinToolingDiagnostics.NativeImageDaemonUnsupportedCompilerVersion(
                taskPath,
                compilerVersion,
                workArguments.kotlinPluginVersion,
            ),
        )
        throw KotlinDiagnosticsException(
            "Kotlin compiler version '$compilerVersion' does not support the native image daemon execution strategy. " +
                    "Use Kotlin compiler version '$minVersion' or later, or set 'kotlin.compiler.execution.strategy' to 'daemon' or 'in-process'."
        )
    }

    override fun execute() {
        metrics.addTimeMetric(START_WORKER_EXECUTION)
        metrics.startMeasure(RUN_COMPILATION_IN_WORKER)
        val buildSession = obtainBuildSession()
        val exceptionReportingKotlinLogger = ExceptionReportingKotlinLogger()
        val unsupportedFlagReportingKotlinLogger = UnsupportedFlagReportingKotlinLogger()
        val printingLogger =
            CapturingDelegatingKotlinLogger(
                getTaskLogger(
                    taskPath,
                    null,
                    BuildToolsApiCompilationWork::class.java.simpleName,
                    addLevelAsPrefix = !buildSession.kotlinToolchains.has(CompilerVersionTrait.COMPILER_RENDERS_LEVEL_PREFIX),
                ),
                workArguments.reportingSettings.buildReportMode,
            )
        val log: KotlinLogger = CompositeKotlinLogger(
            setOf(
                printingLogger,
                exceptionReportingKotlinLogger,
                unsupportedFlagReportingKotlinLogger,
            )
        )
        val compilerMessageRenderer = ProblemsApiCompilerMessageRenderer(
            suppressLogForProblemsApi = parameters.warningModeIsAll.getOrElse(false),
        )
        val runner = createRunner(
            workArguments.btaToolchain ?: error("btaToolchain is not set for task ${workArguments.taskPath}"),
            workArguments,
            metrics,
            buildSession.kotlinToolchains.compilerReleaseVersion(),
            icEventCollector,
            reportDiagnostic = { parameters.toolingDiagnosticsCollector.orNull?.report(parameters, it) },
        )
        val backup = initializeBackup(log)

        try {
            with(log) {
                kotlinDebug { "Kotlin compiler class: ${workArguments.compilerClassName}" }
                kotlinDebug {
                    val compilerClasspath =
                        workArguments.compilerFullClasspath.joinToString(File.pathSeparator) { it.normalize().absolutePath }
                    "Kotlin compiler classpath: $compilerClasspath"
                }
            }

            val executionStrategy = workArguments.compilerExecutionSettings.strategy
            val (compilationResult, effectiveExecutionStrategy) = when (executionStrategy) {
                KotlinCompilerExecutionStrategy.DAEMON -> {
                    val tryFallback = workArguments.compilerExecutionSettings.useDaemonFallbackStrategy
                    compileInDaemon(
                        buildSession,
                        runner,
                        log,
                        tryFallback,
                        compilerMessageRenderer,
                        parameters.toolingDiagnosticsCollector.orNull,
                    )
                }
                KotlinCompilerExecutionStrategy.NATIVE_DAEMON -> {
                    checkNativeImageDaemonIsSupported(buildSession.kotlinToolchains)
                    val tryFallback = workArguments.compilerExecutionSettings.useDaemonFallbackStrategy
                    val nativeImageDistPath = workArguments.compilerExecutionSettings.nativeImageDistPath?.toPath()
                        ?: throw KotlinCompilationProcessFailedException(
                            "Can't start Kotlin native image daemon, because the path to the native image distribution is not specified"
                        )
                    compileInNativeImageDaemon(
                        buildSession,
                        runner,
                        nativeImageDistPath,
                        log,
                        tryFallback,
                        compilerMessageRenderer,
                        parameters.toolingDiagnosticsCollector.orNull,
                    )
                }
                KotlinCompilerExecutionStrategy.IN_PROCESS -> runner.performCompilation(
                    buildSession,
                    KotlinCompilerExecutionStrategy.IN_PROCESS,
                    log,
                    compilerMessageRenderer,
                ).first to KotlinCompilerExecutionStrategy.IN_PROCESS
            }
            log.info(effectiveExecutionStrategy.asFinishLogMessage)
            val unsupportedFlags = unsupportedFlagReportingKotlinLogger.extractUnsupportedFlags()

            // 2.4.20+ logs bad flags past the renderer (KT-85504).
            if (compilationResult == CompilationResult.COMPILATION_ERROR &&
                !compilerMessageRenderer.hasRenderedErrors() &&
                buildSession.kotlinToolchains.has(CompilerVersionTrait.COMPILER_LOGS_ARGUMENT_ERRORS)
            ) {
                reportArgumentsRejected(buildSession, rejection = null)
            } else if (compilationResult == CompilationResult.COMPILATION_ERROR && unsupportedFlags.isNotEmpty()) {
                reportOnVersionMismatch(buildSession) { compilerVersion, pluginVersion ->
                    KotlinToolingDiagnostics.KotlinCompilerArgumentsIgnored(unsupportedFlags, compilerVersion, pluginVersion)
                }
            }
            throwExceptionIfCompilationFailed(compilationResult.asExitCode, executionStrategy)
        } catch (e: CompilerArgumentsParseException) {
            reportArgumentsRejected(buildSession, e.message)
            throw FailedCompilationException(e.message.orEmpty(), e)
        } catch (e: UnsupportedToolchainException) {
            // The diagnostic is fatal, so reporting it fails the task
            parameters.toolingDiagnosticsCollector.orNull?.report(
                parameters,
                KotlinToolingDiagnostics.KotlinCompilerPlatformUnsupported(
                    taskPath,
                    e.toolchainType.platformName,
                    e.compilerVersion,
                    workArguments.kotlinPluginVersion,
                    e,
                ),
            )
            // Tasks created via KotlinJvmFactory and the Wasm binary transform have no collector
            throw e
        } catch (e: FailedCompilationException) {
            // Restore outputs only for CompilationErrorException or OOMErrorException (see GradleKotlinCompilerWorkAction.execute)
            backup?.tryRestoringOnRecoverableException(e) { restoreAction ->
                metrics.measure(RESTORE_OUTPUT_FROM_BACKUP) {
                    log.info(DEFAULT_BACKUP_RESTORE_MESSAGE)
                    restoreAction()
                }
            }
            throw e
        } finally {
            val taskInfo = TaskExecutionInfo(
                kotlinLanguageVersion = workArguments.kotlinLanguageVersion,
                changedFiles = workArguments.incrementalCompilationEnvironment?.changedFiles,
                compilerArguments = if (workArguments.reportingSettings.includeCompilerArguments) {
                    workArguments.compilerArgumentsForReports()
                } else {
                    emptyArray()
                },
                tags = workArguments.incrementalCompilationEnvironment?.collectIcTags().orEmpty(),
            )
            workArguments.errorsFiles?.let {
                /*
                 * Use `printingLogger` here intentionally (not `log`) to avoid accidentally writing
                 * to the exception-reporting logger.
                 * After we extract messages from
                 * `exceptionReportingKotlinLogger`, it should remain silent.
                 * The extractor asserts this
                 * and will flag any further writes as misuse.
                 */
                exceptionReportingKotlinLogger.extractExceptionMessages()
                    .reportToIde(it, workArguments.kotlinPluginVersion, logger = printingLogger)
            }
            metrics.endMeasure(RUN_COMPILATION_IN_WORKER)
            val icEvents = icEventCollector?.collectedEvents ?: emptyList()
            writeIcEvents(icEvents, printingLogger)
            val result =
                TaskExecutionResult(buildMetrics = metrics.getMetrics(), taskInfo = taskInfo, icLogLines = printingLogger.capturedLines)
            TaskExecutionResults[workArguments.taskPath] = result
            backup?.deleteSnapshot()

            // Replay buffered compiler diagnostics on the worker thread (see ProblemsApiCompilerMessageRenderer).
            // Throws an exception on error, so should be last in `finally` block
            compilerMessageRenderer.replayTo(compilerDiagnosticsProblemsReporter)
        }
    }

    private fun writeIcEvents(events: List<IcEvent>, log: KotlinLogger) {
        if (events.isEmpty()) return
        val outputDir = workArguments.incrementalCompilationEnvironment?.buildDir?.resolve("json")?.toPath() ?: return

        runCatching {
            val fileName = "${System.currentTimeMillis()}.${taskPath.substringAfterLast(':')}.ic-events.json"
            outputDir.createDirectories()
            val targetFile = outputDir.resolve(fileName)
            val tempFile = outputDir.resolve("$fileName.tmp")
            try {
                tempFile.writeText(encodeIcEvents(events))
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                tempFile.deleteIfExists()
            }
        }.onFailure { e ->
            log.warn(
                "Failed to write IC event files to '${outputDir.absolutePathString()}': ${e.stackTraceToString()}"
            )
        }
    }

    private fun reportArgumentsRejected(buildSession: KotlinToolchains.BuildSession, rejection: String?) {
        reportOnVersionMismatch(buildSession) { compilerVersion, pluginVersion ->
            KotlinToolingDiagnostics.KotlinCompilerArgumentsRejected(rejection, compilerVersion, pluginVersion)
        }
    }

    private fun reportOnVersionMismatch(
        buildSession: KotlinToolchains.BuildSession,
        diagnostic: (compilerVersion: String, pluginVersion: String) -> ExecutionTimeDiagnostic,
    ) {
        val compilerVersion = buildSession.kotlinToolchains.getCompilerVersion()
        val compiler = compilerVersion.toToolingVersionOrNull() ?: return
        val pluginVersion = workArguments.kotlinPluginVersion
        if (compiler == pluginVersion.toToolingVersionOrNull()) return
        parameters.toolingDiagnosticsCollector.orNull?.report(parameters, diagnostic(compilerVersion, pluginVersion))
    }

    private fun String.toToolingVersionOrNull(): KotlinToolingVersion? = runCatching { KotlinToolingVersion(this) }.getOrNull()

    private fun obtainBuildSession(): KotlinToolchains.BuildSession = parameters.buildSessionService.get().getOrCreateBuildSession(
        parameters.classLoadersCachingService.get(),
        workArguments.compilerFullClasspath
    )

}

private fun createRunner(
    toolchain: BtaToolchain,
    workArguments: GradleKotlinCompilerWorkArguments,
    metrics: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    compilerVersion: KotlinReleaseVersion,
    icEventCollector: IcEventCollectorImpl?,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
): BtaCompilerRunner<*> {
    val icEnv = workArguments.incrementalCompilationEnvironment
    val outputDirs = workArguments.outputFiles.map(File::toPath)
    val compilerArgs = workArguments.compilerArgs.toList()
    val daemonJvmArgs = workArguments.compilerExecutionSettings.daemonJvmArgs ?: emptyList()
    val compilerArgumentsLogLevel = workArguments.compilerArgumentsLogLevel.toBtaCompilerArgumentsLogLevel()
    val generateCompilerRefIndex = workArguments.compilerExecutionSettings.generateCompilerRefIndex

    val safeIcEventCollector = if (compilerVersion >= IC_EVENT_COLLECTOR.availableSinceVersion) {
        icEventCollector
    } else {
        null
    }

    return when (toolchain) {
        BtaToolchain.JVM -> BtaCompilerRunner(
            metrics,
            JvmBuildOperationFactory(
                workArguments.btaCompilationArguments as? KgpJvmCompilationArguments
                    ?: error("Kotlin/JVM compilation arguments are not set for task ${workArguments.taskPath}"),
                workArguments.kotlinScriptExtensions.toList(),
                compilerVersion,
                reportDiagnostic,
            ),
            icEnv?.let {
                JvmIncrementalConfigurationStrategy(icEnv, outputDirs, compilerVersion)
            } ?: IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
        BtaToolchain.JS_COMPILATION -> BtaCompilerRunner(
            metrics,
            JsKlibBuildOperationFactory(compilerArgs),
            icEnv?.let {
                JsKlibIncrementalConfigurationStrategy(icEnv, workArguments.incrementalModuleInfo, outputDirs)
            } ?: IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
        BtaToolchain.JS_LINKING -> BtaCompilerRunner(
            metrics,
            JsLinkingBuildOperationFactory(compilerArgs),
            IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
        BtaToolchain.WASM_COMPILATION -> BtaCompilerRunner(
            metrics,
            WasmKlibBuildOperationFactory(compilerArgs),
            icEnv?.let {
                WasmKlibIncrementalConfigurationStrategy(icEnv, workArguments.incrementalModuleInfo, outputDirs)
            } ?: IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
        BtaToolchain.WASM_LINKING -> BtaCompilerRunner(
            metrics,
            WasmLinkingBuildOperationFactory(compilerArgs),
            IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
        BtaToolchain.METADATA -> BtaCompilerRunner(
            metrics,
            MetadataKlibBuildOperationFactory(compilerArgs),
            IncrementalConfigurationStrategy.Default,
            daemonJvmArgs,
            compilerArgumentsLogLevel,
            generateCompilerRefIndex,
            safeIcEventCollector,
        )
    }
}

private val CompilationResult.asExitCode
    get() = when (this) {
        CompilationResult.COMPILATION_ERROR -> ExitCode.COMPILATION_ERROR
        CompilationResult.COMPILER_INTERNAL_ERROR -> ExitCode.INTERNAL_ERROR
        CompilationResult.COMPILATION_OOM_ERROR -> ExitCode.OOM_ERROR
        else -> ExitCode.OK
    }

private fun KotlinCompilerArgumentsLogLevel.toBtaCompilerArgumentsLogLevel() =
    when (this) {
        KotlinCompilerArgumentsLogLevel.ERROR -> JvmCompilationOperation.CompilerArgumentsLogLevel.ERROR
        KotlinCompilerArgumentsLogLevel.WARNING -> JvmCompilationOperation.CompilerArgumentsLogLevel.WARNING
        KotlinCompilerArgumentsLogLevel.INFO -> JvmCompilationOperation.CompilerArgumentsLogLevel.INFO
        KotlinCompilerArgumentsLogLevel.DEBUG -> JvmCompilationOperation.CompilerArgumentsLogLevel.DEBUG
    }

internal object SharedApiClassesClassLoaderProvider : ParentClassLoaderProvider {
    override fun getClassLoader() = SharedApiClassesClassLoader()

    override fun hashCode() = SharedApiClassesClassLoaderProvider::class.hashCode()

    override fun equals(other: Any?) = other is SharedApiClassesClassLoaderProvider
}

private val Class<out KotlinToolchains.Toolchain>.platformName: String
    get() = when (this) {
        JvmPlatformToolchain::class.java -> "Kotlin/JVM"
        JsPlatformToolchain::class.java -> "Kotlin/JS"
        WasmPlatformToolchain::class.java -> "Kotlin/Wasm"
        KotlinMetadataPlatformToolchain::class.java -> "Kotlin metadata"
        else -> simpleName
    }
