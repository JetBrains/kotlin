/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.jetbrains.kotlin.build.report.metrics.DAEMON_INCREASED_MEMORY
import org.jetbrains.kotlin.build.report.metrics.DAEMON_MEMORY_USAGE
import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporter
import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporterImpl
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.trackers.BuildMetricsCollector
import org.jetbrains.kotlin.buildtools.internal.daemon.LogLineVisitor
import org.jetbrains.kotlin.buildtools.internal.trackers.getMetricsReporter
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.MessageVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.MetricsCollectorVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.cast
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.buildtools.internal.daemon.BtaCallbackChannel
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.CompilerServicesFacadeBase
import org.jetbrains.kotlin.daemon.common.serialization.SupportsNewDaemonMode
import org.jetbrains.kotlin.daemon.common.serialization.serialize
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.rmi.Remote
import java.rmi.server.UnicastRemoteObject
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

internal const val UNABLE_TO_GET_DAEMON = "Unable to get daemon connection"

@OptIn(ExperimentalAtomicApi::class)
@Serializable
internal abstract class BuildOperationImpl<R> : BuildOperation<R>, BuildOperation.Builder, HasSerializationHooks {
    protected constructor() : super()
    protected constructor(other: BuildOperationImpl<R>) {
        metricsCollector = other.metricsCollector
        performKgpMetricsCollection = other.performKgpMetricsCollection
        kgpMetricsCollectorOut = other.kgpMetricsCollectorOut
        enableClassloaderCache = other.enableClassloaderCache
    }

    @Transient
    protected val compilationId: Int = compilationIdCounter.incrementAndFetch()

    protected open val options: Options get() = Options(this::class) // to be removed when subclasses are also converted to serializable

    @Transient
    internal var metricsCollector: BuildMetricsCollector? = null
        set(value) {
            hasMetricsCollector = value != null
            field = value
        }

    private var hasMetricsCollector = false

    internal var performKgpMetricsCollection: Boolean = false

    internal var kgpMetricsCollectorOut: ByteArray? = null

    @Transient
    protected var kgpMetricsCollectorReporter: MessageReportingKgpMetricsReporter? = null

    internal var enableClassloaderCache: Boolean = false

    @Transient
    private val executionStarted = AtomicBoolean(false)

    protected open val warningsAsError: Boolean
        get() = false

    @Transient
    open val compilerMessageRenderer: CompilerMessageRenderer = DefaultCompilerMessageRenderer

    override fun beforeSerialization(logger: KotlinLogger): List<MessageVisitor> = buildList {
        metricsCollector?.let { add(MetricsCollectorVisitor(it)) }
        if (performKgpMetricsCollection) {
            add(KgpMetricsCollectionVisitor())
        }
    }

