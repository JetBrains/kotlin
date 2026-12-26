/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.core.CoreJavaFileManager
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.ProjectScope
import com.intellij.util.io.URLUtil
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.FrontendConfigurationKeys
import org.jetbrains.kotlin.cli.common.testEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.CliVirtualFileFinderFactory
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCliJavaFileManagerImpl
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtension
import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtensions
import org.jetbrains.kotlin.cli.jvm.index.VfsClassFileHandle
import org.jetbrains.kotlin.cli.jvm.index.nio.JarClassFileHandle
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.useFastJarFileSystem
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.config.useNioJvmDependenciesIndex
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

/**
 * With java-direct, NIO entries and FastJar, a jar is read through its NIO entries under one archive cache key; the PSI Java view adds its
 * FastJar handler (the VFS tree of the jar) over the same parsed archive only on its first request. In PSI mode (`-Xjava-direct=false`)
 * and with `-Xuse-fast-jar-file-system=false` the PSI classpath is set up eagerly, as before.
 */
@OptIn(CoreEnvironmentDeprecation::class)
class NioRootEntriesPsiClasspathTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun coreEnvironmentDefersPsiClasspathUntilFileManagerLookup() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            val fileSystem = fastJarFileSystem()

            assertFalse(fileSystem.hasHandler(jar))
            assertNioClassReadDoesNotOpenFastJar(jar, environment.project)

            val fileManager = environment.project.getService(CoreJavaFileManager::class.java)
            assertNotNull(fileManager.findClass("p.A", GlobalSearchScope.allScope(environment.project)))
            assertTrue(fileSystem.hasHandler(jar))
            assertCachedOnce(jar)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun coreEnvironmentDefersPsiClasspathUntilClassIdLookup() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            val fileManager = environment.project.getService(CoreJavaFileManager::class.java) as KotlinCliJavaFileManagerImpl

            assertFalse(fastJarFileSystem().hasHandler(jar))

            assertNotNull(fileManager.findClass(ClassId.fromString("p/A"), ProjectScope.getLibrariesScope(environment.project)))
            assertTrue(fastJarFileSystem().hasHandler(jar))
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun pipelineEnvironmentDefersPsiClasspathUntilSearchScopeLookup() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar).apply { testEnvironment = true }
            val environment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)
            val fileSystem = fastJarFileSystem()

            assertFalse(fileSystem.hasHandler(jar))
            assertNioClassReadDoesNotOpenFastJar(jar, environment.project)

            val scope = environment.psiSearchScope(JvmClasspath.ProjectLibraries())
            assertTrue(fileSystem.hasHandler(jar))
            val fileManager = environment.project.getService(CoreJavaFileManager::class.java)
            assertNotNull(fileManager.findClass("p.A", scope))
            assertCachedOnce(jar)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun pipelineEnvironmentRegistersPsiClasspathOnHostRequest() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar).apply { testEnvironment = true }
            val environment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)

            environment.ensurePsiClasspathRootsRegistered()
            val jarRoot = checkNotNull(fastJarFileSystem().findFileByPath(jar.toString() + URLUtil.JAR_SEPARATOR))
            assertTrue(ProjectScope.getLibrariesScope(environment.project).contains(jarRoot))
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun coreEnvironmentDefersPsiClasspathOfUpdatedClasspath() {
        val jar = jarWithClass()
        val addedJar = Files.copy(jar, tempDir.resolve("added.jar"))
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))

            assertEquals(listOf(addedJar.toFile()), environment.updateClasspath(listOf(JvmClasspathRoot(addedJar.toFile()))))
            assertFalse(fastJarFileSystem().hasHandler(addedJar))
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun coreEnvironmentKeepsPsiClasspathEagerWithoutJavaDirect() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            KotlinCoreEnvironment.create(disposable, configuration(jar, javaDirect = false))
            assertTrue(fastJarFileSystem().hasHandler(jar))
            assertCachedOnce(jar)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun pipelineEnvironmentKeepsPsiClasspathEagerWithoutJavaDirect() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar, javaDirect = false).apply { testEnvironment = true }
            JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)
            assertTrue(fastJarFileSystem().hasHandler(jar))
            assertCachedOnce(jar)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun coreEnvironmentKeepsPsiClasspathEagerWithoutFastJar() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar, fastJar = false))
            assertJarReadWithoutFastJar(jar, environment.project)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun pipelineEnvironmentKeepsPsiClasspathEagerWithoutFastJar() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar, fastJar = false).apply { testEnvironment = true }
            val environment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)
            assertJarReadWithoutFastJar(jar, environment.project)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    /** With the KMP parse tree kind and FastJar, the classpath environment reads the jar through an archive cache of its own. */
    @Test
    fun kmpClasspathEnvironmentReadsJarThroughOwnArchiveCache() {
        val jar = jarWithClass()
        val archives = FastJarFileSystem.createArchiveCacheIfUnmappingPossible()
        assumeTrue(archives != null, "Mapped buffers cannot be unmapped on this runtime")
        archives?.clear()
        JvmCompilerEnvironmentFactory(kmpConfiguration(jar)).use { factory ->
            val handle = factory.classpathEnvironment.kotlinClassFinderFactory.index.findClassFiles(
                ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)
            ).single()
            assertInstanceOf(JarClassFileHandle::class.java, handle)
            assertTrue(handle.readBytes().isNotEmpty())
            val path = jar.toAbsolutePath().normalize()
            val applicationArchives = KotlinCoreApplicationEnvironment.instance?.fastJarFileSystem?.archives
            assertTrue(applicationArchives == null || applicationArchives.cachedArchivePaths.none { it.toAbsolutePath().normalize() == path })
        }
    }

    /** With the KMP parse tree kind, `-Xuse-fast-jar-file-system=false` still selects the core jar file system for both views. */
    @Test
    fun kmpEnvironmentReadsJarWithoutFastJar() {
        val jar = jarWithClass()
        JvmCompilerEnvironmentFactory(kmpConfiguration(jar, fastJar = false)).use { factory ->
            val handle = factory.classpathEnvironment.kotlinClassFinderFactory.index.findClassFiles(
                ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)
            ).single()
            assertInstanceOf(VfsClassFileHandle::class.java, handle)
            assertJarReadWithoutFastJar(jar, factory.projectEnvironment.project)
        }
    }

    /** A root the VFS cannot open is left out of a search scope over the roots, as it is when the scope finds roots by path. */
    @Test
    fun searchScopeSkipsRootWithoutVirtualFile() {
        val jar = jarWithClass()
        val corruptJar = tempDir.resolve("corrupt.jar").apply { writeText("not a zip archive") }
        val disposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar, fastJar = false).apply {
                testEnvironment = true
                addJvmClasspathRoot(corruptJar.toFile())
            }
            val environment = JvmFrontendPipelinePhase.createProjectEnvironment(configuration, disposable)
            val roots = JvmClasspath.Roots(listOf(JvmClasspathRootId.of(corruptJar), JvmClasspathRootId.of(jar)))
            val scope = environment.psiSearchScope(roots)
            val fileManager = environment.project.getService(CoreJavaFileManager::class.java)
            assertNotNull(fileManager.findClass("p.A", scope))
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    private fun configuration(jar: Path, javaDirect: Boolean = true, fastJar: Boolean = true): CompilerConfiguration =
        KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.NO_JDK, true)
            useJavaDirect = javaDirect
            useNioJvmDependenciesIndex = true
            useFastJarFileSystem = fastJar
            addJvmClasspathRoot(jar.toFile())
        }

    private fun kmpConfiguration(jar: Path, fastJar: Boolean = true): CompilerConfiguration =
        configuration(jar, fastJar = fastJar).apply {
            put(FrontendConfigurationKeys.PARSE_TREE_KIND, KmpParseTreeKind)
            testEnvironment = true
        }

    /** The jar is cached under one key, although both the NIO entries and the FastJar handler read it. */
    private fun assertCachedOnce(jar: Path) {
        val path = jar.toAbsolutePath().normalize()
        assertEquals(1, fastJarFileSystem().archives.cachedArchivePaths.count { it.toAbsolutePath().normalize() == path })
    }

    /** Without FastJar, the jar is read through the core jar file system by both the class finder and the PSI Java view. */
    private fun assertJarReadWithoutFastJar(jar: Path, project: com.intellij.openapi.project.Project) {
        // Registered eagerly: the library scope has the jar before any PSI-side request.
        val jarRoot = checkNotNull(
            VirtualFileManager.getInstance().getFileSystem(StandardFileSystems.JAR_PROTOCOL)
                .findFileByPath(FileUtil.toSystemIndependentName(jar.toString()) + URLUtil.JAR_SEPARATOR)
        )
        assertTrue(ProjectScope.getLibrariesScope(project).contains(jarRoot))

        val classFinderFactory = project.getService(VirtualFileFinderFactory::class.java) as CliVirtualFileFinderFactory
        val handle = classFinderFactory.index.findClassFiles(
            ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)
        ).single()
        assertInstanceOf(VfsClassFileHandle::class.java, handle)
        val fileManager = project.getService(CoreJavaFileManager::class.java)
        assertNotNull(fileManager.findClass("p.A", GlobalSearchScope.allScope(project)))

        val fastJarFileSystem = KotlinCoreApplicationEnvironment.instance?.fastJarFileSystem ?: return
        assertFalse(fastJarFileSystem.hasHandler(jar))
        val path = jar.toAbsolutePath().normalize()
        assertTrue(fastJarFileSystem.archives.cachedArchivePaths.none { it.toAbsolutePath().normalize() == path })
    }

    private fun fastJarFileSystem(): FastJarFileSystem =
        checkNotNull(KotlinCoreApplicationEnvironment.instance?.fastJarFileSystem)

    private fun assertNioClassReadDoesNotOpenFastJar(jar: Path, project: com.intellij.openapi.project.Project) {
        val classFinderFactory = project.getService(VirtualFileFinderFactory::class.java) as CliVirtualFileFinderFactory
        val handle = classFinderFactory.index.findClassFiles(
            ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)
        ).single()
        assertInstanceOf(JarClassFileHandle::class.java, handle)
        assertTrue(handle.readBytes().isNotEmpty())
        assertFalse(fastJarFileSystem().hasHandler(jar))
    }

    private fun jarWithClass(): Path {
        val source = tempDir.resolve("src/p/A.java").apply {
            parent.createDirectories()
            writeText("package p; public class A {}")
        }
        val classes = tempDir.resolve("classes").createDirectories()
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(), source.toString()))

        val classBytes = classes.resolve("p/A.class").readBytes()
        return tempDir.resolve("lib.jar").also { jar ->
            ZipOutputStream(jar.outputStream()).use { output ->
                output.putNextEntry(ZipEntry("p/A.class"))
                output.write(classBytes)
                output.closeEntry()
            }
        }
    }
}
