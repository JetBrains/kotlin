/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION_ERROR", "OVERRIDE_DEPRECATION")
@file:OptIn(ExperimentalBuildToolsApi::class)

package org.jetbrains.kotlin.daemon

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.impl.ZipHandler
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.build.DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS
import org.jetbrains.kotlin.build.report.DoNothingBuildReporter
import org.jetbrains.kotlin.build.report.RemoteBuildReporter
import org.jetbrains.kotlin.build.report.RemoteReporter
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.reportPerformanceData
import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks
import org.jetbrains.kotlin.cli.common.CLICompiler
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.repl.ReplCheckResult
import org.jetbrains.kotlin.cli.common.repl.ReplCodeLine
import org.jetbrains.kotlin.cli.common.repl.ReplCompileResult
import org.jetbrains.kotlin.cli.js.K2JSCompiler
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtFileSystem
import org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.daemon.common.*
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.SerializationFormat
import org.jetbrains.kotlin.daemon.common.serialization.SupportsNewDaemonMode
import org.jetbrains.kotlin.daemon.common.serialization.deserialize
import org.jetbrains.kotlin.daemon.common.serialization.serialize
import org.jetbrains.kotlin.daemon.report.CompileServicesFacadeMessageCollector
import org.jetbrains.kotlin.daemon.report.DaemonMessageReporter
import org.jetbrains.kotlin.daemon.report.getBuildReporter
import org.jetbrains.kotlin.incremental.*
import org.jetbrains.kotlin.incremental.components.*
import org.jetbrains.kotlin.incremental.multiproject.EmptyModulesApiHistory
import org.jetbrains.kotlin.incremental.multiproject.ModulesApiHistoryJs
import org.jetbrains.kotlin.incremental.parsing.classesFqNames
import org.jetbrains.kotlin.incremental.storage.FileLocations
import org.jetbrains.kotlin.load.kotlin.incremental.components.IncrementalCompilationComponents
import org.jetbrains.kotlin.progress.CompilationCanceledException
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import org.jetbrains.kotlin.progress.ProgressIndicatorAndCompilationCanceledStatus
import org.jetbrains.kotlin.util.PerformanceManager.DumpFormat
import org.jetbrains.kotlin.util.PhaseType
import org.jetbrains.kotlin.util.Time
import org.jetbrains.kotlin.util.forEachPhaseMeasurement
import org.jetbrains.kotlin.util.getLinesPerSecond
import org.jetbrains.kotlin.util.getValueOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.ObjectOutputStream
import java.rmi.NoSuchObjectException
import java.rmi.registry.Registry
import java.rmi.server.UnicastRemoteObject
import java.util.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentSkipListMap
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.concurrent.read
import kotlin.concurrent.schedule
import kotlin.concurrent.write
import kotlin.io.path.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists

const val REMOTE_STREAM_BUFFER_SIZE = 4096

fun nowSeconds() = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime())

interface CompilerSelector {
    operator fun get(targetPlatform: CompileService.TargetPlatform): CLICompiler<*>
}

interface EventManager {
    fun onCompilationFinished(f: () -> Unit)
}

class EventManagerImpl : EventManager, AutoCloseable {
    val onCompilationFinished = arrayListOf<() -> Unit>()

    override fun onCompilationFinished(f: () -> Unit) {
        onCompilationFinished.add(f)
    }

    fun fireCompilationFinished() {
        onCompilationFinished.forEach { it() }
    }

    override fun close() = fireCompilationFinished()
}

