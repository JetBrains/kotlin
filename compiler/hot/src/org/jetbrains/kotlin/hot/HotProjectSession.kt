/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.hasFatalError
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.cli.common.arguments.reportCliArgumentFatalDiagnostics
import org.jetbrains.kotlin.cli.common.messages.GroupingMessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
import org.jetbrains.kotlin.cli.common.messages.PrintingMessageCollector
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.pipeline.ArgumentsPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmConfigurationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.config.moduleName
import java.io.File
import java.security.MessageDigest

/**
 * The multi-unit hot compiler session: the resident state and the orchestration of one
 * project — N compilation units, one shared project environment, one library pool.
 *
 * Waves. All recompilation happens in *waves*: a set of dirty units (from source
 * watching or the control RPC) expands to their transitive dependents — but a dependent
 * is only recompiled when an upstream unit it depends on actually produced a new
 * output (output fingerprint comparison), so a body edit in a leaf unit does not
 * cascade through the units above it, while an ABI edit does. Units compile in
 * topological order (dependencies first), which is also the order green KIR artifacts
 * are pushed to the running application in — the VM loads modules the same way.
 *
 * Resident state per unit ([HotUnitSession]); shared across units: the project
 * environment and the [HotLibraryPool] ("libraries live in memory, parsed once").
 * Wave-level bookkeeping (per-unit last results) serves the status document.
 */
