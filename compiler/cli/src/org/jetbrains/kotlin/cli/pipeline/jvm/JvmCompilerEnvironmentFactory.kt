/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline.jvm

import com.intellij.core.CoreJavaFileManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.additionalSourceFilesInput
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.contentRoots
import org.jetbrains.kotlin.cli.jvm.compiler.*
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.SingleJavaFileRootsIndex
import org.jetbrains.kotlin.cli.jvm.index.findVirtualFile
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.compiler.plugin.tryApplyPluginConfigurationUpdates
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.perfManager
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.config.usePsiClassFilesReading
import org.jetbrains.kotlin.fir.extensions.AdditionalSourceFilesInput
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import java.io.File

/**
 * Creates the environments of a JVM compilation, each on the first request, on top of the shared compiler runtime: the classpath
 * ([JvmClasspathEnvironment]) and the project environment. A compilation which needs no project (java-direct, a parser without PSI)
 * asks for [classpathEnvironment] only; the PSI Java view (`-Xjava-direct=false`), the PSI parse kind, the light-tree parser and
 * plugins which read the project area ask for [projectEnvironment].
 *
 * The project environment registers the compiler plugins and, unless their configuration updates are already applied (see
 * [applyPluginConfigurationUpdates]), runs `CompilerConfigurationExtension.updateConfiguration`, which may change the content
 * roots. A compilation whose plugins do so must request the project environment before the classpath: creating it after the
 * classpath fails if the content roots change, since the classpath is already built from them.
 *
 * If the configuration allows it ([canReadJarsWithoutApplication]) and no project environment exists yet, the classpath environment
 * reads the jars through an archive cache of its own, so that it needs no application; the application is then created only for
 * the project environment or a `VirtualFile` lookup of a classpath root.
 *
 * The factory owns the environments it created: [close] disposes the project environment and, unless the runtime is held through the given
 * [runtime] handle, releases its own handle on the runtime (which is disposed when no other compilation holds it).
 */