abstract class CompileServiceImplBase(
    val daemonOptions: DaemonOptions,
    val compilerId: CompilerId,
    val javaLanguageVersion: JavaLanguageVersion,
    val port: Int,
    val timer: Timer,
    val onShutdown: () -> Unit,
) : CompileService {
    protected val log by lazy { Logger.getLogger("compiler") }

    init {
        CompilerSystemProperties.KOTLIN_COMPILER_ENVIRONMENT_KEEPALIVE_PROPERTY.value = "true"
    }

    protected class OneShotDisposable(disposable: Disposable?) {
        val disposableReference = AtomicReference<Disposable?>(disposable)

        fun dispose() {
            val disposable = disposableReference.getAndSet(null)
            disposable?.let {
                Disposer.dispose(it)
            }
        }
    }

    protected fun Disposable.asOneShot(): OneShotDisposable = OneShotDisposable(this)

    // wrapped in a class to encapsulate alive check logic
    protected data class ClientOrSessionProxy<out T : Any>(
        val aliveFlagPath: String?,
        val data: T? = null,
        private val disposable: OneShotDisposable? = null,
    ) {
        val isAlive: Boolean
            get() = aliveFlagPath?.let { File(it).exists() } ?: true // assuming that if no file was given, the client is alive

        fun dispose() {
            disposable?.dispose()
        }
    }

    protected val compilationsCounter = AtomicInteger(0)

    protected val classpathWatcher = LazyClasspathWatcher(compilerId.compilerClasspath)

    enum class Aliveness {
        // !!! ordering of values is used in state comparison
        Dying,
        LastSession, Alive
    }

    protected class SessionsContainer {

        private val lock = ReentrantReadWriteLock()
        private val sessions: MutableMap<Int, ClientOrSessionProxy<Any>> = hashMapOf()
        private val sessionsIdCounter = AtomicInteger(0)

        val lastSessionId get() = sessionsIdCounter.get()

        fun <T : Any> leaseSession(session: ClientOrSessionProxy<T>): Int = lock.write {
            val newId = getValidId(sessionsIdCounter) {
                it != CompileService.NO_SESSION && !sessions.containsKey(it)
            }
            sessions.put(newId, session)
            newId
        }

        fun isEmpty(): Boolean = lock.read { sessions.isEmpty() }

        operator fun get(sessionId: Int) = lock.read { sessions[sessionId] }

        fun remove(sessionId: Int): Boolean = lock.write {
            sessions.remove(sessionId)?.apply { dispose() } != null
        }

        fun cleanDead(): Boolean {
            var anyDead = false
            lock.read {
                val toRemove = sessions.filterValues { !it.isAlive }
                if (toRemove.isNotEmpty()) {
                    anyDead = true
                    lock.write {
                        toRemove.forEach { sessions.remove(it.key)?.dispose() }
                    }
                }
            }
            return anyDead
        }
    }

    // TODO: encapsulate operations on state here
    protected class CompileServiceState {
        private val clientsLock = ReentrantReadWriteLock()
        private val clientProxies: MutableSet<ClientOrSessionProxy<Any>> = hashSetOf()

        val sessions = SessionsContainer()

        val delayedShutdownQueued = AtomicBoolean(false)

        var alive = AtomicInteger(Aliveness.Alive.ordinal)

        val aliveClientsCount: Int get() = clientProxies.size

        private val _clientsCounter = AtomicInteger(0)

        val clientsCounter get() = _clientsCounter.get()

        fun addClient(aliveFlagPath: String?) {
            clientsLock.write {
                _clientsCounter.incrementAndGet()
                clientProxies.add(ClientOrSessionProxy(aliveFlagPath))
            }
        }

        fun getClientsFlagPaths(): List<String> = clientsLock.read {
            clientProxies.mapNotNull { it.aliveFlagPath }
        }

        private inline fun <T> Iterable<T>.cleanMatching(
            lock: ReentrantReadWriteLock,
            crossinline pred: (T) -> Boolean,
            crossinline clean: (T) -> Unit,
        ): Boolean {
            var anyDead = false
            lock.read {
                val toRemove = filter(pred)
                if (toRemove.isNotEmpty()) {
                    anyDead = true
                    lock.write {
                        toRemove.forEach(clean)
                    }
                }
            }
            return anyDead
        }

        fun cleanDeadClients(): Boolean =
            clientProxies.cleanMatching(clientsLock, { !it.isAlive }, { if (clientProxies.remove(it)) it.dispose() })
    }

    protected val state = CompileServiceState()

    protected fun Int.toAlivenessName(): String =
        try {
            Aliveness.entries[this].name
        } catch (_: Throwable) {
            "invalid($this)"
        }

    @Volatile
    protected var _lastUsedSeconds = nowSeconds()
    abstract protected val lastUsedSeconds: Long

    protected var runFile: File

    init {
        val runFileDir = File(daemonOptions.runFilesPathOrDefault)
        runFileDir.mkdirs()
        runFile = File(
            runFileDir,
            makeRunFilenameString(
                timestamp = "%tFT%<tH-%<tM-%<tS.%<tLZ".format(Calendar.getInstance(TimeZone.getTimeZone("Z"))),
                digest = makeRunFileDigest(javaLanguageVersion, compilerId.compilerClasspath.map { Path(it) }),
                port = port.toString()
            )
        )
        try {
            val secret = DaemonConnectionAuth.generateSecret()
            createRunFileWithSecret(runFile, secret)
            DaemonConnectionAuth.setOwnSecret(secret)
        } catch (e: Throwable) {
            throw IllegalStateException("Unable to create run file '${runFile.absolutePath}'", e)
        }
        runFile.deleteOnExit()
    }

    protected fun postReleaseCompileSession(): CompileService.CallResult<Nothing> {
        if (state.sessions.isEmpty()) {
            // TODO: and some goes here
        }
        val _ = timer.schedule(0) {
            periodicAndAfterSessionCheck()
        }
        return CompileService.CallResult.Ok()
    }

    protected abstract fun periodicAndAfterSessionCheck()
    protected abstract fun periodicSeldomCheck()
    protected abstract fun initiateElections()

    protected inline fun exceptionLoggingTimerThread(body: () -> Unit) {
        try {
            body()
        } catch (e: Throwable) {
            System.err.println("Exception in timer thread: " + e.message)
            e.printStackTrace(System.err)
            log.log(Level.SEVERE, "Exception in timer thread", e)
            if (e is LinkageError) {
                onShutdown()
            }
        }
    }

    protected fun getPerformanceMetrics(compiler: CLICompiler<CommonCompilerArguments>): List<BuildMetricsValue> {
        val performanceMetrics = ArrayList<BuildMetricsValue>()
        val performanceManager = compiler.defaultPerformanceManager
        val moduleStats = performanceManager.unitStats
        if (moduleStats.linesCount > 0) {
            performanceMetrics.add(BuildMetricsValue(CompilationPerformanceMetrics.SOURCE_LINES_NUMBER, moduleStats.linesCount.toLong()))
        }

        var codegenTime = Time.ZERO

        fun reportLps(lpsMetrics: CompilationPerformanceMetrics, time: Time) {
            if (time != Time.ZERO) {
                performanceMetrics.add(BuildMetricsValue(lpsMetrics, moduleStats.getLinesPerSecond(time).toLong()))
            }
        }

        moduleStats.forEachPhaseMeasurement { phaseType, time ->
            if (time == null) return@forEachPhaseMeasurement

            val metrics = when (phaseType) {
                PhaseType.Initialization -> CompilationPerformanceMetrics.COMPILER_INITIALIZATION
                PhaseType.Analysis -> CompilationPerformanceMetrics.CODE_ANALYSIS
                // TODO: Report `IrGeneration` (FIR2IR) time
                PhaseType.IrLowering -> {
                    codegenTime += time
                    null
                }
                PhaseType.Backend -> {
                    codegenTime += time
                    null
                }
                else -> null
            }
            if (metrics != null) {
                performanceMetrics.add(BuildMetricsValue(metrics, time.millis))
                if (phaseType == PhaseType.Analysis) {
                    reportLps(CompilationPerformanceMetrics.ANALYSIS_LPS, time)
                }
            }
        }

        if (codegenTime != Time.ZERO) {
            performanceMetrics.add(BuildMetricsValue(CompilationPerformanceMetrics.CODE_GENERATION, codegenTime.millis))
            reportLps(CompilationPerformanceMetrics.CODE_GENERATION_LPS, codegenTime)
        }

        return performanceMetrics
    }

    protected inline fun <ServicesFacadeT : CompilerServicesFacadeBase, JpsServicesFacadeT, CompilationResultsT> compileImpl(
        sessionId: Int,
        compilerArguments: Array<out String>,
        compilationOptions: CompilationOptions,
        servicesFacade: ServicesFacadeT,
        compilationResults: CompilationResultsT,
        hasIncrementalCaches: JpsServicesFacadeT.() -> Boolean,
        createMessageCollector: (ServicesFacadeT, CompilationOptions, warningsAsErrors: Boolean) -> MessageCollector,
        createReporter: (ServicesFacadeT, CompilationOptions) -> DaemonMessageReporter,
        createServices: (JpsServicesFacadeT, EventManager, Profiler) -> Services,
        getICReporter: (ServicesFacadeT, CompilationResultsT & Any, CompilationOptions) -> RemoteBuildReporter<BuildTimeMetric, BuildPerformanceMetric>,
        compilationId: Int? = null,
    ) = kotlin.run {
        maybeWaitForTestStart()
        val daemonReporter = createReporter(servicesFacade, compilationOptions)
        val targetPlatform = compilationOptions.targetPlatform
        log.info("Starting compilation with args: " + compilerArguments.joinToString(" "))

        val compilerForPlatform = when (targetPlatform) {
            CompileService.TargetPlatform.JVM -> K2JVMCompiler()
            CompileService.TargetPlatform.JS -> K2JSCompiler()
            CompileService.TargetPlatform.WASM -> KotlinWasmCompiler()
            CompileService.TargetPlatform.METADATA -> KotlinMetadataCompiler()
        }
        @Suppress("UNCHECKED_CAST")
        val compiler = compilerForPlatform as CLICompiler<CommonCompilerArguments>

        val k2PlatformArgs = compiler.createArguments()
        parseCommandLineArguments(compilerArguments.asList(), k2PlatformArgs)

        val messageCollector = createMessageCollector(servicesFacade, compilationOptions, k2PlatformArgs.allWarningsAsErrors)

        if (k2PlatformArgs.diagnostics.hasFatalError) {
            messageCollector.reportCliArgumentFatalDiagnostics(k2PlatformArgs)
            CompileService.CallResult.Good(ExitCode.COMPILATION_ERROR.code)
        } else when (compilationOptions.compilerMode) {
            CompilerMode.JPS_COMPILER -> {
                @Suppress("UNCHECKED_CAST")
                servicesFacade as JpsServicesFacadeT
                withIncrementalCompilation(k2PlatformArgs, enabled = servicesFacade.hasIncrementalCaches()) {
                    doCompile(sessionId, daemonReporter, tracer = null, compilationId = compilationId) { eventManger, profiler, _ ->
                        val services = createServices(servicesFacade, eventManger, profiler)
                        val exitCode = compiler.exec(messageCollector, services, k2PlatformArgs)

                        compilationResults.also {
                            val compilationResult = it as CompilationResults
                            getPerformanceMetrics(compiler).forEach {
                                compilationResult.add(CompilationResultCategory.BUILD_METRICS.code, it)
                            }
                        }

                        exitCode
                    }
                }
            }
            CompilerMode.NON_INCREMENTAL_COMPILER -> {
                doCompile(sessionId, daemonReporter, tracer = null, compilationId = compilationId) { _, _, compilationCanceled ->
                    val lookupTracker = if (ReportCategory.COMPILER_LOOKUP.code in compilationOptions.reportCategories) {
                        RemoteLookupTracker(servicesFacade)
                    } else null
                    val icReporter = if (compilationResults != null) {
                        getICReporter(servicesFacade, compilationResults, compilationOptions)
                    } else {
                        DoNothingBuildReporter
                    }
                    try {
                        icReporter.startMeasureGc()
                        val exitCode = compiler.exec(
                            messageCollector,
                            Services.Builder().apply {
                                compilationCanceled?.let { register(CompilationCanceledStatus::class.java, it) }
                                lookupTracker?.let { register(LookupTracker::class.java, lookupTracker) }
                            }.build(),
                            k2PlatformArgs
                        )
                        icReporter.reportPerformanceData(compiler.defaultPerformanceManager.unitStats)
                        val perfString = compiler.defaultPerformanceManager.createPerformanceReport(dumpFormat = DumpFormat.PlainText)
                        compilationResults?.also {
                            (it as CompilationResults).add(
                                CompilationResultCategory.BUILD_REPORT_LINES.code,
                                ArrayList(perfString.split("\n"))
                            )
                        }
                        icReporter.addMetric(COMPILE_ITERATION, 1) // in non-IC case there's always 1 iteration
                        icReporter.endMeasureGc()
                        exitCode
                    } finally {
                        if (icReporter is RemoteReporter) {
                            icReporter.flush()
                        }
                    }
                }
            }
            CompilerMode.INCREMENTAL_COMPILER -> {
                val gradleIncrementalArgs = compilationOptions as IncrementalCompilationOptions
                val gradleIncrementalServicesFacade = servicesFacade
                val lookupTracker = if (ReportCategory.COMPILER_LOOKUP.code in compilationOptions.reportCategories) {
                    RemoteLookupTracker(servicesFacade)
                } else null

                when (targetPlatform) {
                    CompileService.TargetPlatform.JVM -> withIncrementalCompilation(k2PlatformArgs) {
                        doCompile(sessionId, daemonReporter, tracer = null, compilationId = compilationId) { _, _, compilationCanceled ->
                            execIncrementalCompiler(
                                k2PlatformArgs as K2JVMCompilerArguments,
                                gradleIncrementalArgs,
                                messageCollector,
                                getICReporter(
                                    gradleIncrementalServicesFacade,
                                    compilationResults!!,
                                    gradleIncrementalArgs
                                ),
                                compilationCanceled,
                                lookupTracker,
                                gradleIncrementalArgs.configurationInputs,
                            )
                        }
                    }
                    CompileService.TargetPlatform.JS -> withJsIC(k2PlatformArgs) {
                        doCompile(sessionId, daemonReporter, tracer = null, compilationId = null) { _, _, _ ->
                            execJsIncrementalCompiler(
                                k2PlatformArgs as K2JSCompilerArguments,
                                gradleIncrementalArgs,
                                messageCollector,
                                getICReporter(
                                    gradleIncrementalServicesFacade,
                                    compilationResults!!,
                                    gradleIncrementalArgs
                                ),
                                lookupTracker,
                                gradleIncrementalArgs.configurationInputs
                            )
                        }
                    }
                    CompileService.TargetPlatform.WASM -> withJsIC(k2PlatformArgs) {
                        doCompile(sessionId, daemonReporter, tracer = null, compilationId = null) { _, _, _ ->
                            execJsIncrementalCompiler(
                                k2PlatformArgs as KotlinWasmCompilerArguments,
                                gradleIncrementalArgs,
                                messageCollector,
                                getICReporter(
                                    gradleIncrementalServicesFacade,
                                    compilationResults!!,
                                    gradleIncrementalArgs
                                ),
                                lookupTracker,
                                gradleIncrementalArgs.configurationInputs
                            )
                        }
                    }
                    else -> throw IllegalStateException("Incremental compilation is not supported for target platform: $targetPlatform")

                }
            }
        }
    }

    @PublishedApi
    internal fun maybeWaitForTestStart() {
        if (CompilerSystemProperties.COMPILE_WAIT_BEFORE_COMPILATION_FOR_TESTS.value == "true") {
            val daemonStartFile = Path(daemonOptions.runFilesPathOrDefault, "daemon-test-start")
            log.info("Waiting for file ${daemonStartFile.absolutePathString()} to appear...")
            repeat(10) {
                if (daemonStartFile.exists()) {
                    log.info("Found ${daemonStartFile.absolutePathString()}. Starting compilation.")
                    return@repeat
                }
                Thread.sleep(500)
            }
            log.info("Didn't find ${daemonStartFile.absolutePathString()} after 5000ms, starting compilation anyway.")
        }
    }

    protected inline fun doCompile(
        sessionId: Int,
        daemonMessageReporter: DaemonMessageReporter,
        tracer: RemoteOperationsTracer?,
        compilationId: Int?,
        body: (EventManager, Profiler, CompilationCanceledStatus?) -> ExitCode,
    ): CompileService.CallResult<Int> = run {
        log.fine("alive!")
        withValidClientOrSessionProxy(sessionId) { session: ClientOrSessionProxy<Any>? ->
            val runningCompilations = compilationId?.let { compilationId ->
                (session?.data as? CompileSessionData)?.runningCompilations?.also { runningCompilations ->
                    runningCompilations.add(compilationId)
                }
            }

            val compilationCanceledStatus = runningCompilations?.getCompilationCanceledStatus(compilationId)

            tracer?.before("compile")
            val rpcProfiler = if (daemonOptions.reportPerf) WallAndThreadTotalProfiler() else DummyProfiler()
            val eventManager = EventManagerImpl()
            try {
                log.fine("trying get exitCode")
                val exitCode = checkedCompile(daemonMessageReporter, rpcProfiler) {
                    body(eventManager, rpcProfiler, compilationCanceledStatus).code
                }
                CompileService.CallResult.Good(exitCode)
            } finally {
                runningCompilations?.remove(compilationId)
                // the compiler doesn't clean up the ThreadLocal inside ProgressIndicatorAndCompilationCanceledStatus, so let's do it here
                ProgressIndicatorAndCompilationCanceledStatus.setCompilationCanceledStatus(null)
                eventManager.fireCompilationFinished()
                tracer?.after("compile")
            }
        }
    }

    fun Long.ms() = TimeUnit.NANOSECONDS.toMillis(this)
    fun Long.kb() = this / 1024

    protected inline fun <R> checkedCompile(
        daemonMessageReporter: DaemonMessageReporter,
        rpcProfiler: Profiler,
        body: () -> R,
    ): R {
        try {
            val profiler = if (daemonOptions.reportPerf) WallAndThreadAndMemoryTotalProfiler(withGC = false) else DummyProfiler()

            val res = profiler.withMeasure(null, body)

            val endMem = if (daemonOptions.reportPerf) usedMemory(withGC = false) else 0L

            log.info("Done with result $res")

            if (daemonOptions.reportPerf) {
                val pc = profiler.getTotalCounters()
                val rpc = rpcProfiler.getTotalCounters()

                "PERF: Compile on daemon: ${pc.time.ms()} ms; thread: user ${pc.threadUserTime.ms()} ms, sys ${(pc.threadTime - pc.threadUserTime).ms()} ms; rpc: ${rpc.count} calls, ${rpc.time.ms()} ms, thread ${rpc.threadTime.ms()} ms; memory: ${endMem.kb()} kb (${
                    "%+d".format(
                        pc.memory.kb()
                    )
                } kb)".let {
                    daemonMessageReporter.report(ReportSeverity.INFO, it)
                    log.info(it)
                }

                // this will only be reported if if appropriate (e.g. ByClass) profiler is used
                for ([obj, counters] in rpcProfiler.getCounters()) {
                    "PERF: rpc by $obj: ${counters.count} calls, ${counters.time.ms()} ms, thread ${counters.threadTime.ms()} ms".let {
                        daemonMessageReporter.report(ReportSeverity.INFO, it)
                        log.info(it)
                    }
                }
            }
            return res
        }
        // TODO: consider possibilities to handle OutOfMemory
        catch (e: Throwable) {
            log.log(
                Level.SEVERE,
                "Exception: $e\n  ${e.stackTrace.joinToString("\n  ")}${
                    if (e.cause != null && e.cause != e) {
                        "\nCaused by: ${e.cause}\n  ${e.cause!!.stackTrace.joinToString("\n  ")}"
                    } else ""
                }"
            )
            throw e
        }
    }


    // -----------------------------------------------------------------------
    // internal implementation stuff

    // TODO: consider matching compilerId coming from outside with actual one
    //    private val selfCompilerId by lazy {
    //        CompilerId(
    //                compilerClasspath = System.getProperty("java.class.path")
    //                                            ?.split(File.pathSeparator)
    //                                            ?.map { File(it) }
    //                                            ?.filter { it.exists() }
    //                                            ?.map { it.absolutePath }
    //                                    ?: listOf(),
    //                compilerVersion = loadKotlinVersionFromResource()
    //        )
    //    }

    fun startDaemonElections() {
        val _ = timer.schedule(10) {
            exceptionLoggingTimerThread { initiateElections() }
        }
    }

    fun configurePeriodicActivities() {
        log.info("Periodic liveness check activities configured")
        val _ = timer.schedule(delay = DAEMON_PERIODIC_CHECK_INTERVAL_MS, period = DAEMON_PERIODIC_CHECK_INTERVAL_MS) {
            exceptionLoggingTimerThread { periodicAndAfterSessionCheck() }
        }
        val _ = timer.schedule(delay = DAEMON_PERIODIC_SELDOM_CHECK_INTERVAL_MS + 100, period = DAEMON_PERIODIC_SELDOM_CHECK_INTERVAL_MS) {
            exceptionLoggingTimerThread { periodicSeldomCheck() }
        }
    }

    protected inline fun <R> ifAliveChecksImpl(
        minAliveness: Aliveness = Aliveness.LastSession,
        body: () -> CompileService.CallResult<R>,
    ): CompileService.CallResult<R> {
        val curState = state.alive.get()
        return when {
            curState < minAliveness.ordinal -> {
                val stackTrace = Thread.currentThread().stackTrace
                // the depth to extract stacktrace element like `org.jetbrains.kotlin.daemon.CompileServiceImpl.registerClient`
                val rmiBusinessCallDepth = 1
                val callSource = stackTrace.getOrNull(rmiBusinessCallDepth)?.let { " Operation: $it" }
                    ?: Thread.currentThread().stackTrace.joinToString(prefix = " at ", separator = "\n at ")
                log.info(
                    """
                    |Cannot perform operation, requested state: ${minAliveness.name} > actual: ${curState.toAlivenessName()}
                    |$callSource
                    """.trimMargin()
                )
                CompileService.CallResult.Dying()
            }
            else -> {
                try {
                    body()
                } catch (e: Throwable) {
                    log.log(Level.SEVERE, "Exception", e)
                    CompileService.CallResult.Error(e)
                }
            }
        }
    }

    protected inline fun <R> withValidClientOrSessionProxy(
        sessionId: Int,
        body: (ClientOrSessionProxy<Any>?) -> CompileService.CallResult<R>,
    ): CompileService.CallResult<R> {
        val session: ClientOrSessionProxy<Any>? =
            if (sessionId == CompileService.NO_SESSION) null
            else state.sessions[sessionId] ?: return CompileService.CallResult.Error("Unknown or invalid session $sessionId")
        try {
            compilationsCounter.incrementAndGet()
            return body(session)
        } finally {
            _lastUsedSeconds = nowSeconds()
        }
    }

    protected fun execJsIncrementalCompiler(
        args: CommonJsAndWasmCompilerArguments,
        incrementalCompilationOptions: IncrementalCompilationOptions,
        compilerMessageCollector: MessageCollector,
        reporter: RemoteBuildReporter<BuildTimeMetric, BuildPerformanceMetric>,
        lookupTracker: LookupTracker? = null,
        configurationInputs: ConfigurationInputs? = null,
    ): ExitCode {
        reporter.startMeasureGc()
        @Suppress("DEPRECATION") // TODO: get rid of that parsing KT-62759
        val allKotlinFiles = extractKotlinSourcesFromFreeCompilerArguments(args, setOf("kt"), includeJavaSources = false)

        val workingDir = incrementalCompilationOptions.workingDir
        val modulesApiHistory = incrementalCompilationOptions.multiModuleICSettings?.run {
            val modulesInfo = incrementalCompilationOptions.modulesInfo
                ?: error("The build is configured to use the history-file based IC approach, but doesn't provide the modulesInfo")
            val rootProjectDir = incrementalCompilationOptions.rootProjectDir
                ?: error("rootProjectDir is expected to be non null when the history-file based IC approach is used")
            ModulesApiHistoryJs(rootProjectDir, modulesInfo)
        } ?: EmptyModulesApiHistory

        val projectDir = incrementalCompilationOptions.rootProjectDir
        val buildDir = incrementalCompilationOptions.buildDir
        val fileLocations = if (projectDir != null && buildDir != null) {
            FileLocations(projectDir, buildDir)
        } else null

        val compiler = IncrementalJsCompilerRunner(
            workingDir = workingDir,
            reporter = reporter,
            buildHistoryFile = incrementalCompilationOptions.multiModuleICSettings?.buildHistoryFile,
            modulesApiHistory = modulesApiHistory,
            icFeatures = incrementalCompilationOptions.icFeatures,
            lookupTrackerDelegate = lookupTracker ?: LookupTracker.DO_NOTHING,
            classpathChanges = incrementalCompilationOptions.classpathChanges,
        )
        return try {
            compiler.compile(
                allKotlinFiles,
                args,
                compilerMessageCollector,
                incrementalCompilationOptions.sourceChanges.toChangedFiles(),
                fileLocations = fileLocations,
                configurationInputs = configurationInputs,
            )
        } finally {
            reporter.endMeasureGc()
            reporter.flush()
        }
    }

    private fun SourcesChanges.toChangedFiles(): ChangedFiles = when (this) {
        is SourcesChanges.Unknown -> ChangedFiles.Unknown
        is SourcesChanges.ToBeCalculated -> ChangedFiles.DeterminableFiles.ToBeComputed
        is SourcesChanges.Known -> ChangedFiles.DeterminableFiles.Known(modifiedFiles, removedFiles)
    }

    protected fun execIncrementalCompiler(
        k2jvmArgs: K2JVMCompilerArguments,
        incrementalCompilationOptions: IncrementalCompilationOptions,
        compilerMessageCollector: MessageCollector,
        reporter: RemoteBuildReporter<BuildTimeMetric, BuildPerformanceMetric>,
        compilationCanceledStatus: CompilationCanceledStatus? = null,
        lookupTracker: LookupTracker? = null,
        configurationInputs: ConfigurationInputs?,
    ): ExitCode {
        reporter.startMeasureGc()
        val allKotlinJvmExtensions = (DEFAULT_KOTLIN_SOURCE_FILES_EXTENSIONS +
                (incrementalCompilationOptions.kotlinScriptExtensions ?: emptyArray())).toSet()

        @Suppress("DEPRECATION") // TODO: get rid of that parsing KT-62759
        val allSourceFiles = extractKotlinSourcesFromFreeCompilerArguments(k2jvmArgs, allKotlinJvmExtensions, includeJavaSources = true)

        val workingDir = incrementalCompilationOptions.workingDir

        val rootProjectDir = incrementalCompilationOptions.rootProjectDir
        val buildDir = incrementalCompilationOptions.buildDir

        val verifiedPreciseJavaTracking = k2jvmArgs.disablePreciseJavaTrackingIfK2(
            usePreciseJavaTrackingByDefault = incrementalCompilationOptions.icFeatures.usePreciseJavaTracking
        )

        val compiler = if (incrementalCompilationOptions.useJvmFirRunner) {
            IncrementalFirJvmCompilerRunner(
                workingDir,
                reporter,
                kotlinSourceFilesExtensions = allKotlinJvmExtensions,
                outputDirs = incrementalCompilationOptions.outputFiles,
                classpathChanges = incrementalCompilationOptions.classpathChanges,
                icFeatures = incrementalCompilationOptions.icFeatures.copy(
                    usePreciseJavaTracking = verifiedPreciseJavaTracking
                ),
                compilationCanceledStatus = compilationCanceledStatus,
                compilerRefIndexDirectory = incrementalCompilationOptions.compilerRefIndexDirectory,
                lookupTrackerDelegate = lookupTracker ?: LookupTracker.DO_NOTHING,
            )
        } else {
            IncrementalJvmCompilerRunner(
                workingDir,
                reporter,
                outputDirs = incrementalCompilationOptions.outputFiles,
                classpathChanges = incrementalCompilationOptions.classpathChanges,
                kotlinSourceFilesExtensions = allKotlinJvmExtensions,
                icFeatures = incrementalCompilationOptions.icFeatures.copy(
                    usePreciseJavaTracking = verifiedPreciseJavaTracking
                ),
                compilationCanceledStatus = compilationCanceledStatus,
                compilerRefIndexDirectory = incrementalCompilationOptions.compilerRefIndexDirectory,
                lookupTrackerDelegate = lookupTracker ?: LookupTracker.DO_NOTHING,
            )
        }
        return try {
            compiler.compile(
                allSourceFiles, k2jvmArgs, compilerMessageCollector, incrementalCompilationOptions.sourceChanges.toChangedFiles(),
                fileLocations = if (rootProjectDir != null && buildDir != null) {
                    FileLocations(rootProjectDir, buildDir)
                } else null,
                configurationInputs = configurationInputs,
            )
        } finally {
            reporter.endMeasureGc()
            reporter.flush()
        }
    }

}

