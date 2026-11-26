/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import kotlinx.serialization.Transient
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.reportPerformanceData
import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.cri.CompilerRefIndexConfiguration
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation.CompilerArgumentsLogLevel
import org.jetbrains.kotlin.buildtools.api.trackers.CompilerLookupTracker
import org.jetbrains.kotlin.buildtools.api.trackers.IcEvent
import org.jetbrains.kotlin.buildtools.api.trackers.IcEventCollector
import org.jetbrains.kotlin.buildtools.internal.arguments.*
import org.jetbrains.kotlin.buildtools.internal.cri.CompilerRefIndexConfigurationImpl
import org.jetbrains.kotlin.buildtools.internal.cri.CompilerReferenceIndexCollector
import org.jetbrains.kotlin.buildtools.internal.cri.CompilerReferenceIndexCollectorProvider
import org.jetbrains.kotlin.buildtools.internal.daemon.CompilerMessageVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.IcEventVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.LookupMessageVisitor
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.buildtools.internal.daemon.MessageReportingMessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.daemon.common.serialization.MessageVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.cast
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.buildtools.internal.trackers.LookupTrackerAdapter
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.jvm.plugins.PluginsLoader
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.daemon.client.BasicCompilerServicesWithResultsFacadeServer
import org.jetbrains.kotlin.daemon.common.*
import org.jetbrains.kotlin.daemon.common.serialization.DeduplicatingMessageReportingLookupTracker
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks
import org.jetbrains.kotlin.daemon.common.serialization.SupportsNewDaemonMode
import org.jetbrains.kotlin.daemon.common.serialization.deserialize
import org.jetbrains.kotlin.daemon.common.serialization.serialize
import org.jetbrains.kotlin.incremental.components.LookupInfo
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import org.jetbrains.kotlin.util.toMetadataVersion
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.io.Serializable
import java.nio.file.Path

