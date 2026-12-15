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
    )

    private val classpathIndexes = classpathEnvironment.classpathIndexes
    private val psiClasspathRoots = classpathIndexes.createPsiClasspathRoots(projectEnvironment::addSourcesToClasspath)

    val packagePartProviders: List<JvmPackagePartProvider>
        get() = classpathEnvironment.packagePartProviders

    init {
        val project = projectEnvironment.project

        psiClasspathRoots.addRoots(classpathIndexes.javaFileManagerIndex.indexedRoots.map(JavaRoot::id).toList())
        classpathEnvironment.onRootsAdded(psiClasspathRoots::addRoots)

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

    fun createPackagePartProvider(classpath: JvmClasspath): JvmPackagePartProvider =
        classpathEnvironment.getPackagePartProvider(classpath)

    val project: Project
        get() = projectEnvironment.project

    /** The classpath root identities, in classpath order, without resolving them to VFS files. */
    val indexedClasspathRootIds: List<JvmClasspathRootId>
        get() = classpathIndexes.javaFileManagerIndex.indexedRoots.map(JavaRoot::id).toList()

    fun findIndexedClasspathRoot(rootId: JvmClasspathRootId): VirtualFile? = classpathIndexes.rootRegistry.findVirtualFile(rootId)

    fun ensurePsiClasspathRootsRegistered() = psiClasspathRoots.ensureRegistered()

    /** Adds [contentRoots] to the classpath, see [JvmClasspathEnvironment.updateClasspath]; returns the files of the added roots. */
    fun updateClasspath(contentRoots: List<ContentRoot>): List<File>? {
        val rootIds = classpathEnvironment.updateClasspath(contentRoots) ?: return null

        val rootRegistry = classpathIndexes.rootRegistry
        return rootIds.mapNotNull { rootId ->
            when (val location = rootRegistry.location(rootId)) {
                is JvmRootLocation.LocalDirectory -> location.path.toFile()
                is JvmRootLocation.LocalFile -> location.path.toFile()
                is JvmRootLocation.ArchiveDirectory -> location.archive.toFile()
                else -> rootRegistry.findVirtualFile(rootId)?.let { file ->
                    VfsUtilCore.virtualToIoFile(VfsUtilCore.getVirtualFileForJar(file) ?: file)
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @CoreEnvironmentDeprecation
        fun create(projectDisposable: Disposable, configuration: CompilerConfiguration): KotlinCoreEnvironment {
            setupIdeaStandaloneExecution()
            val appEnv = KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(projectDisposable)
            val projectEnv = KotlinCoreProjectEnvironment(
                projectDisposable,
                appEnv,
                configuration,
                appEnv.jarFileSystemFor(configuration),
            )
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