private const val REPL_IS_NOT_SUPPORTED = "REPL is not supported by the daemon anymore"

private val internalRng = Random()

private inline fun getValidId(counter: AtomicInteger, check: (Int) -> Boolean): Int {
    // fighting hypothetical integer wrapping
    var newId = counter.incrementAndGet()
    var attemptsLeft = 100
    while (!check(newId)) {
        attemptsLeft -= 1
        if (attemptsLeft <= 0)
            throw IllegalStateException("Invalid state or algorithm error")
        // assuming wrap, jumping to random number to reduce probability of further clashes
        newId = counter.addAndGet(internalRng.nextInt())
    }
    return newId
}

class CompileServiceImpl(
    val registry: Registry,
    val compiler: CompilerSelector,
    compilerId: CompilerId,
    daemonOptions: DaemonOptions,
    val daemonJVMOptions: DaemonJVMOptions,
    javaLanguageVersion: JavaLanguageVersion,
    port: Int,
    timer: Timer,
    onShutdown: () -> Unit,
) : CompileService, CompileServiceImplBase(daemonOptions, compilerId, javaLanguageVersion, port, timer, onShutdown) {

    override val lastUsedSeconds: Long
        get() =
            if (rwlock.isWriteLocked || rwlock.readLockCount - rwlock.readHoldCount > 0) nowSeconds() else _lastUsedSeconds

    private val rwlock = ReentrantReadWriteLock()

    private val kotlinToolchainsHolder = lazy {
        KotlinToolchainsHolder(CompileServiceImpl::class.java.classLoader)
    }

    private val serializerFormat by lazy {
        ServiceLoader.load(SerializationFormat::class.java, CompileServiceImpl::class.java.classLoader).singleOrNull()
            ?: error("The classpath contains zero or more than one implementation of SerializationFormat.")
    }

    // RMI-exposed API

    override fun getDaemonInfo(): CompileService.CallResult<String> = ifAlive(minAliveness = Aliveness.Dying) {
        CompileService.CallResult.Good("Kotlin daemon on port $port")
    }

    override fun getKotlinVersion(): CompileService.CallResult<String> = ifAlive {
        try {
            CompileService.CallResult.Good(KotlinCompilerVersion.VERSION)
        } catch (e: Exception) {
            CompileService.CallResult.Error("Unknown Kotlin version")
        }
    }

    override fun getDaemonOptions(): CompileService.CallResult<DaemonOptions> = ifAlive {
        CompileService.CallResult.Good(daemonOptions)
    }

    override fun getDaemonJVMOptions(): CompileService.CallResult<DaemonJVMOptions> = ifAlive {
        log.info("getDaemonJVMOptions: $daemonJVMOptions")// + daemonJVMOptions.mappers.flatMap { it.toArgs("-") })

        CompileService.CallResult.Good(daemonJVMOptions)
    }

    override fun registerClient(aliveFlagPath: String?): CompileService.CallResult<Nothing> = ifAlive(minAliveness = Aliveness.Alive) {
        state.addClient(aliveFlagPath)
        log.info("Registered a client alive file: $aliveFlagPath")
        CompileService.CallResult.Ok()
    }

    override fun getClients(): CompileService.CallResult<List<String>> = ifAlive {
        CompileService.CallResult.Good(state.getClientsFlagPaths())
    }

    // TODO: consider tying a session to a client and use this info to cleanup
    override fun leaseCompileSession(aliveFlagPath: String?): CompileService.CallResult<Int> = ifAlive(minAliveness = Aliveness.Alive) {
        CompileService.CallResult.Good(
            state.sessions.leaseSession(CompileSessionData(kotlinToolchainsHolder).let { sessionData ->
                ClientOrSessionProxy(aliveFlagPath, sessionData, sessionData.asOneShot())
            }).apply {
                log.info("leased a new session $this, session alive file: $aliveFlagPath")
            })
    }

    override fun isSessionActive(sessionId: Int): CompileService.CallResult<Boolean> = ifAlive(minAliveness = Aliveness.LastSession) {
        CompileService.CallResult.Good(state.sessions[sessionId] != null)
    }

    override fun releaseCompileSession(sessionId: Int) = ifAlive(minAliveness = Aliveness.LastSession) {
        state.sessions.remove(sessionId)
        log.info("cleaning after session $sessionId")
        clearJarCache()
        postReleaseCompileSession()
    }

    override fun checkCompilerId(expectedCompilerId: CompilerId): Boolean =
        (compilerId.compilerVersion.isEmpty() || compilerId.compilerVersion == expectedCompilerId.compilerVersion) &&
                (compilerId.compilerClasspath.all { expectedCompilerId.compilerClasspath.contains(it) }) &&
                !classpathWatcher.isChanged

    override fun getUsedMemory(withGC: Boolean): CompileService.CallResult<Long> =
        ifAlive { CompileService.CallResult.Good(usedMemory(withGC = withGC)) }

    override fun shutdown(): CompileService.CallResult<Nothing> = ifAliveExclusive(minAliveness = Aliveness.LastSession) {
        shutdownWithDelay()
        CompileService.CallResult.Ok()
    }

    override fun scheduleShutdown(graceful: Boolean): CompileService.CallResult<Boolean> = ifAlive(minAliveness = Aliveness.LastSession) {
        val res = when {
            graceful -> gracefulShutdown(true)
            else -> {
                shutdownWithDelay()
                true
            }
        }
        CompileService.CallResult.Good(res)
    }

    override fun classesFqNamesByFiles(
        sessionId: Int, sourceFiles: Set<File>,
    ): CompileService.CallResult<Set<String>> =
        ifAlive {
            withValidClientOrSessionProxy(sessionId) {
                CompileService.CallResult.Good(classesFqNames(sourceFiles))
            }
        }

    override fun compile(
        sessionId: Int,
        compilerArguments: Array<out String>,
        compilationOptions: CompilationOptions,
        servicesFacade: CompilerServicesFacadeBase,
        compilationResults: CompilationResults?,
    ) = compile(sessionId, compilerArguments, compilationOptions, servicesFacade, compilationResults, null)

    override fun compile(
        sessionId: Int,
        compilerArguments: Array<out String>,
        compilationOptions: CompilationOptions,
        servicesFacade: CompilerServicesFacadeBase,
        compilationResults: CompilationResults?,
        compilationId: Int?,
    ) = ifAlive {
        compileImpl(
            sessionId,
            compilerArguments,
            compilationOptions,
            servicesFacade,
            compilationResults,
            hasIncrementalCaches = JpsCompilerServicesFacade::hasIncrementalCaches,
            createMessageCollector = ::CompileServicesFacadeMessageCollector,
            createReporter = ::DaemonMessageReporter,
            createServices = this::createCompileServices,
            getICReporter = { a, b, c -> getBuildReporter(a, b, c) },
            compilationId,
        )
    }

    override fun cancelCompilation(sessionId: Int, compilationId: Int): CompileService.CallResult<Nothing> = ifAlive {
        withValidClientOrSessionProxy(sessionId) { session: ClientOrSessionProxy<Any>? ->
            (session?.data as? CompileSessionData)?.runningCompilations?.cancel(compilationId)
            return CompileService.CallResult.Ok()
        }
    }


    override fun releaseReplSession(sessionId: Int): CompileService.CallResult<Nothing> =
        CompileService.CallResult.Error(REPL_IS_NOT_SUPPORTED)

    private fun createCompileServices(
        @Suppress("DEPRECATION") facade: CompilerCallbackServicesFacade,
        eventManager: EventManager,
        rpcProfiler: Profiler,
    ): Services {
        val builder = Services.Builder()
        if (facade.hasIncrementalCaches()) {
            builder.register(
                IncrementalCompilationComponents::class.java,
                RemoteIncrementalCompilationComponentsClient(facade, rpcProfiler)
            )
        }
        if (facade.hasLookupTracker()) {
            builder.register(LookupTracker::class.java, RemoteLookupTrackerClient(facade, eventManager, rpcProfiler))
        }
        if (facade.hasCompilationCanceledStatus()) {
            builder.register(CompilationCanceledStatus::class.java, RemoteCompilationCanceledStatusClient(facade, rpcProfiler))
        }
        if (facade.hasExpectActualTracker()) {
            builder.register(ExpectActualTracker::class.java, RemoteExpectActualTracker(facade, rpcProfiler))
        }
        if (facade.hasInlineConstTracker()) {
            builder.register(InlineConstTracker::class.java, RemoteInlineConstTracker(facade, rpcProfiler))
        }
        if (facade.hasEnumWhenTracker()) {
            builder.register(EnumWhenTracker::class.java, RemoteEnumWhenTracker(facade, rpcProfiler))
        }
        if (facade.hasImportTracker()) {
            builder.register(ImportTracker::class.java, RemoteImportTracker(facade, rpcProfiler))
        }
        if (facade.hasICFileMappingTracker()) {
            builder.register(ICFileMappingTracker::class.java, RemoteICFileMappingTracker(facade, rpcProfiler))
        }

        return builder.build()
    }

    override fun leaseReplSession(
        aliveFlagPath: String?,
        compilerArguments: Array<out String>,
        compilationOptions: CompilationOptions,
        servicesFacade: CompilerServicesFacadeBase,
        templateClasspath: List<File>,
        templateClassName: String,
    ): CompileService.CallResult<Int> = CompileService.CallResult.Error(REPL_IS_NOT_SUPPORTED)

    override fun replCreateState(sessionId: Int): CompileService.CallResult<ReplStateFacade> =
        CompileService.CallResult.Error(REPL_IS_NOT_SUPPORTED)

    override fun replCheck(sessionId: Int, replStateId: Int, codeLine: ReplCodeLine): CompileService.CallResult<ReplCheckResult> =
        CompileService.CallResult.Error(REPL_IS_NOT_SUPPORTED)

    override fun replCompile(sessionId: Int, replStateId: Int, codeLine: ReplCodeLine): CompileService.CallResult<ReplCompileResult> =
        CompileService.CallResult.Error(REPL_IS_NOT_SUPPORTED)

    override fun execute(
        sessionId: Int,
        compilationId: Int,
        operation: SerializedDataContainer,
        callbackChannel: DaemonCallbackChannel,
        servicesFacade: CompilerServicesFacadeBase?,
        loggerDebugEnabled: Boolean,
    ): CompileService.CallResult<SerializedDataContainer> = ifAlive {
        maybeWaitForTestStart()
        withValidClientOrSessionProxy(sessionId) { session: ClientOrSessionProxy<Any>? ->
            val buildOperation = serializerFormat.deserialize<HasSerializationHooks>(operation) as BuildOperation<*>
            require(buildOperation is SupportsNewDaemonMode<*>)

            @Suppress("ObjectLiteralToLambda")
            val disposable = if (buildOperation is CancellableBuildOperation<*>) {
                object : Disposable {
                    override fun dispose() {
                        buildOperation.cancel()
                    }
                }
            } else null
            val sessionData = session?.data as? CompileSessionData
            sessionData?.runningCompilations?.add(compilationId, disposable)
            try {
                val rpcProfiler = if (daemonOptions.reportPerf) WallAndThreadTotalProfiler() else DummyProfiler()
                BufferingMessageReporter(
                    callbackChannel,
                    serializerFormat,
                    rpcProfiler,
                    kotlinToolchainsHolder.value.executor
                ).use { bufferingMessageReporter ->
                    EventManagerImpl().use { eventManager ->
                        val messageSender = { message: Message ->
                            bufferingMessageReporter.report(message)
                        }
                        val logger = MessageReportingLogger(loggerDebugEnabled, messageSender)
                        checkedCompile(object : DaemonMessageReporter {
                            override fun report(severity: ReportSeverity, message: String) {
                                when (severity) {
                                    ReportSeverity.INFO -> logger.info(message)
                                    ReportSeverity.WARNING -> logger.warn(message)
                                    ReportSeverity.ERROR -> logger.error(message)
                                    ReportSeverity.DEBUG -> logger.debug(message)
                                }
                            }
                        }, rpcProfiler) {
                            buildOperation.afterDeserialization(
                                messageSender,
                                servicesFacade
                            ) { onCompilationFinishedAction -> eventManager.onCompilationFinished(onCompilationFinishedAction) }

                            val result = if (sessionData != null) {
                                buildOperation.executeAndSerializeResult(sessionData.buildSessionHolder.buildSession, logger)
                            } else {
                                kotlinToolchainsHolder.value.kotlinToolchains.createBuildSession().use { buildSession ->
                                    buildOperation.executeAndSerializeResult(buildSession, logger)
                                }
                            }
                            CompileService.CallResult.Good(result)
                        }
                    }
                }
            } finally {
                sessionData?.runningCompilations?.remove(compilationId)
            }
        }
    }

    private fun <B, T> B.executeAndSerializeResult(
        session: KotlinToolchains.BuildSession,
        logger: KotlinLogger
    ): SerializedDataContainer where B : BuildOperation<T>, B : SupportsNewDaemonMode<T> {
        return serializeResult(session.executeOperation(this, logger = logger))
    }

    override fun periodicAndAfterSessionCheck() {

        if (state.delayedShutdownQueued.get()) return

        val anyDead = state.sessions.cleanDead() || state.cleanDeadClients()

        ifAliveUnit(minAliveness = Aliveness.LastSession) {
            when {
                // check if in graceful shutdown state and all sessions are closed
                state.alive.get() == Aliveness.LastSession.ordinal && state.sessions.isEmpty() -> {
                    log.info("All sessions finished")
                    shutdownWithDelay()
                    return
                }
                state.aliveClientsCount == 0 -> {
                    log.info("No more clients left")
                    shutdownWithDelay()
                    return
                }
                // discovery file removed - shutdown
                !runFile.exists() -> {
                    log.info("Run file removed")
                    shutdownWithDelay()
                    return
                }
            }
        }

        ifAliveUnit(minAliveness = Aliveness.Alive) {
            when {
                daemonOptions.autoshutdownUnusedSeconds != COMPILE_DAEMON_TIMEOUT_INFINITE_S && compilationsCounter.get() == 0 && nowSeconds() - lastUsedSeconds > daemonOptions.autoshutdownUnusedSeconds -> {
                    log.info("Unused timeout exceeded ${daemonOptions.autoshutdownUnusedSeconds}s")
                    gracefulShutdown(false)
                }
                daemonOptions.autoshutdownIdleSeconds != COMPILE_DAEMON_TIMEOUT_INFINITE_S && nowSeconds() - lastUsedSeconds > daemonOptions.autoshutdownIdleSeconds -> {
                    log.info("Idle timeout exceeded ${daemonOptions.autoshutdownIdleSeconds}s")
                    gracefulShutdown(false)
                }
                anyDead -> {
                    clearJarCache()
                }
            }
        }
    }

    override fun periodicSeldomCheck() {
        ifAliveUnit(minAliveness = Aliveness.Alive) {

            // compiler changed (seldom check) - shutdown
            if (classpathWatcher.isChanged) {
                log.info("Compiler changed.")
                gracefulShutdown(false)
            }
        }
    }


    // TODO: handover should include mechanism for client to switch to a new daemon then previous "handed over responsibilities" and shot down
    override fun initiateElections() {
        ifAliveUnit {
            log.info("initiate elections")

            val comparator =
                compareByDescending<DaemonWithMetadata, DaemonJVMOptions>(DaemonJVMOptionsMemoryComparator(), { it.jvmOptions })
                    .thenBy(FileAgeComparator()) { it.runFile }
            val aliveWithOpts = walkDaemons(
                File(daemonOptions.runFilesPathOrDefault),
                compilerId,
                javaLanguageVersion,
                runFile,
                filter = { _, p -> p != port },
                report = { _, msg -> log.info(msg) }
            ).toList()
                .sortedWith(comparator)

            fun hasHigherPriorityThan(other: DaemonWithMetadata): Boolean =
                other.jvmOptions memorywiseFitsInto daemonJVMOptions && FileAgeComparator().compare(
                    other.runFile,
                    runFile
                ) < 0

            fun hasLowerPriorityThan(other: DaemonWithMetadata): Boolean =
                daemonJVMOptions memorywiseFitsInto other.jvmOptions && FileAgeComparator().compare(other.runFile, runFile) > 0

            var bestDaemonWithMetadata = aliveWithOpts.firstOrNull() ?: return@ifAliveUnit

            if (hasHigherPriorityThan(bestDaemonWithMetadata)) {
                // all others are smaller that me, take overs' clients and shut them down
                log.info("$LOG_PREFIX_ASSUMING_OTHER_DAEMONS_HAVE lower prio, taking clients from them and schedule them to shutdown: my runfile: ${runFile.name} (${runFile.lastModified()}) vs best other runfile: ${aliveWithOpts.first().runFile.name} (${aliveWithOpts.first().runFile.lastModified()})")

                aliveWithOpts.forEach { (val daemon, val runFile) ->
                    try {
                        daemon.getClients().takeIf { it.isGood }?.let {
                            it.get().forEach { clientAliveFile -> registerClient(clientAliveFile) }
                        }
                        daemon.scheduleShutdown(true)
                    } catch (e: Throwable) {
                        log.info("Cannot connect to a daemon, assuming dying ('${runFile.normalize().absolutePath}'): ${e.message}")
                    }
                }

                return@ifAliveUnit
            }

            // TODO: seems that the second part of condition is incorrect, reconsider:
            // the comment by @tsvtkv from review:
            //    Algorithm in plain english:
            //    (1) If the best daemon fits into me and the best daemon is younger than me, then I take over all other daemons clients.
            //    (2) If I fit into the best daemon and the best daemon is older than me, then I give my clients to that daemon.
            //
            //    For example:
            //
            //    daemon A starts with params: maxMem=100, codeCache=50
            //    daemon B starts with params: maxMem=200, codeCache=50
            //    daemon C starts with params: maxMem=150, codeCache=100
            //    A performs election: (1) is false because neither B nor C does not fit into A, (2) is false because both B and C are younger than A.
            //    B performs election: (1) is false because neither A nor C does not fit into B, (2) is false because B does not fit into neither A nor C.
            //    C performs election: (1) is false because B is better than A and B does not fit into C, (2) is false C does not fit into neither A nor B.
            //    Result: all daemons are alive and well.
            for (i in 0 until aliveWithOpts.size) {
                bestDaemonWithMetadata = aliveWithOpts[i]
                if (hasLowerPriorityThan(bestDaemonWithMetadata)) {
                    // there is at least one bigger, try to handover my clients to it and shutdown
                    log.info("$LOG_PREFIX_ASSUMING_OTHER_DAEMONS_HAVE higher prio, try to handover clients to it and schedule shutdown: my runfile: ${runFile.name} (${runFile.lastModified()}) vs best other runfile: ${bestDaemonWithMetadata.runFile.name} (${bestDaemonWithMetadata.runFile.lastModified()})")
                    val clients = getClients().takeIf { it.isGood }?.get() ?: emptyList()
                    val handoverSuccessful = clients
                        .map { client -> bestDaemonWithMetadata.daemon.registerClient(client) }
                        .all { it.isOk }

                    if (handoverSuccessful) {
                        scheduleShutdown(true)
                        return@ifAliveUnit
                    } else {
                        log.info("Failed to handover clients to daemon, assuming dying ${bestDaemonWithMetadata.runFile.normalize().absolutePath}")
                    }
                }
            }

            // undecided, do nothing
            log.info("$LOG_PREFIX_ASSUMING_OTHER_DAEMONS_HAVE equal prio, continue: ${runFile.name} (${runFile.lastModified()}) vs best other runfile: ${bestDaemonWithMetadata.runFile.name} (${bestDaemonWithMetadata.runFile.lastModified()})")
            // TODO: implement some behaviour here, e.g.:
            //   - shutdown/takeover smaller daemon
            //   - run (or better persuade client to run) a bigger daemon (in fact may be even simple shutdown will do, because of client's daemon choosing logic)
        }
    }

    private fun shutdownNow() {
        log.info("Shutdown started")
        fun Long.mb() = this / (1024 * 1024)
        with(Runtime.getRuntime()) {
            log.info("Memory stats: total: ${totalMemory().mb()}mb, free: ${freeMemory().mb()}mb, max: ${maxMemory().mb()}mb")
        }
        state.alive.set(Aliveness.Dying.ordinal)

        UnicastRemoteObject.unexportObject(this, true)
        if (kotlinToolchainsHolder.isInitialized()) {
            kotlinToolchainsHolder.value.executor.shutdownNow()
        }
        log.info("Shutdown complete")
        onShutdown()
        log.handlers.forEach { it.flush() }
    }

    private fun shutdownWithDelay() {
        state.delayedShutdownQueued.set(true)
        val currentClientsCount = state.clientsCounter
        val currentSessionId = state.sessions.lastSessionId
        val currentCompilationsCount = compilationsCounter.get()
        log.info("Delayed shutdown in ${daemonOptions.shutdownDelayMilliseconds}ms")
        val _ = timer.schedule(daemonOptions.shutdownDelayMilliseconds) {
            state.delayedShutdownQueued.set(false)
            if (currentClientsCount == state.clientsCounter &&
                currentCompilationsCount == compilationsCounter.get() &&
                currentSessionId == state.sessions.lastSessionId
            ) {
                ifAliveExclusiveUnit(minAliveness = Aliveness.LastSession) {
                    log.fine("Execute delayed shutdown")
                    shutdownNow()
                }
            } else {
                log.info("Cancel delayed shutdown due to a new activity")
            }
        }
    }

    private fun gracefulShutdown(onAnotherThread: Boolean): Boolean {

        fun shutdownIfIdle() = ifAliveExclusiveUnit(minAliveness = Aliveness.LastSession) {
            when {
                state.sessions.isEmpty() -> shutdownWithDelay()
                else -> {
                    daemonOptions.autoshutdownIdleSeconds =
                        TimeUnit.MILLISECONDS.toSeconds(daemonOptions.forceShutdownTimeoutMilliseconds).toInt()
                    daemonOptions.autoshutdownUnusedSeconds = daemonOptions.autoshutdownIdleSeconds
                    log.info("Some sessions are active, waiting for them to finish")
                    log.info("Unused/idle timeouts are set to ${daemonOptions.autoshutdownUnusedSeconds}/${daemonOptions.autoshutdownIdleSeconds}s")
                }
            }
        }

        if (!state.alive.compareAndSet(Aliveness.Alive.ordinal, Aliveness.LastSession.ordinal)) {
            log.info("Invalid state for graceful shutdown: ${state.alive.get().toAlivenessName()}")
            return false
        }
        log.info("Graceful shutdown signalled")

        if (!onAnotherThread) {
            shutdownIfIdle()
        } else {
            val _ = timer.schedule(1) {
                shutdownIfIdle()
            }
        }
        return true
    }

    init {
        // assuming logicaly synchronized
        try {
            // cleanup for the case of incorrect restart and many other situations
            UnicastRemoteObject.unexportObject(this, false)
        } catch (e: NoSuchObjectException) {
            // ignoring if object already exported
        }

        val stub = UnicastRemoteObject.exportObject(
            this,
            port,
            LoopbackNetworkInterface.clientLoopbackSocketFactory,
            LoopbackNetworkInterface.serverLoopbackSocketFactory
        ) as CompileService
        registry.rebind(COMPILER_SERVICE_RMI_NAME, stub)
    }

    override fun clearJarCache() {
        ZipHandler.clearFileAccessorCache()
        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreApplicationEnvironment.instance?.apply {
            (jarFileSystem as? CoreJarFileSystem)?.clearHandlersCache()
            (jrtFileSystem as? CoreJrtFileSystem)?.clearRoots()
            idleCleanup()
        }
    }

    private inline fun <R> ifAlive(
        minAliveness: Aliveness = Aliveness.LastSession,
        body: () -> CompileService.CallResult<R>,
    ): CompileService.CallResult<R> = rwlock.read {
        ifAliveChecksImpl(minAliveness, body)
    }

    private inline fun ifAliveUnit(minAliveness: Aliveness = Aliveness.LastSession, body: () -> Unit): Unit = rwlock.read {
        ifAliveChecksImpl(minAliveness) {
            body()
            CompileService.CallResult.Ok()
        }
    }

    private inline fun <R> ifAliveExclusive(
        minAliveness: Aliveness = Aliveness.LastSession,
        body: () -> CompileService.CallResult<R>,
    ): CompileService.CallResult<R> = rwlock.write {
        ifAliveChecksImpl(minAliveness, body)
    }

    private inline fun ifAliveExclusiveUnit(minAliveness: Aliveness = Aliveness.LastSession, body: () -> Unit): Unit = rwlock.write {
        ifAliveChecksImpl(minAliveness) {
            body()
            CompileService.CallResult.Ok()
        }
    }
}

