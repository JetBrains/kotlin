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
import org.jetbrains.kotlin.buildtools.internal.jps.JvmClientManagedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.internal.serializability.CompilerMessageVisitor
import org.jetbrains.kotlin.buildtools.internal.serializability.IcEventVisitor
import org.jetbrains.kotlin.buildtools.internal.serializability.LookupMessageVisitor
import org.jetbrains.kotlin.buildtools.internal.serializability.Message
import org.jetbrains.kotlin.buildtools.internal.serializability.MessageReportingMessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.buildtools.internal.serializability.MessageVisitor
import org.jetbrains.kotlin.buildtools.internal.serializability.cast
import org.jetbrains.kotlin.buildtools.internal.serializability.throwPropertyNotFound
import org.jetbrains.kotlin.buildtools.internal.trackers.LookupTrackerAdapter
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.jvm.plugins.PluginsLoader
import org.jetbrains.kotlin.compilerRunner.CompilerOutputParser
import org.jetbrains.kotlin.compilerRunner.OutputItemsCollectorImpl
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.daemon.client.BasicCompilerServicesWithResultsFacadeServer
import org.jetbrains.kotlin.daemon.common.*
import org.jetbrains.kotlin.incremental.components.LookupInfo
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.progress.CompilationCanceledException
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import org.jetbrains.kotlin.util.toMetadataVersion
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.ObjectOutputStream
import java.io.Serializable
import java.nio.file.Files
import java.nio.file.Path

