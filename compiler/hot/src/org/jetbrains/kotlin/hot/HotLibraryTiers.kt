/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.FirSessionProducer
import org.jetbrains.kotlin.cli.common.GroupedKtSources
import org.jetbrains.kotlin.cli.common.SessionConstructionUtils
import org.jetbrains.kotlin.cli.common.SessionWithSources
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.VirtualJvmClasspathRoot
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.javaInterop
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.jvmTarget
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.fir.DependencyListForCliModule
import org.jetbrains.kotlin.fir.FirBinaryDependenciesModuleData
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.deserialization.ModuleDataProvider
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrar
import org.jetbrains.kotlin.fir.session.FirJvmSessionFactory
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import java.io.File

/**
 * The identity of one shared *library tier*: the set of external binary dependencies a
 * group of compilation units compiles against, together with the compiler options that
 * are baked into library sessions (language settings, compiler plugins).
 *
 * Two units whose keys are equal resolve their libraries through the **same resident
 * [LibraryTier]** — the jars are parsed and their FIR trees are deserialized exactly
 * once for the whole daemon, no matter how many units reference them or how often they
 * recompile. This is the multi-unit realization of "libraries live in memory".
 */
data class LibraryTierKey(
    /** Absolute, sorted classpath entries of the tier (external libraries only). */
    val externalPaths: List<String>,
    val languageVersion: String,
    val apiVersion: String,
    val jvmTarget: String,
    /** `-Xplugin` jars, sorted — they register FIR extensions inside the sessions. */
    val pluginJars: List<String>,
    /** Plugin options, sorted. */
    val pluginOptions: List<String>,
) {
    companion object {
        /**
         * Computes the tier key of one unit: its external classpath (the content roots
         * that are neither another unit's output directory nor an unloaded library) plus
         * the options that shape library sessions.
         */
        fun of(
            configuration: CompilerConfiguration,
            arguments: org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments,
            unitOutputDirs: Collection<File>,
            unloadedLibraries: Set<String>,
        ): LibraryTierKey {
            val outputs = unitOutputDirs.map { it.absolutePath }.toSet()
            val externalPaths = configuration.getList(CLIConfigurationKeys.CONTENT_ROOTS)
                .mapNotNull { root ->
                    when (root) {
                        is JvmClasspathRoot -> root.file.absolutePath
                        is VirtualJvmClasspathRoot -> root.file.toNioPath().toAbsolutePath().normalize().toString()
                        else -> return@mapNotNull null
                    }
                }
                .filter { it !in outputs && it !in unloadedLibraries }
                .distinct()
                .sorted()
            val settings = configuration.languageVersionSettings
            return LibraryTierKey(
                externalPaths = externalPaths,
                languageVersion = settings.languageVersion.versionString,
                apiVersion = settings.apiVersion.versionString,
                jvmTarget = configuration.jvmTarget?.description ?: JvmTarget.DEFAULT.description,
                pluginJars = arguments.pluginClasspaths.distinct().sorted(),
                pluginOptions = arguments.pluginOptions.distinct().sorted(),
            )
        }
    }
}

/** One resident library tier: a parsed, cached set of external libraries, shared by units. */
class LibraryTier(
    val key: LibraryTierKey,
    val context: FirJvmSessionFactory.Context,
    val sharedLibrarySession: FirSession,
    val librarySession: FirSession,
    /** The tier's own dependency list; its regular data is bound to [librarySession]. */
    val dependencyList: DependencyListForCliModule,
) {
    val moduleData: FirBinaryDependenciesModuleData
        get() = dependencyList.regularDependencies.first() as FirBinaryDependenciesModuleData
}

/**
 * One unit's *upstream tier*: the compiled class directories of the units it depends on.
 * Tiny compared to a library tier (they contain only what those units compiled), rebuilt
 * whenever any upstream output changes.
 */
class UpstreamTier(
    val dependencyList: DependencyListForCliModule,
    val session: FirSession,
    /** The live output directories this tier deserializes from. */
    val paths: List<String>,
) {
    val moduleData: FirBinaryDependenciesModuleData
        get() = dependencyList.regularDependencies.first() as FirBinaryDependenciesModuleData
}

/**
 * Cache of resident library tiers keyed by [LibraryTierKey]. Units with the same key
 * share one tier; the tier (and everything deserialized through it) is built once and
 * read by every transaction of every unit in the group. Jar content changes invalidate
 * a tier wholesale (it is rebuilt in-process — the JIT stays warm); RPC library
 * unload/remove invalidates the tiers that contain the removed path.
 */