private class MessageReportingLogger(override val isDebugEnabled: Boolean, private val messageReporter: (Message) -> Unit) : KotlinLogger {

    private fun reportMessage(level: Message.Logger.LogLine.LogLevel, message: String, throwable: Throwable? = null) {
        val throwableBytes = throwable?.let { throwable ->
            try {
                throwable.toByteArray()
            } catch (_: IOException) {
                RuntimeException("Failed to serialize throwable with the following information:\n${throwable.stackTraceToString()}").toByteArray()
            }
        }
        messageReporter(Message.Logger.LogLine(level, message, throwableBytes))
    }

    private fun Throwable.toByteArray(): ByteArray = ByteArrayOutputStream().use { bos ->
        ObjectOutputStream(bos).use { oos ->
            oos.writeObject(this)
        }
        bos
    }.toByteArray()

    override fun error(msg: String, throwable: Throwable?) {
        reportMessage(ERROR, msg, throwable)
    }

    override fun warn(msg: String, throwable: Throwable?) {
        reportMessage(WARN, msg, throwable)
    }

    override fun info(msg: String) {
        reportMessage(INFO, msg)
    }

    override fun debug(msg: String) {
        reportMessage(DEBUG, msg)
    }

    override fun lifecycle(msg: String) {
        reportMessage(LIFECYCLE, msg)
    }
}

