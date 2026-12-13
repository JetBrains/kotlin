/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.allowNoSourceFiles
import org.jetbrains.kotlin.cli.common.allFiles
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.buildResolveAndCheckFir
import org.jetbrains.kotlin.cli.common.collectSources
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.fir.FirDiagnosticsCompilerResultsReporter
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.FrontendFilesForPluginsGenerationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.PerformanceNotifications
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCodegenPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFir2IrPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmLoweringsPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmWriteOutputsPhase
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.moduleName
import org.jetbrains.kotlin.config.outputDirectory
import org.jetbrains.kotlin.diagnostics.Severity
import org.jetbrains.kotlin.diagnostics.impl.DiagnosticsCollectorImpl
import org.jetbrains.kotlin.fir.DependencyListForCliModule
import org.jetbrains.kotlin.fir.pipeline.AllModulesFrontendOutput
import org.jetbrains.kotlin.fir.pipeline.runPlatformCheckers
import org.jetbrains.kotlin.name.Name
import java.io.File

/**
 * One compilation unit of a multi-unit hot project, with its own resident compiler
 * configuration and its own recompile transactions.
 *
 * What is resident per unit (and therefore paid once, not per recompile):
 *  - the compiler configuration produced by the configuration phase (plugins loaded,
 *    options applied),
 *  - the *upstream tier*: a library session over the live output directories of the
 *    units this one depends on, invalidated exactly when those outputs change,
 *  - the last-committed state: the green artifact file and the upstream output
 *    fingerprints the current green state was compiled against.
 *
 * What is shared with other units (through [HotLibraryPool]): the project environment
 * and every *library tier* — external jars are parsed and deserialized once per distinct
 * library set, no matter how many units use them.
 *
 * A transaction is: hot frontend (fresh source session against the resident tiers) →
 * plugins frontend → FIR2IR (a KIR dumper plugin writes its artifact here) → lowerings →
 * codegen → write to a staging directory → atomic swap with the live output on green.
 * The stock `CheckDiagnosticCollector` post-actions abort the chain on errors, so a red
 * transaction writes nothing: the staging directory is discarded and the previous green
 * output (which downstream units compile against) was never touched.
 */
