/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.mock.MockProject
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.*
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmClasspathIndexes
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleResolver
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.kotlin.MetadataFinderFactory
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import java.nio.file.Paths

/**
 * The classpath of a JVM compilation: its indexes, the Java module finder and resolver, and the Kotlin class finder factory, built
 * from the configuration's content roots.
 *
 * It does not release the jar archives opened through its index: they belong to the FastJar file system of the application environment,
 * which releases them when the last compiler environment is disposed and on the idle cleanup of the daemon and BTA.
 */
class JvmClasspathEnvironment(
    configuration: CompilerConfiguration,
    jarFileSystem: VirtualFileSystem?,
    locationToVirtualFile: (JvmRootLocation) -> VirtualFile?,
    javaFileManager: KotlinCliJavaFileManagerImpl,
) {
    val classpathIndexes = JvmClasspathIndexes(configuration, jarFileSystem)

    val javaModuleFinder = CliJavaModuleFinder(
        configuration.jdkHome, configuration, javaFileManager, configuration.jdkRelease,
        classpathIndexes.rootRegistry, classpathIndexes.rootEntryFactory,
    )

    val classpathRootsResolver = ClasspathRootsResolver(
        configuration,
        additionalModules = configuration.additionalJavaModules,
        locationToVirtualFile,
        javaModuleFinder,
        requireStdlibModule = !configuration.allowKotlinPackage,
        outputDirectory(configuration)?.let { JvmClasspathRootId.of(Paths.get(it)) },
        javaFileManager::findClassOnClasspath,
        configuration.jdkRelease,
        hasKotlinSources = configuration.contentRoots.any { it is KotlinSourceRoot },
        rootRegistry = classpathIndexes.rootRegistry,
        rootEntries = classpathIndexes.rootEntryFactory,
    )

    val initialRoots: List<JavaRoot>
    val singleJavaFileRoots: List<JavaRoot>

    val kotlinClassFinderFactory: CliVirtualFileFinderFactory
    val javaModuleResolver: CliJavaModuleResolver

    init {
        val [roots, javaModules, singleFileRoots] = classpathRootsResolver.convertClasspathRoots(configuration.contentRoots)
        initialRoots = roots
        singleJavaFileRoots = singleFileRoots

        classpathIndexes.addRoots(roots)

        kotlinClassFinderFactory = CliVirtualFileFinderFactory(
            classpathIndexes.classFinderIndex,
            enableSearchInCtSym = configuration.jdkRelease != null,
            configuration.perfManager,
            vfsIndex = classpathIndexes.javaFileManagerIndex,
        )
        javaModuleResolver = CliJavaModuleResolver(
            classpathRootsResolver.javaModuleGraph, javaModules, javaModuleFinder.systemModules.toList(),
            kotlinClassFinderFactory.create(JvmClasspath.ProjectLibraries()),
            classpathIndexes.rootRegistry,
            classpathRootsResolver.javaModuleAccess,
        )
    }

    /** Registers the objects as the project services read by the PSI Java view and the code shared with the Analysis API. */
    fun registerProjectServices(project: MockProject) {
        project.registerService(JavaModuleResolver::class.java, javaModuleResolver)
        project.registerService(VirtualFileFinderFactory::class.java, kotlinClassFinderFactory)
        project.registerService(MetadataFinderFactory::class.java, CliMetadataFinderFactory(kotlinClassFinderFactory))
    }
}

private fun outputDirectory(configuration: CompilerConfiguration): String? =
    configuration.modules.singleOrNull()?.getOutputDirectory() ?: configuration.outputDirectory?.absolutePath
