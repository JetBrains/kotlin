/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "UnstableApiUsage")

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.core.CoreJavaFileManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.*
import com.intellij.psi.impl.*
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.jvm.config.*
import org.jetbrains.kotlin.cli.jvm.index.*
import org.jetbrains.kotlin.compiler.plugin.*
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.extensions.*
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import java.io.File

@OptIn(CoreEnvironmentDeprecation::class)
class KotlinCoreEnvironment private constructor(
    val projectEnvironment: KotlinCoreProjectEnvironment,
    val configuration: CompilerConfiguration
) {
    private val javaFileManager = projectEnvironment.project.getService(CoreJavaFileManager::class.java) as KotlinCliJavaFileManagerImpl

    val classpathEnvironment = JvmClasspathEnvironment(
        configuration,
        projectEnvironment.jarFileSystem,
        { it.findVirtualFile(projectEnvironment.environment.localFileSystem, projectEnvironment.jarFileSystem) },
        javaFileManager,
    )

    private val classpathIndexes = classpathEnvironment.classpathIndexes
    private val psiClasspathRoots = classpathIndexes.createPsiClasspathRoots(projectEnvironment::addSourcesToClasspath)

    val packagePartProviders: List<JvmPackagePartProvider>
        field = mutableListOf<JvmPackagePartProvider>()

    private val classpathRootsResolver = classpathEnvironment.classpathRootsResolver
    private val initialRoots = ArrayList<JavaRoot>(classpathEnvironment.initialRoots)

    init {
        val project = projectEnvironment.project

        updateClasspathFromRootsIndex(classpathIndexes.javaFileManagerIndex)

        javaFileManager.initialize(
            classpathIndexes.javaFileManagerIndex,
            packagePartProviders,
            SingleJavaFileRootsIndex(classpathEnvironment.singleJavaFileRoots, classpathIndexes.rootRegistry),
            configuration.usePsiClassFilesReading,
            classpathEnvironment.javaModuleFinder,
            configuration.perfManager,
            beforePsiAccess = ::ensurePsiClasspathRootsRegistered,
        )

        classpathEnvironment.registerProjectServices(project)
        project.setupHighestLanguageLevel()
    }

    fun createPackagePartProvider(classpath: JvmClasspath): JvmPackagePartProvider {
        return JvmPackagePartProvider(classpathIndexes.moduleMappings, classpath).apply {
            addRoots(initialRoots, configuration)
            packagePartProviders += this
        }
    }

    val project: Project
        get() = projectEnvironment.project

    /** The classpath root identities, in classpath order, without resolving them to VFS files. */
    val indexedClasspathRootIds: List<JvmClasspathRootId>
        get() = classpathIndexes.javaFileManagerIndex.indexedRoots.map(JavaRoot::id).toList()

    fun findIndexedClasspathRoot(rootId: JvmClasspathRootId): VirtualFile? = classpathIndexes.rootRegistry.findVirtualFile(rootId)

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