class HotProjectSession(
    /** The (topologically ordered) descriptor the daemon was started with. */
    @Volatile var descriptor: HotProjectDescriptor,
    val workRoot: File,
    private val rootDisposable: Disposable,
) {
    /** The daemon-wide project environment; its classpath is the union of all units'. */
    internal val projectEnvironment: VfsBasedProjectEnvironment

    internal val pool: HotLibraryPool

    /** All units in topological order — dependencies first, dependents last. */
    @Volatile
    internal var units: LinkedHashMap<String, HotUnitSession> = LinkedHashMap()

    /** Libraries unloaded through the control RPC; excluded from every library tier. */
    private val unloadedLibraries = HashSet<String>()

    /** Paths already indexed in the project environment. */
    private val envIndexedPaths = HashSet<String>()

    /** The push target shared by all units; retargetable through the control API. */
    val pushTarget = HotPushTarget(null)

    /**
     * Fingerprint of the KIR artifact last pushed per unit — unchanged artifacts skip
     * the push. Per RECEIVER: [resetPushedArtifacts] clears it when the push target
     * changes, because a new application process starts from the KIR files on disk
     * and has not seen anything the daemon pushed to the previous receiver.
     */
    private val pushedArtifactHashes = HashMap<String, String>()

    /** Called on target change: the new URL is a fresh receiver that has seen no pushes. */
    fun resetPushedArtifacts() {
        pushedArtifactHashes.clear()
    }

    /** Last transaction outcome per unit, for the status document. */
    private val unitStates = LinkedHashMap<String, UnitState>()

    var waveGeneration: Int = 0
        private set

    private var lastWaveMs: Long = 0

    private class UnitState(
        val name: String,
        @Volatile var result: HotResult?,
        @Volatile var push: PushOutcome?,
        @Volatile var skipped: Boolean,
    )

    init {
        // The work root is derived state: every daemon instance compiles everything from
        // scratch in its cold wave, and a stale root (with generation directories left by
        // an older, differently-numbered session) would only confuse the units. Start clean.
        workRoot.listFiles()?.forEach { it.deleteRecursively() }

        val unionArguments = unionArguments(descriptor)
        val unionConfiguration = configurationFor(unionArguments, Disposer.newDisposable("hot-union-configuration"))
        projectEnvironment = JvmFrontendPipelinePhase.createProjectEnvironment(unionConfiguration, rootDisposable)
        envIndexedPaths += unionArguments.classpathOrEmpty()
        pool = HotLibraryPool(projectEnvironment)

        for (unitDescriptor in descriptor.units) {
            units[unitDescriptor.name] = buildUnit(unitDescriptor)
        }
        for (unit in units.values) {
            unitStates[unit.descriptor.name] = UnitState(unit.descriptor.name, null, null, skipped = false)
        }
        rewireUnits()
        validateWatchRoots()
        descriptor.libraries.forEach { path ->
            if (!File(path).isFile) {
                System.err.println("[hot] WARNING: library not found: $path")
            }
        }
    }

    // ---------------------------------------------------- Waves ----------------------------------------------------

    /**
     * Runs one compilation wave.
     *
     * @param dirty unit names whose sources changed (or that a caller wants recompiled)
     * @param force recompile every unit regardless of dirtiness
     * @return the aggregate wave result document
     */
    fun compileWave(dirty: Set<String> = emptySet(), force: Boolean = false): String {
        val start = System.nanoTime()
        waveGeneration++
        val waveNumber = waveGeneration
        val currentUnits = units
        val wall = StringBuilder()
        val recompiledGreen = HashSet<String>()

        for (unit in currentUnits.values) {
            val name = unit.descriptor.name
            val upstreamChanged = unit.upstream.any { upstreamUnit ->
                upstreamUnit.descriptor.name in recompiledGreen &&
                        upstreamUnit.outputFingerprint() != unit.committedUpstreamFingerprint(upstreamUnit.descriptor.name)
            }
            if (!force && name !in dirty && !upstreamChanged) {
                unitStates[name]?.skipped = true
                continue
            }
            unitStates[name]?.skipped = false
            val result = unit.compileOnce()
            unitStates[name]?.result = result
            if (result.isGreen) {
                recompiledGreen.add(name)
                unitStates[name]?.push = pushIfChanged(unit, result)
            }
            if (wall.isNotEmpty()) wall.append(", ")
            wall.append(name).append(' ').append(result.state.name).append(" in ").append(result.durationMs).append(" ms")
            log(result, name)
        }

        lastWaveMs = (System.nanoTime() - start) / 1_000_000
        System.err.println("[hot] wave #$waveNumber: $wall — total $lastWaveMs ms")
        return statusJson()
    }

    /** Recompiles the units whose sources are under [dirtyRoots]; returns the wave document. */
    /** Fails the startup when two units watch the same sources (ambiguous change attribution). */
    private fun validateWatchRoots() {
        for (unit in units.values) {
            for (root in unit.watchRoots) {
                val owners = owningUnits(root)
                require(owners.size == 1 && owners.single() == unit.descriptor.name) {
                    "Source root '${root.absolutePath}' of unit '${unit.descriptor.name}' is also watched by: " +
                            (owners - unit.descriptor.name).joinToString()
                }
            }
        }
    }

    private fun log(result: HotResult, name: String) {
        val push = unitStates[name]?.push
        System.err.println(
            "[hot] $name #${result.generation} ${result.state.name} in ${result.durationMs} ms" +
                    (result.artifact?.let { ", artifact ${it.path}" } ?: "") +
                    (if (result.errors > 0) ", ${result.errors} error(s)" else "") +
                    (push?.let { ", pushed in ${it.pushMs} ms" } ?: ""),
        )
    }

    /**
     * Pushes the unit's green KIR artifact to the running KoDeR application when it
     * differs from the last pushed artifact (a recompile that produced a byte-identical
     * artifact — e.g. a whitespace-only edit — costs the VM nothing).
     */
    private fun pushIfChanged(unit: HotUnitSession, result: HotResult): PushOutcome? {
        val artifact = result.artifact ?: return null
        val url = pushTarget.url ?: return null
        val hash = sha256(artifact)
        if (pushedArtifactHashes[unit.descriptor.name] == hash) return null
        val bridge = KoderBridge(url)
        val startedAt = System.currentTimeMillis()
        var outcome = bridge.push(artifact)
        var attempts = 0
        while (!outcome.ok && attempts < 3) {
            Thread.sleep(500)
            attempts++
            outcome = bridge.push(artifact)
        }
        if (!outcome.ok) return outcome
        pushedArtifactHashes[unit.descriptor.name] = hash
        return PushOutcome(
            ok = true,
            pushMs = System.currentTimeMillis() - startedAt,
            reloadMs = outcome.reloadMs,
            functionsSwapped = outcome.functionsSwapped,
            classesReshaped = outcome.classesReshaped,
            instancesMigrated = outcome.instancesMigrated,
        )
    }

    // ---------------------------------------------------- Status ----------------------------------------------------

    /** The daemon status document: aggregate wave state plus per-unit transactions. */
    fun statusJson(): String {
        val currentStates = unitStates
        val anyResult = currentStates.values.any { it.result != null }
        val aggregate = when {
            !anyResult -> HotState.COLD
            currentStates.values.all { it.result?.isGreen == true } -> HotState.GREEN
            else -> HotState.RED
        }
        val totalErrors = currentStates.values.sumOf { it.result?.errors ?: 0 }
        return HotJson.write(
            linkedMapOf(
                "generation" to waveGeneration,
                "state" to aggregate.name,
                "ms" to lastWaveMs,
                "errors" to totalErrors,
                "units" to currentStates.keys.map { name -> unitStateJson(name) },
            ),
        )
    }

    private fun unitStateJson(name: String): Map<String, Any?> {
        val state = unitStates[name]
        val result = state?.result
        val push = state?.push
        val map = LinkedHashMap<String, Any?>()
        map["name"] = name
        map["state"] = result?.state?.name ?: "COLD"
        map["generation"] = result?.generation ?: 0
        map["ms"] = result?.durationMs ?: 0
        map["errors"] = result?.errors ?: 0
        map["skipped"] = state?.skipped ?: false
        map["artifact"] = result?.artifact?.absolutePath
        map["pushed"] = push?.ok == true
        if (push != null && push.ok) {
            map["pushMs"] = push.pushMs
            push.reloadMs?.let { map["reloadMs"] = it }
            push.functionsSwapped?.let { map["swapped"] = it }
            push.classesReshaped?.let { map["reshaped"] = it }
            push.instancesMigrated?.let { map["migrated"] = it }
            push.reloadMs?.let { map["roundTripMs"] = (result?.durationMs ?: 0) + push.pushMs }
        }
        return map
    }

    // ---------------------------------------------------- Control RPC operations ----------------------------------------------------

    /**
     * Writes a source file (whole content, or a unified diff [patch] applied to the
     * current content). Does NOT compile — returns the owning unit's name; the caller
     * runs the wave (so all compiles serialize through the daemon's transaction lock).
     */
    fun submitSource(path: String, content: String?, patch: String?): String {
        val file = File(path)
        val owners = owningUnits(file)
        require(owners.size == 1) {
            if (owners.isEmpty()) {
                "No compilation unit watches '$path' (units watch: ${units.values.flatMap { it.watchRoots }.joinToString()})"
            } else {
                "Path '$path' belongs to more than one unit: ${owners.joinToString()}"
            }
        }
        when {
            content != null -> file.writeText(content)
            patch != null -> file.writeText(HotPatch.apply(file.readText(), patch))
            else -> error("Provide either 'content' (the whole file) or 'patch' (a unified diff)")
        }
        file.parentFile?.mkdirs()
        return owners.single()
    }

    /** Registers a library: indexed in the environment, visible to tiers that reference it. */
    fun loadLibrary(path: String): String {
        val canonical = File(path).absoluteFile.normalize().absolutePath
        require(File(canonical).isFile) { "Library not found: $canonical" }
        unloadedLibraries.remove(canonical)
        if (canonical !in envIndexedPaths) {
            projectEnvironment.updateClasspath(listOf(File(canonical)))
            envIndexedPaths.add(canonical)
        }
        System.err.println("[hot] library loaded: $canonical")
        return HotJson.write(mapOf("ok" to true, "path" to canonical))
    }

    /**
     * Unregisters a library: every library tier containing it is dropped. Does NOT
     * compile — returns the units whose tier changes; the caller runs the wave (they
     * recompile against a tier without the jar, going red if their sources still need it).
     */
    fun unloadLibrary(path: String): Set<String> {
        val canonical = File(path).absoluteFile.normalize().absolutePath
        // The affected set must be computed while the library is still part of tier keys.
        val affected = units.values
            .filter { unit -> unit.currentTierKey().externalPaths.contains(canonical) }
            .mapTo(LinkedHashSet()) { it.descriptor.name }
        unloadedLibraries.add(canonical)
        pool.invalidate { key -> key.externalPaths.contains(canonical) }
        System.err.println("[hot] library unloaded: $canonical (affected units: ${affected.joinToString()})")
        return affected
    }

    /**
     * Replaces (or creates) a unit from a descriptor. Does NOT compile — returns the
     * unit names to recompile; the caller runs the wave.
     */
    fun replaceUnit(name: String, args: List<String>, dependsOn: List<String>): Set<String> {
        val replacement = HotUnitDescriptor(name, args, dependsOn)
        val knownUnits = descriptor.units.associateByTo(LinkedHashMap()) { it.name }
        knownUnits[name] = replacement // creates or replaces
        val newDescriptor = HotProjectDescriptor.finish(descriptor.libraries, knownUnits.values.toList())
        descriptor = newDescriptor

        val replaced = buildUnit(replacement)
        units[name] = replaced
        unitStates.getOrPut(name) { UnitState(name, null, null, skipped = false) }.apply {
            result = null
            push = null
            skipped = false
        }
        pushedArtifactHashes.remove(name)

        reorderUnits(newDescriptor)
        rewireUnits()
        invalidateUpstreamTiers()
        return setOf(name)
    }

    /**
     * Removes a unit. Does NOT compile — returns the units that compiled against it;
     * the caller runs the wave (they recompile without the removed unit's output).
     */
    fun removeUnit(name: String): Set<String> {
        require(name in units) { "No compilation unit named '$name'" }
        val dependents = units.values
            .filter { unit -> name in unit.descriptor.dependsOn }
            .mapTo(LinkedHashSet()) { it.descriptor.name }
        val newDescriptor = HotProjectDescriptor.finish(
            descriptor.libraries,
            descriptor.units.filterNot { it.name == name },
        )
        descriptor = newDescriptor
        units.remove(name)
        unitStates.remove(name)
        pushedArtifactHashes.remove(name)
        reorderUnits(newDescriptor)
        rewireUnits()
        invalidateUpstreamTiers()
        return dependents
    }

    private fun invalidateUpstreamTiers() {
        for (unit in units.values) unit.invalidateUpstreamTier()
    }

    /** Recreates the topologically ordered [units] map from [descriptor]. */
    private fun reorderUnits(descriptor: HotProjectDescriptor) {
        val ordered = LinkedHashMap<String, HotUnitSession>()
        for (unitDescriptor in descriptor.units) {
            units[unitDescriptor.name]?.let { ordered[unitDescriptor.name] = it }
        }
        units = ordered
    }

    private fun rewireUnits() {
        val byName = units
        for (unit in units.values) {
            unit.upstream = unit.descriptor.dependsOn.mapNotNull { byName[it] }
        }
    }

    /** The units whose watch roots contain [path] (a source file or directory). */
    internal fun owningUnits(path: String): List<String> = owningUnits(File(path))

    /** The unit's last transaction result (null before its first compile). */
    internal fun unitResult(name: String): HotResult? = unitStates[name]?.result

    private fun owningUnits(file: File): List<String> {
        val absolute = file.absoluteFile.normalize()
        return units.values.filter { unit ->
            unit.watchRoots.any { root ->
                val rootFile = root.absoluteFile.normalize()
                rootFile == absolute || (rootFile.isDirectory && absolute.startsWith(rootFile))
            }
        }.map { it.descriptor.name }
    }

    // ---------------------------------------------------- Unit construction ----------------------------------------------------

    private fun buildUnit(unitDescriptor: HotUnitDescriptor): HotUnitSession {
        val arguments = K2JVMCompilerArguments()
        parseCommandLineArguments(unitDescriptor.args, arguments)
        if (arguments.diagnostics.hasFatalError) {
            val collector = PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, arguments.verbose)
            collector.reportCliArgumentFatalDiagnostics(arguments.diagnostics)
            error("Bad compiler arguments of unit '${unitDescriptor.name}'")
        }
        val unitDisposable = Disposer.newDisposable("hot-unit-${unitDescriptor.name}")
        Disposer.register(rootDisposable, unitDisposable)
        val configuration = configurationFor(arguments, unitDisposable)
        val sanitize = sanitizeModuleName(unitDescriptor.name)
        val outputHome = File(File(workRoot, sanitize), "out")
        outputHome.mkdirs()
        return HotUnitSession(
            descriptor = unitDescriptor,
            configuration = configuration,
            arguments = arguments,
            rootDisposable = unitDisposable,
            pool = pool,
            projectEnvironment = projectEnvironment,
            expectedArtifact = resolveArtifactFile(arguments, configuration),
            outputHome = outputHome,
            unloadedLibraries = { unloadedLibraries.toSet() },
        )
    }

    private fun configurationFor(
        arguments: K2JVMCompilerArguments,
        disposable: Disposable,
    ): org.jetbrains.kotlin.config.CompilerConfiguration {
        val collector = GroupingMessageCollector(
            PrintingMessageCollector(System.err, MessageRenderer.PLAIN_RELATIVE_PATHS, arguments.verbose),
            arguments.allWarningsAsErrors,
            arguments.reportAllWarnings,
        )
        val artifact = ArgumentsPipelineArtifact(
            arguments,
            Services.EMPTY,
            disposable,
            collector,
            K2JVMCompiler().defaultPerformanceManager.apply { detailedPerf = arguments.detailedPerf },
        )
        val configurationArtifact = JvmConfigurationPipelinePhase.executePhaseIsolatedWithActions(artifact)
            ?: error("Configuration phase failed (unit arguments: ${arguments.freeArgs.joinToString()})")
        val configuration = configurationArtifact.configuration
        registerPluginsFromConfiguration(configuration)
        // Config-phase diagnostics (plugin loading errors included) must reach the daemon
        // log before the first transaction swaps the collector out.
        collector.flush()
        return configuration
    }

    /** The union compiler arguments: every unit's sources, every unit's and the global libraries' classpath. */
    private fun unionArguments(descriptor: HotProjectDescriptor): K2JVMCompilerArguments {
        val parsed = descriptor.units.map { unit ->
            K2JVMCompilerArguments().apply { parseCommandLineArguments(unit.args, this) }
        }
        parsed.forEach { arguments ->
            if (arguments.diagnostics.hasFatalError) {
                error("Bad compiler arguments of a compilation unit")
            }
        }

        val first = parsed.first()
        parsed.drop(1).forEach { other ->
            requireConsistent("language version", first.languageVersion, other.languageVersion)
            requireConsistent("API version", first.apiVersion, other.apiVersion)
            requireConsistent("JVM target", first.jvmTarget, other.jvmTarget)
        }

        val unionPaths = LinkedHashSet<String>()
        unionPaths += descriptor.libraries
        parsed.forEach { arguments -> unionPaths += arguments.classpathOrEmpty() }
        // Unit outputs are deliberately NOT part of the initial environment: every green
        // transaction registers its fresh generation directory as a new classpath root
        // (the REPL's update mechanism), which is the only way the environment sees
        // freshly compiled classes.

        return K2JVMCompilerArguments().apply {
            moduleName = "hot-project-environment"
            freeArgs = parsed.flatMap { it.freeArgs }.distinct()
            classpath = unionPaths.joinToString(File.pathSeparator)
            languageVersion = first.languageVersion
            apiVersion = first.apiVersion
            jvmTarget = first.jvmTarget
            jdkHome = first.jdkHome
        }
    }

    /**
     * Registers the compiler plugins' extensions into [configuration].
     *
     * The configuration phase only collects the plugin registrars into the
     * configuration; the stock CLI invokes them when the project environment is
     * created for it ([KotlinCoreProjectEnvironment] calls
     * `registerExtensionsFromPlugins`). The multi-unit daemon has ONE environment —
     * built from the plugin-less union configuration — and one configuration per
     * unit, so the invocation must happen here, per unit. Without it a unit's
     * IrGenerationExtensions (e.g. the KoDeR KIR dumper) never register and the
     * daemon compiles plugin-less.
     */
    private fun registerPluginsFromConfiguration(configuration: org.jetbrains.kotlin.config.CompilerConfiguration) {
        val extensionStorage = configuration.extensionsStorage ?: return
        for (registrar in configuration.getList(CompilerPluginRegistrar.COMPILER_PLUGIN_REGISTRARS)) {
            with(registrar) { extensionStorage.registerExtensions(configuration) }
        }
    }

    private fun requireConsistent(what: String, expected: String?, actual: String?) {
        require(expected == actual) {
            "All compilation units must share the same $what (got '$expected' and '$actual')"
        }
    }

    private fun K2JVMCompilerArguments.classpathOrEmpty(): List<String> =
        classpath?.split(File.pathSeparatorChar)?.filter { it.isNotBlank() } ?: emptyList()

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
}
