/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.FirSessionProducer
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.SessionConstructionUtils
import org.jetbrains.kotlin.cli.common.SessionWithSources
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.fir.FirDiagnosticsCompilerResultsReporter
import org.jetbrains.kotlin.cli.common.moduleChunk
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.FrontendFilesForPluginsGenerationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFir2IrPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.cli.jvm.compiler.javaInterop
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.VirtualJvmClasspathRoot
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.diagnostics.Severity
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.fir.DependencyListForCliModule
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.session.FirJvmSessionFactory
import org.jetbrains.kotlin.fir.session.FirSessionConfigurator
import org.jetbrains.kotlin.fir.session.KmpModuleKind
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import java.io.File

/**
 * The resident (hot) part of the compiler: everything that is a pure function of the *classpath*
 * and therefore survives recompiles unchanged —
 *
 *  - the project environment: classpath index, java module resolver, virtual file finders,
 *  - the [FirJvmSessionFactory.Context], whose `packagePartProviderForLibraries` and shared java
 *    components are created eagerly,
 *  - the shared-library and library FIR sessions with all their deserialization caches
 *    (stdlib and other jars are never re-read),
 *  - the [DependencyListForCliModule] skeleton the source session attaches to.
 *
 * The state is rebuilt wholesale (in the same process — the JIT stays warm) when the classpath
 * fingerprint changes. It is *read* by every recompile transaction; nothing inside it is mutated
 * by a transaction, which is what makes rollback trivial: a failed transaction is discarded and
 * the previous green state was never touched.
 */
class HotDependencyState(
    val configuration: CompilerConfiguration,
    parentDisposable: Disposable,
) {
    val disposable: Disposable = Disposer.newDisposable("hot-dependency-state").also {
        Disposer.register(parentDisposable, it)
    }

    val projectEnvironment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)

    /**
     * Hot mode never registers incremental compilation components, so the libraries classpath is
     * always the plain project-libraries classpath — exactly what
     * `prepareIncrementalCompilationContextAndLibrariesClasspath` returns in that case.
     */
    val context: FirJvmSessionFactory.Context = FirJvmSessionFactory.Context(
        configuration,
        projectEnvironment,
        JvmClasspath.ProjectLibraries(),
        javaInterop = projectEnvironment.javaInterop(configuration),
    )

    private val moduleName: String = requireNotNull(configuration.moduleName) { "moduleName must be set by the configuration phase" }

    val rootModuleName: Name = Name.special("<$moduleName>")

    val libraryList: DependencyListForCliModule = JvmFrontendPipelinePhase.createLibraryListForJvm(
        moduleName,
        configuration,
        friendPaths = configuration.moduleChunk?.modules?.fold(emptyList()) { paths, m -> paths + m.getFriendPaths() }
            ?: emptyList(),
    )

    var sharedLibrarySession: FirSession? = null
    var librarySession: FirSession? = null

    val frontendPhase: HotFrontendPipelinePhase = HotFrontendPipelinePhase(this)
}

/**
 * [SessionConstructionUtils.prepareSessions] with resident library sessions: the first
 * transaction creates the shared-library and library sessions and caches them in
 * [HotDependencyState]; every later transaction reuses them and only creates a fresh source
 * session (whose components observe the sources and therefore cannot be reused).
 */
internal fun CompilerConfiguration.prepareJvmSessionsCached(
    dependencies: HotDependencyState,
    sources: GroupedKtSources,
): List<SessionWithSources> {
    val extensionRegistrars = getCompilerExtensions(FirExtensionRegistrar)
    val context = dependencies.context

    return SessionConstructionUtils.prepareSessions(
        sources = sources,
        configuration = this,
        rootModuleName = dependencies.rootModuleName,
        targetPlatform = JvmPlatforms.unspecifiedJvmPlatform,
        metadataCompilationMode = false,
        libraryList = dependencies.libraryList,
        extensionRegistrars = extensionRegistrars,
        createSeparateSessionForScripts = true,
        // Single-module JVM only: HMPP modes are not supported by the hot compiler.
        createMetadataSessionFactoryContextForHmppCommonLibrarySession = { shouldNotBeCalled() },
        additionalProvidersForMetadataLibrarySessionsInHmppMode = null,
        createSharedLibrarySession = {
            dependencies.sharedLibrarySession ?: FirJvmSessionFactory.createSharedLibrarySession(
                dependencies.rootModuleName,
                extensionRegistrars,
                languageVersionSettings,
                context,
            ).also { dependencies.sharedLibrarySession = it }
        },
        createLibrarySession = { sharedLibrarySession ->
            if (dependencies.librarySession == null) {
                FirJvmSessionFactory.createLibrarySession(
                    sharedLibrarySession,
                    dependencies.libraryList.moduleDataProvider,
                    extensionRegistrars,
                    languageVersionSettings,
                    context,
                ).also { dependencies.librarySession = it }
            }
        },
        createSourceSession = FirSessionProducer { moduleData, kmpModuleKind, sessionConfigurator ->
            FirJvmSessionFactory.createSourceSession(
                moduleData,
                createIncrementalCompilationSymbolProviders = { null },
                extensionRegistrars,
                this,
                context,
                kmpModuleKind,
                sessionConfigurator,
            )
        },
    )
}

/**
 * One resident compilation session: holds the configuration and the dependency state, and runs
 * recompile transactions on demand. The caller (the daemon in [HotCompilerMain]) decides when a
 * transaction runs; the session guarantees that a failed transaction leaves the previous green
 * state fully intact.
 */