@PublishedApi
internal class CompileSessionData(private val kotlinToolchainsHolder: Lazy<KotlinToolchainsHolder>) : Disposable {
    val runningCompilations = RunningCompilations()

    private val buildSessionLazy: Lazy<KotlinToolchainsHolder.BuildSessionHolder> = lazy {
        kotlinToolchainsHolder.value.obtainBuildSessionHolder()
    }
    val buildSessionHolder by buildSessionLazy

    override fun dispose() {
        try {
            runningCompilations.cancelAll()
        } finally {
            buildSessionLazy.getValueOrNull()?.buildSession?.close()
        }
    }
}

@PublishedApi
internal class RunningCompilations {
    private val compilations = ConcurrentSkipListMap<Int, Disposable>()
    private val cancelledCompilations = ConcurrentSkipListSet<Int>()

    fun remove(compilationId: Int) {
        compilations.remove(compilationId)
    }

    @Synchronized
    fun cancel(compilationId: Int) {
        return compilations.remove(compilationId).let { disposable: Disposable? ->
            if (disposable != null) {
                Disposer.dispose(disposable)
            } else {
                cancelledCompilations.add(compilationId)
            }
        }
    }

    @Synchronized
    fun add(compilationId: Int, disposable: Disposable? = null) {
        if (cancelledCompilations.remove(compilationId)) {
            // operation was cancelled before it even started
            try {
                disposable?.let { Disposer.dispose(it) }
            } catch (_: Throwable) {
            }
        } else {
            compilations[compilationId] = disposable ?: Disposer.newDisposable("Empty disposable for running compilation")
        }
    }