    override fun afterDeserialization(
        messageReporter: (Message) -> Unit,
        compilerFacade: CompilerServicesFacadeBase?,
        onCompilationFinished: (action: () -> Unit) -> Unit
    ) {
        if (hasMetricsCollector) {
            metricsCollector = MessageReportingMetricsCollector(messageReporter)
        }
        if (performKgpMetricsCollection) {
            kgpMetricsCollectorReporter = MessageReportingKgpMetricsReporter(messageReporter)
        }
    }

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: BuildOperation.Option<V>): V = when (key.id) {
        "METRICS_COLLECTOR" -> metricsCollector
        "XX_KGP_METRICS_COLLECTOR" -> performKgpMetricsCollection
        "XX_KGP_METRICS_COLLECTOR_OUT" -> kgpMetricsCollectorOut
        "ENABLE_CLASSLOADER_CACHE" -> enableClassloaderCache
        else -> throwPropertyNotFound(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: BuildOperation.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "METRICS_COLLECTOR" -> metricsCollector = value.cast()
            "XX_KGP_METRICS_COLLECTOR" -> performKgpMetricsCollection = value.cast()
            "XX_KGP_METRICS_COLLECTOR_OUT" -> kgpMetricsCollectorOut = value.cast()
            "ENABLE_CLASSLOADER_CACHE" -> enableClassloaderCache = value.cast()
            else -> throwPropertyNotFound(key.id)
        }
    }

    private fun ensureExecutionNotStarted() {
        check(executionStarted.compareAndSet(expectedValue = false, newValue = true)) {
            "Build operation $this already started execution."
        }
    }

    internal fun execute(
        projectId: ProjectId,
        executionPolicy: ExecutionPolicy,
        logger: KotlinLogger? = null,
        executionContext: ExecutionContext,
    ): R {
        ensureExecutionNotStarted()
        return executeImpl(projectId, executionPolicy, logger, executionContext)
    }

    internal abstract fun executeImpl(
        projectId: ProjectId,
        executionPolicy: ExecutionPolicy,
        logger: KotlinLogger? = null,
        executionContext: ExecutionContext,
    ): R

    internal open fun executeInDaemon(
        projectId: ProjectId,
        executionPolicy: DaemonExecutionPolicyImpl,
        logger: KotlinLogger,
        executionContext: ExecutionContext,
    ): R {
        ensureExecutionNotStarted()
        @Suppress("UNCHECKED_CAST")
        this as SupportsNewDaemonMode<R>
        @Suppress("UNCHECKED_CAST")
        this as DeepCopyable<BuildOperationImpl<R>>

        deepCopy().let { operationCopy -> // do not modify the original operation object
            val messageVisitors: List<MessageVisitor> = operationCopy.beforeSerialization(logger) + LogLineVisitor(logger)

            val loggerAdapter =
                KotlinLoggerMessageCollectorAdapter(logger, operationCopy.compilerMessageRenderer, operationCopy.warningsAsError)
            val daemon = executionContext.daemonConnectionRegistry.getCompileServiceSession(executionPolicy, logger, loggerAdapter)
                ?: error(UNABLE_TO_GET_DAEMON)
            val memoryUsageBeforeBuild = daemon.compileService.getUsedMemory(withGC = false).takeIf { it.isGood }?.get()
            // obtain the reporter once: for KGP metrics collection `getMetricsReporter` creates a new instance on every call
            val metricsReporter = operationCopy.getMetricsReporter()

            val serializedOperation = KotlinToolchainsImpl.serializer.serialize<HasSerializationHooks>(operationCopy)

            if (this is CancellableBuildOperationImpl<*>) {
                onCancel {
                    (operationCopy as CancellableBuildOperationImpl<*>).cancel()
                    daemon.compileService.cancelCompilation(daemon.sessionId, operationCopy.compilationId)
                }
            }

            val result = withExportedRemoteObjects {
                val callbackChannel = BtaCallbackChannel(KotlinToolchainsImpl.serializer, messageVisitors).unexportOnClose()
                val facade = createCompilerServicesFacade(logger, createMessageCollector(logger))?.unexportOnClose()
                try {
                    val callResult = daemon.compileService.execute(
                        daemon.sessionId,
                        operationCopy.compilationId,
                        serializedOperation,
                        callbackChannel,
                        facade,
                        loggerDebugEnabled = logger.isDebugEnabled,
                    )
                    if (callResult is CompileService.CallResult.Error) {
                        callResult.cause?.let { throw it }
                    }
                    callResult.get()
                } finally {
                    val memoryUsageAfterBuild =
                        operationCopy.runCatching { daemon.compileService.getUsedMemory(withGC = false).takeIf { it.isGood }?.get() }
                            .getOrNull()
                    if (memoryUsageAfterBuild == null || memoryUsageBeforeBuild == null) {
                        logger.debug("Unable to calculate memory usage")
                    } else {
                        metricsReporter.addMetric(DAEMON_INCREASED_MEMORY, memoryUsageAfterBuild - memoryUsageBeforeBuild)
                        metricsReporter.addMetric(DAEMON_MEMORY_USAGE, memoryUsageAfterBuild)
                    }
                }
            }
            kgpMetricsCollectorOut = mergeKgpMetrics(operationCopy.kgpMetricsCollectorOut, metricsReporter)
            return deserializeResult(result)
        }
    }

    /**
     * Merges the KGP metrics serialized by the daemon with the metrics collected on the client side (e.g., the daemon memory usage),
     * so that [kgpMetricsCollectorOut] contains both, as it does for the legacy daemon mode.
     */
    private fun mergeKgpMetrics(
        metricsFromDaemon: ByteArray?,
        clientMetricsReporter: BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>,
    ): ByteArray? {
        if (!performKgpMetricsCollection || clientMetricsReporter !is BuildMetricsReporterImpl) return metricsFromDaemon
        if (metricsFromDaemon != null) {
            @Suppress("UNCHECKED_CAST")
            val daemonMetricsReporter = ObjectInputStream(ByteArrayInputStream(metricsFromDaemon)).use { it.readObject() }
                    as BuildMetricsReporterImpl<BuildTimeMetric, BuildPerformanceMetric>
            clientMetricsReporter.addMetrics(daemonMetricsReporter.getMetrics())
        }
        return ByteArrayOutputStream().also { bos ->
            ObjectOutputStream(bos).use { it.writeObject(clientMetricsReporter) }
        }.toByteArray()
    }

    /**
     * `true` if this operation uses [org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment], so the [org.jetbrains.kotlin.buildtools.api.KotlinToolchains.BuildSession] can reuse it across operations.
     *
     * The value is checked only for in-process executions. The daemon uses `keepalive` mechanism of the compiler to cache it for the entire
     * lifetime of the daemon.
     */
    internal abstract val usesApplicationEnvironment: Boolean

    internal companion object {
        private val compilationIdCounter = AtomicInt(0)
    }

    protected open fun createMessageCollector(logger: KotlinLogger): MessageCollectorWithDiagnosticId =
        DoNothingMessageCollector()

    protected open fun createCompilerServicesFacade(
        logger: KotlinLogger,
        messageCollector: MessageCollectorWithDiagnosticId
    ): CompilerServicesFacadeBase? = null


    private inner class KgpMetricsCollectionVisitor : MessageVisitor {
        override fun accept(message: Message): Boolean = when (message) {
            is Message.PopulateKgpMetricsMessage -> {
                kgpMetricsCollectorOut = message.metricsData
                true
            }
            else -> false
        }

    }

    protected class MessageReportingKgpMetricsReporter(private val messageReporter: (Message) -> Unit) {
        fun populateMetrics(metricsData: ByteArray) {
            messageReporter(
                Message.PopulateKgpMetricsMessage(metricsData)
            )
        }
    }
}