class HotCompilerSession(
    val configuration: CompilerConfiguration,
    private val rootDisposable: Disposable,
    private val expectedArtifact: File?,
    private val messageCollectorFactory: () -> MessageCollector = {
        GroupingMessageCollector(
            PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, false),
            false,
            false,
        )
    },
) {
    private var dependencies: HotDependencyState? = null
    private var classpathFingerprint: Map<String, String>? = null
    private var lastGreenArtifact: File? = null

    var generation: Int = 0
        private set

    /** Source roots (directories and files) the daemon should watch for changes. */
    val watchRoots: List<File> by lazy {
        configuration.getList(CLIConfigurationKeys.CONTENT_ROOTS)
            .filterIsInstance<KotlinSourceRoot>()
            .map { File(it.path) }
    }

    /**
     * Runs one compilation transaction against the resident state.
     *
     * The transaction re-collects sources (fresh contents from disk), builds a fresh source FIR
     * session against the warm library sessions, resolves and checks the whole module, converts
     * to IR (compiler plugins' `IrGenerationExtension`s run there — this is where a KIR dumper
     * writes its artifact) and reports GREEN or RED. Any diagnostics error aborts the chain
     * before FIR2IR (the stock `CheckDiagnosticCollector` post-action), so a RED transaction
     * never produces an artifact and never disturbs the running application.
     */
    fun compileOnce(): HotResult {
        generation++
        // Fresh diagnostics state per transaction: the configuration is resident, but error
        // state must never leak from one compile into the next. Two collectors are involved:
        // the FIR diagnostics collector, and the message collector — whose PrintingMessageCollector
        // delegate latches `hasErrors` forever once an error is printed, and whose grouping
        // buffer is never flushed by anything in daemon mode (the stock pipeline flushes at its
        // very end). Both would make every transaction after the first red one stay red.
        @OptIn(MessageCollectorAccess::class)
        val previousCollector = configuration.messageCollector
        (previousCollector as? GroupingMessageCollector)?.flush()
        @OptIn(MessageCollectorAccess::class)
        configuration.messageCollector = messageCollectorFactory()
        configuration.diagnosticsCollector = DiagnosticsCollectorImpl()

        val start = System.nanoTime()
        val fingerprint = computeClasspathFingerprint()
        if (dependencies != null && fingerprint != classpathFingerprint) {
            log("classpath changed — rebuilding resident dependency state")
            resetDependencies()
        }
        classpathFingerprint = fingerprint
        val deps = dependencies ?: HotDependencyState(configuration, rootDisposable).also { dependencies = it }

        return try {
            val configurationArtifact = ConfigurationPipelineArtifact(configuration, rootDisposable)
            val frontend = deps.frontendPhase.executePhaseIsolatedWithActions(configurationArtifact)
                ?: return red(start)
            val pluginsFrontend = FrontendFilesForPluginsGenerationPipelinePhase<JvmFrontendPipelineArtifact>()
                .executePhaseIsolatedWithActions(frontend)
                ?: return red(start)
            JvmFir2IrPipelinePhase.executePhaseIsolatedWithActions(pluginsFrontend)
                ?: return red(start)

            val artifact = expectedArtifact?.takeIf { it.isFile }
            if (artifact != null) lastGreenArtifact = artifact
            HotResult(HotState.GREEN, generation, elapsedMs(start), artifact, errors = 0)
        } catch (t: Throwable) {
            // A hard machinery failure aborts the transaction; the previous green state stays.
            log("transaction $generation failed: $t")
            t.printStackTrace()
            HotResult(HotState.RED, generation, elapsedMs(start), lastGreenArtifact, errors = 1)
        }
    }

    private fun red(start: Long): HotResult {
        val collector = configuration.diagnosticsCollector
        FirDiagnosticsCompilerResultsReporter.reportToMessageCollector(collector, configuration)
        // The grouping collector buffers; flush prints the errors to stderr and clears the
        // latched state so the next transaction starts clean.
        @OptIn(MessageCollectorAccess::class)
        (configuration.messageCollector as? GroupingMessageCollector)?.flush()
        val errors = collector.diagnostics.count { it.severity == Severity.ERROR }
        return HotResult(HotState.RED, generation, elapsedMs(start), lastGreenArtifact, errors)
    }

    private fun resetDependencies() {
        dependencies?.disposable?.let { runCatching { Disposer.dispose(it) } }
        dependencies = null
    }

    /**
     * Fingerprint of every classpath root in the configuration (path → size+mtime). Dependency
     * changes are detected here: a changed dependency jar triggers a resident-state rebuild and
     * a full recompile, while a broken source state keeps the daemon alive and red until the
     * user fixes it.
     */
    private fun computeClasspathFingerprint(): Map<String, String> =
        configuration.getList(CLIConfigurationKeys.CONTENT_ROOTS)
            .mapNotNull { root ->
                val file = when (root) {
                    is JvmClasspathRoot -> root.file
                    is VirtualJvmClasspathRoot -> File(root.file.path)
                    else -> return@mapNotNull null
                }
                if (!file.isFile) return@mapNotNull null
                file.path to "${file.length()}-${file.lastModified()}"
            }
            .toMap()

    private fun elapsedMs(start: Long): Long = (System.nanoTime() - start) / 1_000_000

    private fun log(message: String) {
        System.err.println("[hot] $message")
    }
}