    fun getCompilationCanceledStatus(compilationId: Int) = object : CompilationCanceledStatus {
        override fun checkCanceled() {
            if (!compilations.contains(compilationId)) {
                throw CompilationCanceledException()
            }
        }
    }

    @Synchronized
    fun cancelAll() {
        val iter = compilations.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            try {
                Disposer.dispose(item.value)
            } catch (_: Throwable) {
                // to not fail the whole loop
            }
            iter.remove()
        }
    }
}


@PublishedApi
internal class RemoteLookupTracker(private val servicesFacade: CompilerServicesFacadeBase) : LookupTracker {
    override val requiresPosition: Boolean
        get() = false

    override fun record(
        filePath: String,
        position: Position,
        scopeFqName: String,
        scopeKind: ScopeKind,
        name: String,
    ) {
        servicesFacade.report(
            category = ReportCategory.COMPILER_LOOKUP,
            severity = ReportSeverity.INFO,
            message = null,
            attachment = LookupInfo(filePath, position, scopeFqName, scopeKind, name)
        )
    }

    override fun clear() {
        servicesFacade.report(
            category = ReportCategory.COMPILER_LOOKUP,
            severity = ReportSeverity.INFO,
            message = null,
            attachment = null
        )
    }
}

/**
 * Adds a level of indirection to any Build Tools API access, so that daemon doesn't fail on
 * initialization of the CompilerServiceImpl class when Build Tools API is not available on the classpath.
 *
 * That way, BTA can remain optional and is only required when using the CompileService.execute method.
 */