private class DoNothingMessageCollector : MessageCollectorWithDiagnosticId {
    override fun report(
        severity: CompilerMessageSeverity,
        message: String,
        location: CompilerMessageSourceLocation?,
        diagnosticId: String?,
    ) {

    }

    override fun clear() {

    }

    override fun hasErrors(): Boolean {
        return false
    }
}

private class MessageReportingMetricsCollector(private val messageReporter: (Message) -> Unit) : BuildMetricsCollector {
    override fun collectMetric(
        name: String,
        type: BuildMetricsCollector.ValueType,
        value: Long,
    ) {
        messageReporter(
            Message.CollectMetricMessage(name, type, value)
        )
    }
}

internal class ExportedRemoteObjects : AutoCloseable {
    private val exported = ArrayDeque<Remote>()

    fun <T : Remote> T.unexportOnClose(): T = also { exported.addFirst(it) }

    override fun close() {
        var failure: Throwable? = null
        for (remote in exported) {
            try {
                UnicastRemoteObject.unexportObject(remote, true)
            } catch (e: Throwable) {
                failure?.addSuppressed(e) ?: run { failure = e }
            }
        }
        exported.clear()
        failure?.let { throw it }
    }
}

internal inline fun <R> withExportedRemoteObjects(block: ExportedRemoteObjects.() -> R): R =
    ExportedRemoteObjects().use(block)