@kotlinx.serialization.Serializable
internal abstract class BaseCompilationOperationImpl<BtaCompilerArgs : CommonCompilerArgumentsImpl, CompilerArgs : CommonCompilerArguments> :
    CancellableBuildOperationImpl<CompilationResult>, BaseCompilationOperation, BaseCompilationOperation.Builder {

    protected constructor() : super()
    protected constructor(other: BaseCompilationOperationImpl<BtaCompilerArgs, CompilerArgs>) : super(other) {
        lookupTracker = other.lookupTracker
        compilerArgumentsLogLevel = other.compilerArgumentsLogLevel
        compilerMessageRenderer = other.compilerMessageRenderer
        generateCompilerRefIndex = other.generateCompilerRefIndex
        compilerRefIndexConfiguration = other.compilerRefIndexConfiguration
        icEventCollector = other.icEventCollector
    }

    abstract override val compilerArguments: BtaCompilerArgs

    override fun afterDeserialization(messageReporter: (Message) -> Unit, compilerFacade: CompilerServicesFacadeBase?) {
        super.afterDeserialization(messageReporter, compilerFacade)
        if (hasLookupTracker) {
            lookupTracker = MessageReportingCompilerLookupTracker(messageReporter)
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

    @Transient
    var lookupTracker: CompilerLookupTracker? = null
        set(value) {
            hasLookupTracker = value != null
            field = value
        }

    private var hasLookupTracker: Boolean = false

    internal var compilerArgumentsLogLevel: CompilerArgumentsLogLevel = DEBUG

    @Transient
    override var compilerMessageRenderer: CompilerMessageRenderer = DefaultCompilerMessageRenderer

    internal var generateCompilerRefIndex: Boolean = false

    @Transient
    internal var compilerRefIndexConfiguration: CompilerRefIndexConfiguration? = null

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
            is NativeImageProcessExecutionPolicyImpl -> {
                compileInNativeImageProcess(executionPolicy, kotlinLogger, messageCollector, executionContext)
            }
            is DaemonExecutionPolicyImpl -> {
                compileWithDaemon(executionPolicy, kotlinLogger, messageCollector, executionContext)
            }
            is NativeImageDaemonExecutionPolicyImpl -> {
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
        compilerArguments.reportRestrictedViolations(kotlinLogger)
        if (compilerArguments.hasValidationErrors()) {
            compilerArguments.reportValidationErrors(kotlinLogger)
            return true
        }
        compilerArguments.reportArgumentParseWarnings(messageCollector, createAndPrepareCompilerArguments())
        return false
    }

    abstract val targetPlatform: CompileService.TargetPlatform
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
            CompilationResultCategory.BUILD_METRICS.code.takeIf { metricsCollector != null || kgpMetricsCollector },
            // Daemon would report log lines only if debug logging is enabled or metrics are requested
            CompilationResultCategory.VERBOSE_BUILD_REPORT_LINES.code.takeIf { metricsCollector != null || kgpMetricsCollector || isDebugLoggingEnabled },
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
        executionPolicy: DaemonBasedExecutionPolicy,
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

        val exitCode = try {
            daemon.compile(
                sessionId,
                arguments.toArgumentStrings(allowArgFileInValues = false).toTypedArray(),
                daemonCompileOptions,
                createCompilerServicesFacade(logger, messageCollector),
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

        return (ExitCode.entries.find { it.code == exitCode } ?: if (exitCode == 0) {
            ExitCode.OK
        } else {
            ExitCode.COMPILATION_ERROR
        }).asCompilationResult.also {
            populateMetricsCollector(metricsReporter)
        }
    }

    override fun createCompilerServicesFacade(
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
    ): CompilerServicesFacadeBase =
        BaseCompilerServicesWithResultsFacade(messageCollector, lookupTracker)

    protected fun populateMetricsCollector(metricsReporter: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>) {
        if (kgpMetricsCollector && metricsReporter is BuildMetricsReporterImpl) {
            kgpMetricsCollectorOut = ByteArrayOutputStream().apply {
                ObjectOutputStream(this).writeObject(metricsReporter)
            }.toByteArray()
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

    private fun compileInNativeImageProcess(
        executionPolicy: NativeImageProcessExecutionPolicyImpl,
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId,
        @Suppress("unused") executionContext: ExecutionContext,
    ): CompilationResult {
        logger.debug("Compiling using the native image process strategy")
        if (targetPlatform != CompileService.TargetPlatform.JVM) {
            logger.error("The native image process strategy only supports JVM compilation.")
            return COMPILATION_ERROR
        }
        if (lookupTracker != null) {
            logger.error("Lookup tracking is not supported by the native image process strategy.")
            return COMPILATION_ERROR
        }

        val arguments = createAndPrepareCompilerArguments()
        if (shouldCompileIncrementally() || this is JvmClientManagedIncrementalCompilationConfiguration) {
            logger.error("Incremental compilation is not supported by the native image process strategy.")
            return COMPILATION_ERROR
        }
        arguments.addSources()
        logCompilerArguments(logger, arguments, compilerArgumentsLogLevel)

        val workingDirectory = Files.createTempDirectory("kotlin-native-image-")
        try {
            cancellationHandle.checkCanceled()
            val argumentsFile = workingDirectory.resolve("arguments")
            Files.newBufferedWriter(argumentsFile).use { writer ->
                for (argument in arguments.toArgumentStrings(allowArgFileInValues = false)) {
                    writer.appendLine("\"${argument.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
                }
            }
            val standardOutput = workingDirectory.resolve("stdout").toFile()
            val process = ProcessBuilder(
                executionPolicy.dist.compilerExecutable.toString(),
                "-Djava.home=${CompilerSystemProperties.JAVA_HOME.safeValue}",
                "-Dkotlin.home=${executionPolicy.dist.home.toAbsolutePath()}",
                "-D${MessageRenderer.PROPERTY_KEY}=${MessageRenderer.XML.name}",
                "@${argumentsFile.toAbsolutePath()}",
            ).redirectOutput(standardOutput).start()

            val result = try {
                onCancel { process.destroyForcibly() }
                cancellationHandle.checkCanceled()
                CompilerOutputParser.parseCompilerMessagesFromReader(
                    messageCollector,
                    process.errorStream.bufferedReader(),
                    OutputItemsCollectorImpl(),
                )
                val exitCode = process.waitFor()
                when (val compilerExitCode = ExitCode.entries.find { it.code == exitCode } ?: ExitCode.INTERNAL_ERROR) {
                    ExitCode.OK if messageCollector.hasErrors() -> COMPILATION_ERROR
                    ExitCode.SCRIPT_EXECUTION_ERROR -> COMPILATION_ERROR
                    else -> compilerExitCode.asCompilationResult
                }
            } finally {
                if (process.isAlive) process.destroyForcibly().waitFor()
                process.outputStream.close()
                standardOutput.forEachLine { logger.lifecycle(it) }
            }

            val metricsReporter = getMetricsReporter()
            metricsReporter.addMetric(COMPILE_ITERATION, 1)
            populateMetricsCollector(metricsReporter)
            return result
        } catch (e: IOException) {
            logger.error("Failed to run the native image compiler.", e)
            return CompilationResult.COMPILER_INTERNAL_ERROR
        } catch (_: CompilationCanceledException) {
            throw OperationCancelledException()
        } finally {
            workingDirectory.toFile().deleteRecursively()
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

        val compilerReferenceIndexCollector = services[CompilerReferenceIndexCollector::class.java]
        if (compilationResult == CompilationResult.COMPILATION_SUCCESS && compilerReferenceIndexCollector != null) {
            val metadataVersion = LanguageVersion.fromVersionString(arguments.languageVersion)?.toMetadataVersion() ?: MetadataVersion.INSTANCE
            compilerReferenceIndexCollector.write(metadataVersion)
        }

        return compilationResult
    }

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