class HotLibraryPool(
    private val projectEnvironment: VfsBasedProjectEnvironment,
) {
    private val tiers = HashMap<LibraryTierKey, LibraryTier>()

    fun tierFor(key: LibraryTierKey, configuration: CompilerConfiguration): LibraryTier =
        tiers.getOrPut(key) { buildTier(key, configuration) }

    fun invalidate(predicate: (LibraryTierKey) -> Boolean) {
        tiers.keys.filter(predicate).forEach(tiers::remove)
    }

    /** The number of resident tiers (tests assert library sharing across units). */
    internal fun tierCount(): Int = tiers.size

    private fun buildTier(key: LibraryTierKey, configuration: CompilerConfiguration): LibraryTier {
        val context = contextFor(key, configuration)
        val extensionRegistrars = configuration.getCompilerExtensions(FirExtensionRegistrar)
        val settings = configuration.languageVersionSettings

        val sharedLibrarySession = FirJvmSessionFactory.createSharedLibrarySession(
            SHARED_LIBRARY_MODULE_NAME,
            extensionRegistrars,
            settings,
            context,
        )

        val dependencyList = DependencyListForCliModule.build {
            dependencies(createData("<regular dependencies of the hot library tier>"), key.externalPaths)
        }
        val librarySession = FirJvmSessionFactory.createLibrarySession(
            sharedLibrarySession,
            dependencyList.moduleDataProvider,
            extensionRegistrars,
            settings,
            context,
        )
        log("built library tier: ${key.externalPaths.size} root(s), ${key.externalPaths.joinToString { it.substringAfterLast('/') }}")
        return LibraryTier(key, context, sharedLibrarySession, librarySession, dependencyList)
    }

    /**
     * A fresh [FirJvmSessionFactory.Context]. The context classpath is the environment's
     * full root set — the same shape as a stock library session: the java facade must
     * see the JDK (supertype resolution of deserialized classes crosses it), while each
     * tier's *Kotlin* visibility stays narrow through its own module-data-path class
     * finder (see [buildUpstreamTier] and the tier's dependency list).
     */
    private fun contextFor(key: LibraryTierKey, configuration: CompilerConfiguration): FirJvmSessionFactory.Context =
        FirJvmSessionFactory.Context(
            configuration,
            projectEnvironment,
            JvmClasspath.ProjectLibraries(),
            javaInterop = projectEnvironment.javaInterop(configuration),
        )

    private fun log(message: String) {
        System.err.println("[hot] $message")
    }

    companion object {
        private val SHARED_LIBRARY_MODULE_NAME = Name.special("<hot shared libraries>")
    }
}

/**
 * Builds a unit's [UpstreamTier]: a library session over the *live output directories* of
 * the units it depends on, inheriting the symbols of the shared [LibraryTier] (the tier's
 * library session plays the role the shared-library session plays for a single tier).
 *
 * `JvmClassFileBasedSymbolProvider` deserializes from those directories lazily, so the
 * session sees a coherent upstream ABI as long as it is rebuilt whenever an upstream
 * unit commits a new output (which [HotUnitSession] guarantees).
 */
internal fun buildUpstreamTier(
    unitName: String,
    upstreamPaths: List<String>,
    friendPaths: List<String>,
    tier: LibraryTier,
    configuration: CompilerConfiguration,
    projectEnvironment: VfsBasedProjectEnvironment,
): UpstreamTier {
    val context = FirJvmSessionFactory.Context(
        configuration,
        projectEnvironment,
        JvmClasspath.ProjectLibraries(),
        javaInterop = projectEnvironment.javaInterop(configuration),
    )
    val extensionRegistrars = configuration.getCompilerExtensions(FirExtensionRegistrar)
    val settings = configuration.languageVersionSettings

    val upstreamFriends = friendPaths.filter { friend -> upstreamPaths.any { friend.startsWith(it) } }
    val dependencyList = DependencyListForCliModule.build {
        val data = createData("<upstream dependencies of $unitName>")
        dependencies(data, upstreamPaths)
        friendDependencies(data, upstreamFriends)
    }
    // The default MultipleModuleDataProvider does not report its paths, which makes the
    // session's class finder fall back to the WHOLE classpath: the finder would locate a
    // class in an older upstream generation (or a sibling unit), module attribution would
    // drop it, and the unit would compile against a stale ABI. Reporting the paths keeps
    // the finder scoped to exactly this tier's roots.
    val moduleDataProvider = PathsAwareModuleDataProvider(
        dependencyList.moduleDataProvider,
        upstreamPaths.mapTo(LinkedHashSet()) { java.nio.file.Paths.get(it) },
    )
    val session = FirJvmSessionFactory.createLibrarySession(
        tier.librarySession,
        moduleDataProvider,
        extensionRegistrars,
        settings,
        context,
    )
    return UpstreamTier(dependencyList, session, upstreamPaths)
}

