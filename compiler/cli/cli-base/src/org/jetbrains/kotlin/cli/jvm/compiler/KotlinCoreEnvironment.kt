/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "UnstableApiUsage")

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.core.CoreJavaFileManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.*
import com.intellij.psi.impl.*
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.*
import org.jetbrains.kotlin.cli.jvm.index.*
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleResolver
import org.jetbrains.kotlin.compiler.plugin.*
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.extensions.*
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.kotlin.MetadataFinderFactory
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import java.io.File
import java.nio.file.Paths

@OptIn(CoreEnvironmentDeprecation::class)
class KotlinCoreEnvironment private constructor(
    val projectEnvironment: KotlinCoreProjectEnvironment,
    val configuration: CompilerConfiguration
) {
    private val classpathIndexes = JvmClasspathIndexes(configuration, projectEnvironment.jarFileSystem)
    private val psiClasspathRoots = PsiClasspathRoots(classpathIndexes.defersPsiClasspath) { rootId ->
        classpathIndexes.rootRegistry.findVirtualFile(rootId)?.let(projectEnvironment::addSourcesToClasspath)
    }

    val packagePartProviders: List<JvmPackagePartProvider>
        field = mutableListOf<JvmPackagePartProvider>()

    private val classpathRootsResolver: ClasspathRootsResolver
    private val initialRoots = ArrayList<JavaRoot>()

    init {
        val project = projectEnvironment.project

        val javaFileManager = project.getService(CoreJavaFileManager::class.java) as KotlinCliJavaFileManagerImpl

        val jdkHome = configuration.jdkHome
        val releaseTarget = configuration.jdkRelease
        val javaModuleFinder = CliJavaModuleFinder(
            jdkHome, configuration, javaFileManager, releaseTarget, classpathIndexes.rootRegistry, classpathIndexes.rootEntryFactory,
        )

        val outputDirectory = configuration.modules.singleOrNull()?.getOutputDirectory() ?: configuration.outputDirectory?.absolutePath
        val contentRoots = configuration.contentRoots

        classpathRootsResolver = ClasspathRootsResolver(
            configuration,
            additionalModules = configuration.additionalJavaModules,
            { it.findVirtualFile(applicationEnvironment.localFileSystem, projectEnvironment.jarFileSystem) },
            javaModuleFinder,
            requireStdlibModule = !configuration.allowKotlinPackage,
            outputDirectory?.let { JvmClasspathRootId.of(Paths.get(it)) },
            javaFileManager::findClassOnClasspath,
            jdkRelease = releaseTarget,
            hasKotlinSources = contentRoots.any { it is KotlinSourceRoot },
            rootRegistry = classpathIndexes.rootRegistry,
            rootEntries = classpathIndexes.rootEntryFactory,
        )

        (val roots, val javaModules = modules, val singleJavaFileRoots) = classpathRootsResolver.convertClasspathRoots(contentRoots)
        initialRoots.addAll(roots)

        // REPL updates classpath dynamically
        updateClasspathFromRootsIndex(classpathIndexes.addRoots(roots))

        val perfManager = configuration.perfManager

        javaFileManager.initialize(
            classpathIndexes.javaFileManagerIndex,
            packagePartProviders,
            SingleJavaFileRootsIndex(singleJavaFileRoots, classpathIndexes.rootRegistry),
            configuration.usePsiClassFilesReading,
            javaModuleFinder,
            perfManager,
            beforePsiAccess = ::ensurePsiClasspathRootsRegistered,
        )

        val fileFinderFactory =
            CliVirtualFileFinderFactory(
                classpathIndexes.classFinderIndex,
                enableSearchInCtSym = releaseTarget != null,
                perfManager,
                vfsIndex = classpathIndexes.javaFileManagerIndex,
            )
        project.registerService(
            JavaModuleResolver::class.java,
            CliJavaModuleResolver(
                classpathRootsResolver.javaModuleGraph, javaModules, javaModuleFinder.systemModules.toList(),
                fileFinderFactory.create(JvmClasspath.ProjectLibraries()),
                classpathIndexes.rootRegistry,
                classpathRootsResolver.javaModuleAccess,
            )
        )

        project.registerService(VirtualFileFinderFactory::class.java, fileFinderFactory)
        project.registerService(MetadataFinderFactory::class.java, CliMetadataFinderFactory(fileFinderFactory))
        project.setupHighestLanguageLevel()
    }

    fun createPackagePartProvider(classpath: JvmClasspath): JvmPackagePartProvider {
        return JvmPackagePartProvider(classpathIndexes.moduleMappings, classpath).apply {
            addRoots(initialRoots, configuration)
            packagePartProviders += this
        }
    }

    private val applicationEnvironment: CoreApplicationEnvironment
        get() = projectEnvironment.environment

    val project: Project
        get() = projectEnvironment.project

    /** The VFS files of the classpath roots this compilation indexed, in classpath order. */
    val indexedClasspathRoots: List<VirtualFile>
        get() = classpathIndexes.javaFileManagerIndex.indexedRoots
            .mapNotNull { classpathIndexes.rootRegistry.findVirtualFile(it.id) }.toList()

    /** The classpath root identities, in classpath order, without resolving them to VFS files. */
    val indexedClasspathRootIds: List<JvmClasspathRootId>
        get() = classpathIndexes.javaFileManagerIndex.indexedRoots.map(JavaRoot::id).toList()

    /** The [VirtualFile] of the classpath root [rootId], or `null` if the VFS cannot open it, e.g. a corrupt archive. */
    fun findIndexedClasspathRoot(rootId: JvmClasspathRootId): VirtualFile? = classpathIndexes.rootRegistry.findVirtualFile(rootId)

    /**
     * Adds the classpath roots to the PSI Java view if that was deferred (see [JvmClasspathIndexes.defersPsiClasspath]).
     *
     * The Java file manager and [VfsBasedProjectEnvironment.psiSearchScope] call it themselves. A host that reads PSI scopes of the
     * project directly, e.g. `ProjectScope.getLibrariesScope`, `FileIndexFacade` or `PackageIndex`, has to call it first: until then
     * the library scope is empty.
     */
    fun ensurePsiClasspathRootsRegistered() = psiClasspathRoots.ensureRegistered()

    private fun updateClasspathFromRootsIndex(index: JvmDependenciesIndex) {
        psiClasspathRoots.addRoots(index.indexedRoots.map(JavaRoot::id).toList())
    }

    fun updateClasspath(contentRoots: List<ContentRoot>): List<File>? {
        // TODO: add new Java modules to CliJavaModuleResolver
        val newRoots = classpathRootsResolver.convertClasspathRoots(contentRoots).roots - initialRoots

        val unindexedRoots = classpathIndexes.javaFileManagerIndex.getUnindexedRoots(newRoots)
        if (unindexedRoots.isEmpty()) return null

        val newIndex = classpathIndexes.addRoots(unindexedRoots)
        updateClasspathFromRootsIndex(newIndex)

        if (packagePartProviders.isEmpty()) {
            initialRoots.addAll(newRoots)
        } else {
            for (packagePartProvider in packagePartProviders) {
                packagePartProvider.addRoots(newRoots, configuration)
            }
        }

        configuration.addAll(CLIConfigurationKeys.CONTENT_ROOTS, contentRoots - configuration.contentRoots)

        // The files of local roots come from their locations, so that a jar is not opened through the VFS before the PSI Java view needs it.
        val rootRegistry = classpathIndexes.rootRegistry
        return newIndex.indexedRoots.mapNotNull { root ->
            when (val location = rootRegistry.location(root.id)) {
                is JvmRootLocation.LocalDirectory -> location.path.toFile()
                is JvmRootLocation.LocalFile -> location.path.toFile()
                is JvmRootLocation.ArchiveDirectory -> location.archive.toFile()
                else -> rootRegistry.findVirtualFile(root.id)?.let { file ->
                    VfsUtilCore.virtualToIoFile(VfsUtilCore.getVirtualFileForJar(file) ?: file)
                }
            }
        }.toList()
    }

    companion object {
        @JvmStatic
        @CoreEnvironmentDeprecation
        fun create(projectDisposable: Disposable, configuration: CompilerConfiguration): KotlinCoreEnvironment {
            setupIdeaStandaloneExecution()
            val appEnv = KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(projectDisposable)
            val projectEnv = KotlinCoreProjectEnvironment(projectDisposable, appEnv, configuration)
            val environment = KotlinCoreEnvironment(projectEnv, configuration)

            return environment
        }

        @JvmStatic
        @CoreEnvironmentDeprecation
        fun create(projectEnvironment: KotlinCoreProjectEnvironment, configuration: CompilerConfiguration): KotlinCoreEnvironment {
            return KotlinCoreEnvironment(projectEnvironment, configuration)
        }
    }
}