class HotUnitSession(
    val descriptor: HotUnitDescriptor,
    /** The unit's compiler configuration, built once from [descriptor.args]. */
    val configuration: CompilerConfiguration,
    /** The parsed arguments of the unit's compiler invocation. */
    val arguments: K2JVMCompilerArguments,
    private val rootDisposable: Disposable,
    private val pool: HotLibraryPool,
    /** The daemon-wide project environment; per-unit classpath scoping happens per tier. */
    val projectEnvironment: VfsBasedProjectEnvironment,
    private val messageCollectorFactory: () -> MessageCollector = {
        GroupingMessageCollector(
            PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, false),
            false,
            false,
        )
    },
    /** The KIR artifact this unit is expected to produce, if it runs a KIR dumper plugin. */
    val expectedArtifact: File?,
    /** The home of this unit's committed outputs (`<workRoot>/<unit>/out`). */
    private val outputHome: File,
    /** Paths unloaded through the control RPC; they are excluded from the library tier. */
    private val unloadedLibraries: () -> Set<String>,
) {
    /**
     * The directory of the *current* output generation — what dependent units compile
     * against and what [outputFingerprint] summarizes. Each green transaction that
     * actually changes the output publishes a fresh generation directory and registers
     * it in the project environment (a NEW classpath root is the one mechanism the
     * environment has for seeing freshly compiled classes); a byte-identical commit
     * keeps the current generation, so unchanged outputs never move under dependents.
     */
    @Volatile
    var outputDir: File
        internal set
    /** The units this one depends on; wired by [HotProjectSession] after construction. */
    lateinit var upstream: List<HotUnitSession>
        internal set

    var generation: Int = 0
        private set

    /** The upstream output fingerprints the last green transaction compiled against. */
    private var committedUpstreamFingerprints: Map<String, String> = emptyMap()

    private var committedExternalFingerprint: String? = null
    private var lastGreenArtifact: File? = null
    private var upstreamTier: UpstreamTier? = null

    /** Source roots this unit watches (directories and files), like the single-unit daemon. */
    val watchRoots: List<File> get() = configuration.sourceRootFiles()

    init {
        outputDir = File(outputHome, "gen-0")
    }

    internal val rootModuleName: Name
        get() = Name.special("<${configuration.moduleName ?: descriptor.name}>")

    /** The live output fingerprint — what dependents compare against to decide a recompile. */
    fun outputFingerprint(): String = fingerprintDirectory(outputDir)

    /** Upstream output fingerprints as this unit sees them right now. */
    fun upstreamFingerprints(): Map<String, String> =
        upstream.associate { it.descriptor.name to it.outputFingerprint() }

    /** The fingerprint of [upstreamName]'s output as of this unit's last green compile. */
    internal fun committedUpstreamFingerprint(upstreamName: String): String? =
        committedUpstreamFingerprints[upstreamName]

    /** Drops the resident upstream tier; the next transaction rebuilds it. */
    internal fun invalidateUpstreamTier() {
        upstreamTier = null
    }

    /** The tier key right now: classpath minus other units' outputs minus unloaded libraries. */
    internal fun currentTierKey(): LibraryTierKey =
        LibraryTierKey.of(configuration, arguments, outputDirsToExclude(), unloadedLibraries())

    private fun outputDirsToExclude(): List<File> = upstream.map { it.outputDir } + listOf(outputDir)

    /**
     * Runs one recompile transaction of this unit.
     *
     * @return the [HotResult]; green transactions have committed their output and may
     *   have produced the unit's KIR artifact.
     */
    fun compileOnce(): HotResult {
        generation++
        resetCollectors()

        val start = System.nanoTime()
        val tierKey = currentTierKey()

        // A changed external jar invalidates the whole shared tier (rebuilt in-process).
        val externalFingerprint = externalFingerprint(tierKey)
        if (externalFingerprint != committedExternalFingerprint && committedExternalFingerprint != null) {
            log("external library changed — rebuilding the library tier")
            pool.invalidate { it == tierKey }
        }
        val tier = pool.tierFor(tierKey, configuration)

        // A changed upstream output invalidates only this unit's upstream tier.
        val upstreamFingerprints = upstreamFingerprints()
        if (upstreamFingerprints != committedUpstreamFingerprints) {
            upstreamTier = null
        }

        var generationDir: File? = null
        return try {
            val upstream = upstreamTier ?: buildUpstreamTier(tier).also { upstreamTier = it }
            val mergedList = buildMergedList(tier, upstream)

            // A fresh generation directory is both the staging area and (on green) the
            // committed output: a NEW classpath root is how the environment learns about
            // freshly compiled classes, so outputs are never overwritten in place.
            val dir = File(outputHome, "gen-$generation")
            generationDir = dir
            dir.deleteRecursively()
            dir.mkdirs()
            configuration.outputDirectory = dir

            val configurationArtifact = ConfigurationPipelineArtifact(configuration, rootDisposable)
            val frontend = HotUnitFrontendPipelinePhase(this, tier, upstream, mergedList)
                .executePhaseIsolatedWithActions(configurationArtifact)
                ?: return red(start, dir)
            val pluginsFrontend = FrontendFilesForPluginsGenerationPipelinePhase<JvmFrontendPipelineArtifact>()
                .executePhaseIsolatedWithActions(frontend)
                ?: return red(start, dir)
            val fir2Ir = JvmFir2IrPipelinePhase.executePhaseIsolatedWithActions(pluginsFrontend)
                ?: return red(start, dir)
            val lowered = JvmLoweringsPipelinePhase.executePhaseIsolatedWithActions(fir2Ir)
                ?: return red(start, dir)
            val backend = JvmCodegenPipelinePhase.executePhaseIsolatedWithActions(lowered)
                ?: return red(start, dir)
            JvmWriteOutputsPhase.executePhaseIsolatedWithActions(backend) ?: return red(start, dir)

            commitGeneration(dir)
            committedUpstreamFingerprints = upstreamFingerprints
            committedExternalFingerprint = externalFingerprint

            val artifact = expectedArtifact?.takeIf { it.isFile }
            if (artifact != null) lastGreenArtifact = artifact
            HotResult(HotState.GREEN, generation, elapsedMs(start), artifact, errors = 0)
        } catch (t: Throwable) {
            log("transaction $generation failed: $t")
            t.printStackTrace()
            generationDir?.deleteRecursively()
            HotResult(HotState.RED, generation, elapsedMs(start), lastGreenArtifact, errors = 1)
        }
    }

    private fun externalFingerprint(key: LibraryTierKey): String =
        key.externalPaths.joinToString("|") { path ->
            val file = File(path)
            "$path=${if (file.isFile) "${file.length()}-${file.lastModified()}" else "missing"}"
        }

    private fun buildUpstreamTier(tier: LibraryTier): UpstreamTier {
        val upstreamPaths = upstream.mapNotNull { unit -> unit.outputDir.takeIf { it.isDirectory }?.absolutePath }
        val friends = configuration.friendPaths()
        val upstreamFriends = friends.filter { friend -> upstreamPaths.any { friend.startsWith(it) } }
        return buildUpstreamTier(
            descriptor.name,
            upstreamPaths,
            upstreamFriends,
            tier,
            configuration,
            projectEnvironment,
        )
    }

    private fun buildMergedList(tier: LibraryTier, upstream: UpstreamTier): DependencyListForCliModule {
        val friends = configuration.friendPaths()
        val upstreamFriends = friends.filter { friend -> upstream.paths.any { friend.startsWith(it) } }
        val externalFriends = friends - upstreamFriends.toSet()
        return mergedDependencyList(tier, upstream, externalFriends, upstreamFriends)
    }

    /**
     * Publishes a green transaction's [generationDir]. A byte-identical output keeps the
     * current generation (unchanged outputs must not move under dependents or the
     * environment); a changed output is indexed as a fresh classpath root — the same
     * mechanism the REPL uses — so downstream units' rebuilt upstream tiers see the new
     * classes through a freshly built index. Older generations are retained one back
     * (a dependent's still-resident tier may read them) and deleted beyond that.
     */
    private fun commitGeneration(generationDir: File) {
        if (fingerprintDirectory(generationDir) == outputFingerprint()) {
            generationDir.deleteRecursively() // same bytes: keep the current generation
            return
        }
        projectEnvironment.updateClasspath(listOf(generationDir))
        val previousCommitted = outputDir
        outputDir = generationDir
        // Keep the committed generation and the one before it (a dependent's still-resident
        // tier may read the predecessor); delete every other generation directory. The
        // choice is by COMMITTED STATE, not by directory numbers: transaction numbers
        // restart with every daemon, so numbering cannot identify what is live.
        outputHome.listFiles { file -> file.name.startsWith("gen-") }
            .orEmpty()
            .filter { it != outputDir && it != previousCommitted }
            .forEach { it.deleteRecursively() }
    }

    private fun resetCollectors() {
        @OptIn(MessageCollectorAccess::class)
        (configuration.messageCollector as? GroupingMessageCollector)?.flush()
        @OptIn(MessageCollectorAccess::class)
        configuration.messageCollector = messageCollectorFactory()
        configuration.diagnosticsCollector = DiagnosticsCollectorImpl()
    }

    /**
     * A red transaction discards its staging generation directory: an abandoned
     * directory would shift the retention numbering and could later displace the
     * COMMITTED generation of the unit (whose dependents still read it).
     */
    private fun red(start: Long, stagingDir: File?): HotResult {
        stagingDir?.deleteRecursively()
        val collector = configuration.diagnosticsCollector
        FirDiagnosticsCompilerResultsReporter.reportToMessageCollector(collector, configuration)
        @OptIn(MessageCollectorAccess::class)
        (configuration.messageCollector as? GroupingMessageCollector)?.flush()
        val errors = collector.diagnostics.count { it.severity == Severity.ERROR }
        return HotResult(HotState.RED, generation, elapsedMs(start), lastGreenArtifact, errors)
    }

    private fun elapsedMs(start: Long): Long = (System.nanoTime() - start) / 1_000_000

    private fun log(message: String) {
        System.err.println("[hot] ${descriptor.name}: $message")
    }

    companion object {
        /**
         * The fingerprint of a compiled-output directory: sorted `path:size` of every file.
         * Dependents compare this against the fingerprint they were compiled with — an
         * unchanged upstream output lets a dependent skip its recompile entirely.
         */
        fun fingerprintDirectory(dir: File): String {
            if (!dir.isDirectory) return "<missing>"
            val files = ArrayList<String>()
            dir.walkTopDown().filter { it.isFile }.forEach { file ->
                files.add("${file.relativeToOrSelf(dir).invariantSeparatorsPath}:${file.length()}")
            }
            files.sort()
            return files.joinToString("|")
        }
    }
}