class JvmCompilerEnvironmentFactory(
    val configuration: CompilerConfiguration,
    parentDisposable: Disposable? = null,
    private val runtime: CompilerRuntimeHandle? = null,
) : AutoCloseable {
    @Volatile
    private var isClosed = false

    private val disposable = Disposer.newDisposable("JvmCompilerEnvironmentFactory").also { disposable ->
        Disposer.register(disposable) { isClosed = true }
        if (parentDisposable != null) Disposer.register(parentDisposable, disposable)
    }

    @OptIn(CoreEnvironmentDeprecation::class)
    private val applicationEnvironment: KotlinCoreApplicationEnvironment by lazy(LazyThreadSafetyMode.NONE) {
        runtime?.applicationEnvironment ?: run {
            setupIdeaStandaloneExecution()
            KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(disposable)
        }
    }

    private val jarFileSystem: VirtualFileSystem by lazy(LazyThreadSafetyMode.NONE) {
        applicationEnvironment.jarFileSystemFor(configuration)
    }

    private fun createJarArchivesWithoutApplication(): JarArchiveCache? {
        // with a project environment, the jars are read through its file system
        if (coreProjectEnvironmentDelegate.isInitialized() || !configuration.canReadJarsWithoutApplication) return null
        return FastJarFileSystem.createArchiveCacheIfUnmappingPossible()?.also { archives ->
            Disposer.register(disposable) { archives.clear() }
        }
    }

    private val classpathEnvironmentDelegate = lazy(LazyThreadSafetyMode.NONE) {
        val jarArchivesWithoutApplication = createJarArchivesWithoutApplication()
        if (jarArchivesWithoutApplication != null) {
            @Suppress("UnstableApiUsage")
            JvmClasspathEnvironment(
                configuration,
                locationToVirtualFile = { it.findVirtualFile(applicationEnvironment.localFileSystem, jarFileSystem) },
                jarArchives = jarArchivesWithoutApplication,
            )
        } else {
            @Suppress("UnstableApiUsage") val localFileSystem = applicationEnvironment.localFileSystem
            JvmClasspathEnvironment(configuration, jarFileSystem, { it.findVirtualFile(localFileSystem, jarFileSystem) })
        }
    }

    val classpathEnvironment: JvmClasspathEnvironment
        get() = open(classpathEnvironmentDelegate).value

    /** Why the project environment could not be created after the classpath; set once, it fails every later request. */
    @Volatile
    private var contentRootsChanged: IllegalStateException? = null

    private val coreProjectEnvironmentDelegate = lazy(LazyThreadSafetyMode.NONE) {
        val contentRootsOfClasspath = if (classpathEnvironmentDelegate.isInitialized()) configuration.contentRoots.toList() else null
        KotlinCoreProjectEnvironment(disposable, applicationEnvironment, configuration, jarFileSystem)
            .also { checkContentRootsUnchanged(contentRootsOfClasspath) }
    }

    /** The bare project environment: plugins registered, no classpath services. */
    val coreProjectEnvironment: KotlinCoreProjectEnvironment
        get() = open(coreProjectEnvironmentDelegate).value

    /** Whether a project environment was created, by [coreProjectEnvironment] or [projectEnvironment]. */
    val isProjectEnvironmentCreated: Boolean
        get() = coreProjectEnvironmentDelegate.isInitialized()

    /** The project environment with the services of [classpathEnvironment] and the PSI Java view over its classpath. */
    val projectEnvironment: VfsBasedProjectEnvironment
        get() = open(projectEnvironmentDelegate).value

    private val projectEnvironmentDelegate = lazy(LazyThreadSafetyMode.NONE) {
        createProjectEnvironment(coreProjectEnvironment, classpathEnvironment)
    }

    val projectEnvironmentIfCreated: VfsBasedProjectEnvironment?
        get() = if (projectEnvironmentDelegate.isInitialized()) projectEnvironmentDelegate.value else null

    /**
     * Registers the compiler plugins and applies their configuration updates, through the project environment if a plugin needs
     * the project. The plugin disposables are disposed with this factory.
     */
    fun applyPluginConfigurationUpdates() {
        if (!configuration.tryApplyPluginConfigurationUpdates(open(disposable))) {
            coreProjectEnvironment
        }
    }

    /**
     * The environment of a compilation: the classpath environment if neither the parser, the Java view nor a plugin needs the
     * project, otherwise the project environment. The plugin configuration updates are applied first, since they may change
     * the parse tree kind or the Java view.
     */
    fun createCompilationEnvironment(): JvmCompilationEnvironment {
        if (configuration.parseTreeKind.isKmp) applyPluginConfigurationUpdates()
        // the light-tree and PSI parsers need the project
        val needsProject = isProjectEnvironmentCreated || !configuration.parseTreeKind.isKmp || !configuration.useJavaDirect
        return if (needsProject) projectEnvironment else classpathEnvironment
    }

    /** The input of the additional source files: through the project environment if it exists, otherwise through the classpath. */
    fun additionalSourceFilesInput(): AdditionalSourceFilesInput =
        projectEnvironmentIfCreated?.additionalSourceFilesInput(configuration)
            ?: classpathEnvironment.additionalSourceFilesInput(configuration)

    override fun close() {
        Disposer.dispose(disposable)
    }

    private fun <T> open(value: T): T {
        check(!isClosed) { "The JvmCompilerEnvironmentFactory is closed" }
        contentRootsChanged?.let { throw IllegalStateException(it.message, it) }
        return value
    }

    private fun checkContentRootsUnchanged(contentRootsOfClasspath: List<ContentRoot>?) {
        if (contentRootsOfClasspath == null || configuration.contentRoots == contentRootsOfClasspath) return
        // A failed lazy is initialized again on the next request, when the plugins may leave the content roots unchanged: keep the
        // failure instead.
        throw IllegalStateException(
            "The project environment changed the content roots after the classpath was built from them: " +
                    "request the project environment before the classpath environment"
        ).also { contentRootsChanged = it }
    }

    @Suppress("UnstableApiUsage")
    private fun createProjectEnvironment(
        projectEnvironment: KotlinCoreProjectEnvironment,
        classpathEnvironment: JvmClasspathEnvironment,
    ): VfsBasedProjectEnvironment {
        val project = projectEnvironment.project
        val javaFileManager = project.getService(CoreJavaFileManager::class.java) as KotlinCliJavaFileManagerImpl

        val classpathIndexes = classpathEnvironment.classpathIndexes
        val rootRegistry = classpathIndexes.rootRegistry
        val rootsIndex = classpathIndexes.javaFileManagerIndex

        classpathEnvironment.registerProjectServices(project)

        project.setupHighestLanguageLevel()

        return ProjectEnvironmentWithCoreEnvironmentEmulation(
            project,
            listOfNotNull(jarFileSystem, applicationEnvironment.jrtFileSystem, applicationEnvironment.localFileSystem),
            projectEnvironment,
            classpathEnvironment,
        ).also {
            it.registerIndexedClasspathRoots(rootsIndex.indexedRoots.map(JavaRoot::id).asIterable(), rootRegistry::findVirtualFile)
            javaFileManager.initialize(
                rootsIndex,
                classpathEnvironment.packagePartProviders,
                SingleJavaFileRootsIndex(classpathEnvironment.singleJavaFileRoots, rootRegistry),
                configuration.usePsiClassFilesReading,
                classpathEnvironment.javaModuleFinder,
                configuration.perfManager,
                beforePsiAccess = it::ensurePsiClasspathRootsRegistered,
            )
        }
    }

    private class ProjectEnvironmentWithCoreEnvironmentEmulation(
        project: Project,
        knownFileSystems: List<VirtualFileSystem>,
        projectEnvironment: KotlinCoreProjectEnvironment,
        override val classpathEnvironment: JvmClasspathEnvironment,
    ) : VfsBasedProjectEnvironment(project, knownFileSystems, classpathEnvironment::getPackagePartProvider) {
        @Suppress("UnstableApiUsage")
        private val psiClasspathRoots =
            classpathEnvironment.classpathIndexes.createPsiClasspathRoots(projectEnvironment::addSourcesToClasspath)

        init {
            // The roots indexed so far, including those added before the project environment was created.
            psiClasspathRoots.addRoots(classpathEnvironment.classpathIndexes.javaFileManagerIndex.indexedRoots.map(JavaRoot::id).toList())
            classpathEnvironment.onRootsAdded { rootIds ->
                psiClasspathRoots.addRoots(rootIds)
                registerIndexedClasspathRoots(rootIds, classpathEnvironment.classpathIndexes.rootRegistry::findVirtualFile)
            }
        }

        override fun ensurePsiClasspathRootsRegistered() = psiClasspathRoots.ensureRegistered()

        override fun updateClasspath(classpath: List<File>) {
            classpathEnvironment.updateClasspath(classpath.map { JvmClasspathRoot(it) })
        }
    }
}