@kotlinx.serialization.Serializable
internal abstract class BaseCompilationOperationImpl<BtaCompilerArgs : CommonCompilerArgumentsImpl, CompilerArgs : CommonCompilerArguments> :
    CancellableBuildOperationImpl<CompilationResult>, BaseCompilationOperation, BaseCompilationOperation.Builder,
    HasSerializationHooks, SupportsNewDaemonMode<CompilationResult> {

    protected constructor() : super()
    protected constructor(other: BaseCompilationOperationImpl<BtaCompilerArgs, CompilerArgs>) : super(other) {
        lookupTracker = other.lookupTracker
        compilerArgumentsLogLevel = other.compilerArgumentsLogLevel
        compilerMessageRenderer = other.compilerMessageRenderer
        generateCompilerRefIndex = other.generateCompilerRefIndex
        compilerRefIndexConfiguration = other.compilerRefIndexConfiguration?.deepCopy()
        icEventCollector = other.icEventCollector
    }

    abstract override val compilerArguments: BtaCompilerArgs

    override fun afterDeserialization(
        messageReporter: (Message) -> Unit,
        compilerFacade: CompilerServicesFacadeBase?,
        onCompilationFinished: (action: () -> Unit) -> Unit,
    ) {
        super.afterDeserialization(messageReporter, compilerFacade, onCompilationFinished)
        if (hasLookupTracker) {
            lookupTracker =
                DeduplicatingMessageReportingLookupTracker(MessageReportingCompilerLookupTracker(messageReporter)).also { deduplicatingTracker ->
                    onCompilationFinished {
                        deduplicatingTracker.flush()
                    }
                }
        }
        if (hasIcEventCollector) {
            icEventCollector = MessageReportingIcEventCollector(messageReporter)
        }
        compilerMessageCollector = MessageReportingMessageCollectorWithDiagnosticId(messageReporter)
    }

    override fun beforeSerialization(logger: KotlinLogger): List<MessageVisitor> = buildList {
        addAll(super.beforeSerialization(logger))
        lookupTracker?.let { add(LookupMessageVisitor(it)) }
        icEventCollector?.let { add(IcEventVisitor(it)) }
        add(
            CompilerMessageVisitor(
                KotlinLoggerMessageCollectorAdapter(
                    logger,
                    compilerMessageRenderer,
                    compilerArguments.allWarningsAsErrors
                )
            )
        )
    }

    override fun deserializeResult(serializedData: SerializedDataContainer): CompilationResult {
        return KotlinToolchainsImpl.serializer.deserialize(serializedData)
    }

    override fun serializeResult(result: CompilationResult): SerializedDataContainer {
        return KotlinToolchainsImpl.serializer.serialize(result)
    }

    @Transient
    var lookupTracker: CompilerLookupTracker? = null
        set(value) {
            hasLookupTracker = value != null
            field = value
        }

    protected var hasLookupTracker: Boolean = false

    internal var compilerArgumentsLogLevel: CompilerArgumentsLogLevel = DEBUG

    @Transient
    override var compilerMessageRenderer: CompilerMessageRenderer = DefaultCompilerMessageRenderer

    internal var generateCompilerRefIndex: Boolean = false

    internal var compilerRefIndexConfiguration: CompilerRefIndexConfigurationImpl? = null

    @Transient
    var icEventCollector: IcEventCollector? = null
        set(value) {
            hasIcEventCollector = value != null
            field = value
        }

    private var hasIcEventCollector: Boolean = false

    override val warningsAsError: Boolean
        get() = compilerArguments.allWarningsAsErrors

    @Transient
    private var compilerMessageCollector: MessageCollectorWithDiagnosticId? = null

    // In-process compilation and linking run a CLICompiler, which creates and uses the shared application environment.
    override val usesApplicationEnvironment: Boolean
        get() = true

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: BaseCompilationOperation.Option<V>): V = when (key.id) {
        "LOOKUP_TRACKER" -> lookupTracker
        "COMPILER_ARGUMENTS_LOG_LEVEL" -> compilerArgumentsLogLevel
        "COMPILER_MESSAGE_RENDERER" -> compilerMessageRenderer
        "GENERATE_COMPILER_REF_INDEX" -> generateCompilerRefIndex
        "COMPILER_REF_INDEX" -> compilerRefIndexConfiguration
        "IC_EVENT_COLLECTOR" -> icEventCollector
        else -> throwPropertyNotFound(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: BaseCompilationOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "LOOKUP_TRACKER" -> lookupTracker = value.cast()
            "COMPILER_ARGUMENTS_LOG_LEVEL" -> compilerArgumentsLogLevel = value.cast()
            "COMPILER_MESSAGE_RENDERER" -> compilerMessageRenderer = value.cast()
            "GENERATE_COMPILER_REF_INDEX" -> generateCompilerRefIndex = value.cast()
            "COMPILER_REF_INDEX" -> compilerRefIndexConfiguration = value.cast()
            "IC_EVENT_COLLECTOR" -> icEventCollector = value.cast()
            else -> throwPropertyNotFound(key.id)
        }
    }

    override fun compilerRefIndexConfigurationBuilder(outputDirectory: Path): CompilerRefIndexConfiguration.Builder =
        CompilerRefIndexConfigurationImpl(outputDirectory)

    /**
     * Returns the directory an incremental compilation writes the compiler reference index to, or `null` when it isn't requested.
     *
     * [BaseCompilationOperation.COMPILER_REF_INDEX] takes precedence over the deprecated
     * [BaseCompilationOperation.GENERATE_COMPILER_REF_INDEX], which writes to the [CriToolchain.DATA_PATH] directory
     * under [icWorkingDirectory].
     * The configured directory is made absolute here because the daemon runs in a directory of its own.
     */
    internal fun compilerRefIndexDirectory(icWorkingDirectory: Path): Path? =
        compilerRefIndexConfiguration?.outputDirectory?.toAbsolutePath()
            ?: icWorkingDirectory.resolve(CriToolchain.DATA_PATH).takeIf { generateCompilerRefIndex }


    override fun executeInDaemon(
        projectId: ProjectId,
        executionPolicy: DaemonExecutionPolicyImpl,
        logger: KotlinLogger,
        executionContext: ExecutionContext,
    ): CompilationResult {
        val messageCollector = createMessageCollector(logger)
        if (reportArgumentWarningsAndErrors(logger, messageCollector)) return COMPILATION_ERROR
        val hasArgumentParsingErrors = messageCollector.hasErrors()
        val result = try {
            super.executeInDaemon(projectId, executionPolicy, logger, executionContext)
        } catch (e: IllegalStateException) {
            if (e.message == UNABLE_TO_GET_DAEMON) {
                return ExitCode.INTERNAL_ERROR.asCompilationResult
            } else {
                throw e
            }
        }
        return if (hasArgumentParsingErrors && result == COMPILATION_SUCCESS) {
            COMPILATION_ERROR
        } else {
            result
        }
    }

    override fun executeCancellableImpl(
        projectId: ProjectId,
        executionPolicy: ExecutionPolicy,
        logger: KotlinLogger?,
        executionContext: ExecutionContext,
    ): CompilationResult {
        val kotlinLogger = logger ?: DefaultKotlinLogger
        val messageCollector = compilerMessageCollector ?: createMessageCollector(kotlinLogger)

        if (reportArgumentWarningsAndErrors(kotlinLogger, messageCollector)) return COMPILATION_ERROR
        val hasArgumentParsingErrors = messageCollector.hasErrors()
        val result = when (executionPolicy) {
            InProcessExecutionPolicyImpl -> {
                compileInProcess(kotlinLogger, messageCollector, executionContext)
            }
            is DaemonExecutionPolicyImpl -> {
                compileWithDaemon(executionPolicy, kotlinLogger, messageCollector, executionContext)
            }
            else -> {
                CompilationResult.COMPILATION_ERROR.also {
                    kotlinLogger.error("Unknown execution mode: ${executionPolicy::class.qualifiedName}")
                }
            }
        }
        return if (hasArgumentParsingErrors && result == CompilationResult.COMPILATION_SUCCESS) {
            CompilationResult.COMPILATION_ERROR
        } else {
            result
        }
    }

    override fun createMessageCollector(logger: KotlinLogger): KotlinLoggerMessageCollectorAdapter =
        KotlinLoggerMessageCollectorAdapter(logger, compilerMessageRenderer, compilerArguments.allWarningsAsErrors)

    private fun reportArgumentWarningsAndErrors(
        kotlinLogger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
    ): Boolean {
        compilerArguments.reportRestrictedViolations(kotlinLogger, compilerPhase)
        if (compilerArguments.hasValidationErrors()) {
            compilerArguments.reportValidationErrors(kotlinLogger)
            return true
        }
        compilerArguments.reportArgumentParseWarnings(messageCollector, createAndPrepareCompilerArguments())
        return false
    }

    abstract val targetPlatform: CompileService.TargetPlatform

    /**
     * The compiler phase performed by the operation, for the operations of the klib-based platforms
     * having separate klib compilation and linking operations.
     *
     * It allows arguments to be restricted in one of these operations only.
     */
    protected open val compilerPhase: CompilerPhase? get() = null

    open val ktsExtensionsAsArray: Array<String>? = null

    abstract fun getIcOptionsOrNull(
        reportCategories: Array<Int>,
        reportSeverity: Int,
        requestedCompilationResults: Array<Int>,
        arguments: CompilerArgs,
    ): CompilationOptions?

    private fun toDaemonCompilationOptions(isDebugLoggingEnabled: Boolean, arguments: CompilerArgs): CompilationOptions {
        // TODO: KT-79976 automagically compute the value, related to BasicCompilerServicesWithResultsFacadeServer
        val reportCategories = buildList {
            add(ReportCategory.COMPILER_MESSAGE.code)
            if (lookupTracker != null) {
                add(ReportCategory.COMPILER_LOOKUP.code)
            }
        }.toTypedArray()

        val reportSeverity = if (compilerArguments.verbose) {
            ReportSeverity.DEBUG.code
        } else {
            ReportSeverity.INFO.code
        }

        val requestedCompilationResults = listOfNotNull(
            CompilationResultCategory.IC_COMPILE_ITERATION.code,
            CompilationResultCategory.BUILD_METRICS.code.takeIf { metricsCollector != null || performKgpMetricsCollection },
            // Daemon would report log lines only if debug logging is enabled or metrics are requested
            CompilationResultCategory.VERBOSE_BUILD_REPORT_LINES.code.takeIf { metricsCollector != null || performKgpMetricsCollection || isDebugLoggingEnabled },
            CompilationResultCategory.IC_EVENT.code.takeIf { icEventCollector != null },
        ).toTypedArray()

        return getIcOptionsOrNull(reportCategories, reportSeverity, requestedCompilationResults, arguments)
            ?: CompilationOptions(
                compilerMode = CompilerMode.NON_INCREMENTAL_COMPILER,
                targetPlatform = targetPlatform,
                reportCategories = reportCategories,
                reportSeverity = reportSeverity,
                requestedCompilationResults = requestedCompilationResults,
                kotlinScriptExtensions = ktsExtensionsAsArray,
            )
    }

    private fun compileWithDaemon(
        executionPolicy: DaemonExecutionPolicyImpl,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult {
        logger.debug("Compiling using the daemon strategy")
        (val daemon = compileService, val sessionId) = executionContext.daemonConnectionRegistry.getCompileServiceSession(
            executionPolicy,
            logger,
            messageCollector,
        ) ?: return ExitCode.INTERNAL_ERROR.asCompilationResult

        onCancel {
            daemon.cancelCompilation(sessionId, compilationId)
        }

        val arguments = createAndPrepareCompilerArguments()
        arguments.addSources()
        logCompilerArguments(logger, arguments, compilerArgumentsLogLevel)

        val rootProjectDir = getRootProjectDir()
        val daemonCompileOptions = toDaemonCompilationOptions(logger.isDebugEnabled, arguments)
        logger.info("Options for KOTLIN DAEMON: $daemonCompileOptions")

        val metricsReporter = getMetricsReporter()
        val memoryUsageBeforeBuild = daemon.getUsedMemory(withGC = false).takeIf { it.isGood }?.get()

        val compilerServicesFacade = createCompilerServicesFacade(logger, messageCollector)
        val exitCode = try {
            daemon.compile(
                sessionId,
                arguments.toArgumentStrings(allowArgFileInValues = false).toTypedArray(),
                daemonCompileOptions,
                compilerServicesFacade,
                DaemonCompilationResults(
                    logger, rootProjectDir?.toFile(), metricsReporter, icEventCollector
                ),
                compilationId
            ).get()
        } finally {
            val memoryUsageAfterBuild = runCatching { daemon.getUsedMemory(withGC = false).takeIf { it.isGood }?.get() }.getOrNull()

            if (memoryUsageAfterBuild == null || memoryUsageBeforeBuild == null) {
                logger.debug("Unable to calculate memory usage")
            } else {
                metricsReporter.addMetric(DAEMON_INCREASED_MEMORY, memoryUsageAfterBuild - memoryUsageBeforeBuild)
                metricsReporter.addMetric(DAEMON_MEMORY_USAGE, memoryUsageAfterBuild)
            }
        }

        val compilationResult = (ExitCode.entries.find { it.code == exitCode } ?: if (exitCode == 0) {
            ExitCode.OK
        } else {
            ExitCode.COMPILATION_ERROR
        }).asCompilationResult
        populateMetricsCollector(metricsReporter)

        // The daemon streams lookups and output-file mappings back through the facade, so the index is collected on the client and written here
        writeCompilerRefIndexIfSuccessful(
            (compilerServicesFacade as? CompilerReferenceIndexCollectorProvider)?.compilerReferenceIndexCollector,
            compilationResult,
            arguments,
        )

        return compilationResult
    }

    override fun createCompilerServicesFacade(
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
    ): CompilerServicesFacadeBase =
        BaseCompilerServicesWithResultsFacade(messageCollector, lookupTracker)

    protected fun populateMetricsCollector(metricsReporter: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>) {
        if (performKgpMetricsCollection && metricsReporter is BuildMetricsReporterImpl) {
            kgpMetricsCollectorOut = ByteArrayOutputStream().apply {
                ObjectOutputStream(this).writeObject(metricsReporter)
            }.toByteArray().also {
                kgpMetricsCollectorReporter?.populateMetrics(it)
            }
        }
    }

    abstract fun getRootProjectDir(): Path?

    abstract fun createAndPrepareCompilerArguments(): CompilerArgs

    abstract fun shouldCompileIncrementally(): Boolean

    protected open fun compileInProcess(
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult {
        logger.debug("Compiling using the in-process strategy")
        val arguments = createAndPrepareCompilerArguments()

        return if (shouldCompileIncrementally()) {
            compileIncrementallyInProcess(arguments, logger, messageCollector, executionContext)
        } else {
            compileInProcessWithoutIc(arguments, logger, messageCollector, executionContext)
        }
    }

    abstract fun compileIncrementallyInProcess(
        arguments: CompilerArgs,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult

    abstract fun createCompiler(): CLICompiler<CompilerArgs>

    abstract fun CompilerArgs.addSources()

    private fun compileInProcessWithoutIc(
        arguments: CompilerArgs,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        executionContext: ExecutionContext,
    ): CompilationResult {
        val compiler = createCompiler()
        arguments.addSources()
        val services = Services.Builder().apply {
            register(CompilationCanceledStatus::class.java, cancellationHandle)
            lookupTracker?.let { tracker: CompilerLookupTracker ->
                register(LookupTracker::class.java, LookupTrackerAdapter(tracker))
            }
            executionContext.classloadersCache?.let { register(PluginsLoader::class.java, it.asPluginsLoader()) }
            registerPlatformServices(logger)
        }.build()
        logCompilerArguments(logger, arguments, compilerArgumentsLogLevel)
        val metricsReporter = getMetricsReporter()
        metricsReporter.startMeasureGc()
        val compilationResult = compiler.exec(messageCollector, services, arguments).asCompilationResult
        metricsReporter.reportPerformanceData(compiler.defaultPerformanceManager.unitStats)
        metricsReporter.addMetric(COMPILE_ITERATION, 1) // in non-IC case there's always 1 iteration
        metricsReporter.endMeasureGc()

        populateMetricsCollector(metricsReporter)

        writeCompilerRefIndexIfSuccessful(
            services[CompilerReferenceIndexCollector::class.java],
            compilationResult,
            arguments,
        )

        return compilationResult
    }

    private fun writeCompilerRefIndexIfSuccessful(
        compilerReferenceIndexCollector: CompilerReferenceIndexCollector?,
        compilationResult: CompilationResult,
        arguments: CompilerArgs,
    ) {
        if (compilationResult == CompilationResult.COMPILATION_SUCCESS && compilerReferenceIndexCollector != null) {
            compilerReferenceIndexCollector.write(arguments.compilerMetadataVersion())
        }
    }

    private fun CompilerArgs.compilerMetadataVersion(): MetadataVersion =
        LanguageVersion.fromVersionString(languageVersion)?.toMetadataVersion() ?: MetadataVersion.INSTANCE

    protected open fun Services.Builder.registerPlatformServices(logger: KotlinLogger) {}

    protected fun getLookupTrackerAdapter(): LookupTracker = lookupTracker?.let { tracker ->
        LookupTrackerAdapter(tracker)
    } ?: LookupTracker.DO_NOTHING

    protected fun logCompilerArguments(
        logger: KotlinLogger,
        arguments: CompilerArgs,
        argumentsLogLevel: CompilerArgumentsLogLevel,
    ) {
        with(logger) {
            val message = "Kotlin compiler args: ${arguments.toArgumentStrings().joinToString(" ")}"
            when (argumentsLogLevel) {
                CompilerArgumentsLogLevel.ERROR -> error(message)
                CompilerArgumentsLogLevel.WARNING -> warn(message)
                CompilerArgumentsLogLevel.INFO -> info(message)
                CompilerArgumentsLogLevel.DEBUG -> debug(message)
            }
        }
    }
}

internal class MessageReportingCompilerLookupTracker(private val messageReporter: (Message) -> Unit) : CompilerLookupTracker {
    override fun recordLookup(
        filePath: String,
        scopeFqName: String,
        scopeKind: CompilerLookupTracker.ScopeKind,
        name: String,
    ) {
        messageReporter(
            Message.LookupTracker.Record(filePath, scopeFqName, scopeKind, name)
        )
    }

    override fun clear() {
        messageReporter(
            Message.LookupTracker.Clear
        )
    }
}

internal class MessageReportingIcEventCollector(private val messageReporter: (Message) -> Unit) : IcEventCollector {
    override fun collectEvents(eventsFromBta: List<IcEvent>) {
        messageReporter(Message.IcEventCollector.CollectEvents(eventsFromBta))
    }
}


private class BaseCompilerServicesWithResultsFacade(
    messageCollector: MessageCollectorWithDiagnosticId,
    val lookupTracker: CompilerLookupTracker? = null,
) : BasicCompilerServicesWithResultsFacadeServer(messageCollector) {
    override fun report(category: Int, severity: Int, message: String?, attachment: Serializable?) {
        when (category) {
            ReportCategory.COMPILER_LOOKUP.code -> {
                attachment as LookupInfo?
                if (attachment == null) {
                    lookupTracker?.clear()
                } else {
                    lookupTracker?.recordLookup(
                        attachment.filePath,
                        attachment.scopeFqName,
                        CompilerLookupTracker.ScopeKind.valueOf(attachment.scopeKind.name),
                        attachment.name
                    )
                }
            }
            else -> super.report(category, severity, message, attachment)
        }
    }
}