internal class KotlinToolchainsHolder(classloader: ClassLoader) {
    val executor: ExecutorService = Executors.newCachedThreadPool()
    val kotlinToolchains: KotlinToolchains = KotlinToolchains.loadImplementation(classloader).apply {
        setExecutorService(executor)
    }

    fun obtainBuildSessionHolder(): BuildSessionHolder {
        return BuildSessionHolder(kotlinToolchains.createBuildSession())
    }

    class BuildSessionHolder(val buildSession: KotlinToolchains.BuildSession)
}

internal const val CALLBACK_BUFFER_SIZE = 128

internal class BufferingMessageReporter(
    val callbackChannel: DaemonCallbackChannel,
    val serializationFormat: SerializationFormat,
    val rpcProfiler: Profiler,
    executor: ExecutorService,
) : AutoCloseable {
    private val messageQueue = ArrayBlockingQueue<Message>(CALLBACK_BUFFER_SIZE)

    @Volatile
    private var isActive = true

    private val future = executor.submit {
        try {
            val buffer = ArrayList<Message>(CALLBACK_BUFFER_SIZE)
            while (!executor.isShutdown) {
                val item: Message = messageQueue.take()
                buffer.add(item)
                if (item != Message.EndOfMessagesSentinel) {
                    messageQueue.poll(50, TimeUnit.MILLISECONDS)
                        ?.let { buffer.add(it) } // increase the likelihood of batching messages by waiting for some ms
                    messageQueue.drainTo(buffer)
                }
                val [endOfMessagesFound, remainingMessages] = buffer.indexOf(Message.EndOfMessagesSentinel).let {
                    if (it >= 0) {
                        true to buffer.subList(0, it)
                    } else {
                        false to buffer
                    }
                }
                if (remainingMessages.isNotEmpty()) {
                    rpcProfiler.withMeasure(this) {
                        callbackChannel.reportBatch(serializationFormat.serialize<List<Message>>(remainingMessages))
                    }
                }
                buffer.clear()
                if (endOfMessagesFound) {
                    break
                }
            }
        } finally {
            isActive = false
            messageQueue.clear()
        }
    }

    fun report(message: Message) {
        while (isActive) {
            if (messageQueue.offer(message, 5, TimeUnit.SECONDS)) {
                break
            }
        }
        if (!isActive) {
            future.get() // rethrows the exception if any to end the compilation early
        }
    }

    override fun close() {
        if (isActive) {
            isActive = false
            while (!future.isDone) {
                if (messageQueue.offer(Message.EndOfMessagesSentinel, 5, TimeUnit.SECONDS)) {
                    break
                }
            }
        }
        future.get() // rethrows the exception if any
    }
}