/**
 * The resident counterpart of `JvmFrontendPipelinePhase` for one unit: same body and
 * post-actions as the single-unit [HotFrontendPipelinePhase], but the sessions come from
 * the shared library tier and the unit's (resident) upstream tier; only the source
 * session is fresh per transaction.
 */
class HotUnitFrontendPipelinePhase(
    private val unit: HotUnitSession,
    private val tier: LibraryTier,
    private val upstream: UpstreamTier,
    private val mergedList: DependencyListForCliModule,
) : PipelinePhase<ConfigurationPipelineArtifact, JvmFrontendPipelineArtifact>(
    name = "HotUnitFrontendPipelinePhase",
    postActions = setOf(PerformanceNotifications.AnalysisFinished, CheckCompilationErrors.CheckDiagnosticCollector),
) {
    override fun executePhase(input: ConfigurationPipelineArtifact): JvmFrontendPipelineArtifact? {
        val configuration = input.configuration
        val environment = unit.projectEnvironment

        val sources: GroupedKtSources = collectSources(configuration, environment)
        val allSources = sources.allFiles
        if (allSources.isEmpty() && !configuration.allowNoSourceFiles) {
            configuration.report(CliDiagnostics.COMPILER_ARGUMENTS_ERROR, "No source files")
            return null
        }

        val sessionsWithSources = configuration.prepareUnitSessions(
            unit.rootModuleName,
            tier,
            upstream,
            mergedList,
            sources,
        )

        val outputs = sessionsWithSources.map { sessionWithSources ->
            buildResolveAndCheckFir(sessionWithSources.session, sessionWithSources.files, configuration)
        }
        outputs.runPlatformCheckers(configuration.diagnosticsCollector)

        return JvmFrontendPipelineArtifact(
            AllModulesFrontendOutput(outputs),
            configuration,
            environment,
            allSources,
        )
    }
}