/**
 * The dependency list a unit's *source* session attaches to: the regular dependencies of
 * both tiers, with friend classification carried per tier. Everything the contract of
 * [DependencyListForCliModule] requires holds: every module data of the merged provider is
 * present in one of the lists, and each data is already bound to its own library session.
 */
internal fun mergedDependencyList(
    tier: LibraryTier,
    upstream: UpstreamTier,
    externalFriendPaths: List<String>,
    upstreamFriendPaths: List<String>,
): DependencyListForCliModule = DependencyListForCliModule.build {
    dependencies(tier.moduleData, tier.key.externalPaths)
    dependencies(upstream.moduleData, upstream.paths)
    if (externalFriendPaths.isNotEmpty()) friendDependencies(tier.moduleData, externalFriendPaths)
    if (upstreamFriendPaths.isNotEmpty()) friendDependencies(upstream.moduleData, upstreamFriendPaths)
}

/** A [ModuleDataProvider] that reports its classpath paths — see [buildUpstreamTier]. */
private class PathsAwareModuleDataProvider(
    private val delegate: ModuleDataProvider,
    private val paths: Set<java.nio.file.Path>,
) : ModuleDataProvider() {
    override val allModuleData: Collection<FirModuleData> get() = delegate.allModuleData
    override val regularDependenciesModuleData: FirModuleData get() = delegate.regularDependenciesModuleData
    override fun getModuleData(path: java.nio.file.Path?): FirModuleData? = delegate.getModuleData(path)
    override fun getModuleDataPaths(moduleData: FirModuleData): Set<java.nio.file.Path> = paths
}

/**
 * [SessionConstructionUtils.prepareSessions] for one unit of a multi-unit project: the
 * shared-library and library sessions are NOT created here — they are the resident tiers,
 * created once per library set and once per upstream change. Only the source session
 * (which observes the sources, and therefore cannot survive a transaction) is fresh.
 */
internal fun CompilerConfiguration.prepareUnitSessions(
    rootModuleName: Name,
    tier: LibraryTier,
    upstream: UpstreamTier,
    mergedList: DependencyListForCliModule,
    sources: GroupedKtSources,
): List<SessionWithSources> {
    val extensionRegistrars = getCompilerExtensions(FirExtensionRegistrar)

    return SessionConstructionUtils.prepareSessions(
        sources = sources,
        configuration = this,
        rootModuleName = rootModuleName,
        targetPlatform = JvmPlatforms.unspecifiedJvmPlatform,
        metadataCompilationMode = false,
        libraryList = mergedList,
        extensionRegistrars = extensionRegistrars,
        createSeparateSessionForScripts = true,
        // Single-platform JVM only: HMPP modes are not supported by the hot compiler.
        createMetadataSessionFactoryContextForHmppCommonLibrarySession = { shouldNotBeCalled() },
        createSharedLibrarySession = { tier.sharedLibrarySession },
        createLibrarySession = { /* the upstream tier is built and cached by HotUnitSession */ },
        createSourceSession = FirSessionProducer { moduleData, kmpModuleKind, sessionConfigurator ->
            FirJvmSessionFactory.createSourceSession(
                moduleData,
                createIncrementalCompilationSymbolProviders = { null },
                extensionRegistrars,
                this,
                tier.context,
                kmpModuleKind,
                sessionConfigurator,
            )
        },
    )
}

/** Absolute source roots of a configuration (what the watcher watches for this unit). */
internal fun CompilerConfiguration.sourceRootFiles(): List<File> =
    getList(CLIConfigurationKeys.CONTENT_ROOTS)
        .filterIsInstance<KotlinSourceRoot>()
        .map { File(it.path) }

/** The unit's classpath files as [JvmClasspathRoot]s, used for fingerprinting jar changes. */
internal fun CompilerConfiguration.classpathRootFiles(): List<File> =
    getList(CLIConfigurationKeys.CONTENT_ROOTS)
        .mapNotNull { root ->
            when (root) {
                is JvmClasspathRoot -> root.file
                is VirtualJvmClasspathRoot -> File(root.file.toNioPath().toAbsolutePath().normalize().toString())
                else -> null
            }
        }

/** The `-Xfriend-path` entries of a unit's configuration. */
internal fun CompilerConfiguration.friendPaths(): List<String> =
    getList(JVMConfigurationKeys.FRIEND_PATHS).map { File(it).absolutePath }
