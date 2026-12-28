/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.testEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.CliVirtualFileFinderFactory
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtension
import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtensions
import org.jetbrains.kotlin.cli.jvm.index.nio.JarClassFileHandle
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.config.useNioJvmDependenciesIndex
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream

/**
 * The jar archives read by NIO root entries belong to the FastJar file system of the application environment, so they are released
 * where FastJar releases its archives: when the last compiler environment is disposed, and on the idle cleanup of the daemon and BTA.
 */
@OptIn(CoreEnvironmentDeprecation::class)
class NioRootEntriesLifecycleTest {
    @TempDir
    lateinit var tempDir: Path

    private val classBytes = byteArrayOf(1, 2, 3)

    @BeforeEach
    fun assumeFastJar() {
        newFastJarFileSystem().clearHandlersCache()
    }

    private fun jarWithClass(): Path = tempDir.resolve("lib.jar").also { jar ->
        ZipOutputStream(jar.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("p/A.class"))
            out.write(classBytes)
            out.closeEntry()
        }
    }

    private fun configuration(jar: Path): CompilerConfiguration = KotlinTestUtils.newConfiguration().apply {
        put(JVMConfigurationKeys.NO_JDK, true)
        useJavaDirect = true
        useNioJvmDependenciesIndex = true
        addJvmClasspathRoot(jar.toFile())
    }

    private val applicationArchives: JarArchiveCache
        get() {
            val applicationEnvironment = checkNotNull(KotlinCoreApplicationEnvironment.instance)
            return checkNotNull(applicationEnvironment.fastJarFileSystem).archives
        }

    /** Reads `p/A` from [jar] through the NIO entries of the class finder of [project]; this opens the archive. */
    private fun readClass(jar: Path, project: Project) {
        val index = (project.getService(VirtualFileFinderFactory::class.java) as CliVirtualFileFinderFactory).index
        val handle = index.findClassFiles(ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)).single()
        assertInstanceOf(JarClassFileHandle::class.java, handle)
        assertArrayEquals(classBytes, handle.readBytes())
        assertTrue(applicationArchives.isOpen(jar), "the archive is open while the environment lives")
    }

    @Test
    fun disposingKotlinCoreEnvironmentReleasesArchives() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        val archives = try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            readClass(jar, environment.project)
            applicationArchives
        } finally {
            disposeRootDisposable(disposable)
        }
        assertFalse(archives.isOpen(jar), "disposing the last environment releases the archive")
    }

    @Test
    fun disposingPipelineProjectEnvironmentReleasesArchives() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        val archives = try {
            val configuration = configuration(jar).apply { testEnvironment = true }
            val projectEnvironment = JvmCompilerEnvironmentFactory(configuration, disposable).projectEnvironment
            readClass(jar, projectEnvironment.project)
            applicationArchives
        } finally {
            disposeRootDisposable(disposable)
        }
        assertFalse(archives.isOpen(jar), "disposing the last environment releases the archive")
    }

    @Test
    fun disposingPipelineEnvironmentKeepsArchivesOfOtherEnvironments() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        val otherDisposable = Disposer.newDisposable()
        try {
            val configuration = configuration(jar).apply { testEnvironment = true }
            val projectEnvironment = JvmCompilerEnvironmentFactory(configuration, disposable).projectEnvironment
            val otherEnvironment = JvmCompilerEnvironmentFactory(
                configuration(jar).apply { testEnvironment = true },
                otherDisposable,
            ).projectEnvironment

            val classpathEnvironment = checkNotNull(projectEnvironment.classpathEnvironment)
            assertSame(
                classpathEnvironment.kotlinClassFinderFactory,
                projectEnvironment.project.getService(VirtualFileFinderFactory::class.java),
            )
            readClass(jar, projectEnvironment.project)

            Disposer.dispose(disposable)
            assertTrue(applicationArchives.isOpen(jar), "disposing one of the environments keeps the shared archive open")
            readClass(jar, otherEnvironment.project)
        } finally {
            disposeRootDisposable(disposable)
            disposeRootDisposable(otherDisposable)
        }
    }

    @Test
    fun idleCleanupReleasesArchivesOfLiveEnvironment() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            readClass(jar, environment.project)

            // What the daemon and BTA call between compilations (`clearJarCache`, `finishProjectCompilation`).
            checkNotNull(KotlinCoreApplicationEnvironment.instance).idleCleanup()
            assertFalse(applicationArchives.isOpen(jar), "the idle cleanup releases the archive")

            // The archive is reopened on the next read.
            readClass(jar, environment.project)
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun jarDeletedAfterIndexingFailsOnRead() {
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            val index = (environment.project.getService(VirtualFileFinderFactory::class.java) as CliVirtualFileFinderFactory).index
            val classId = ClassId.fromString("p/A")
            val extensions = JavaFileExtensions(JavaFileExtension.CLASS)
            assertTrue(index.findClassFiles(classId, extensions).isNotEmpty())

            Files.delete(jar)
            val handle = index.findClassFiles(classId, extensions).single()
            assertThrows(NoSuchFileException::class.java) { handle.readBytes() }
            assertFalse(applicationArchives.isOpen(jar), "a missing jar is not opened")
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    @Test
    fun jarDeletedAfterReadKeepsServingRetainedHandle() {
        assumeFalse(System.getProperty("os.name", "").startsWith("Windows"), "Windows cannot delete an open jar")
        val jar = jarWithClass()
        val disposable = Disposer.newDisposable()
        try {
            val environment = KotlinCoreEnvironment.create(disposable, configuration(jar))
            val index = (environment.project.getService(VirtualFileFinderFactory::class.java) as CliVirtualFileFinderFactory).index
            val handle = index.findClassFiles(ClassId.fromString("p/A"), JavaFileExtensions(JavaFileExtension.CLASS)).single()
            assertArrayEquals(classBytes, handle.readBytes())
            assertTrue(applicationArchives.isOpen(jar), "the archive stays open while the environment lives")

            Files.delete(jar)
            assertArrayEquals(classBytes, handle.readBytes())
        } finally {
            disposeRootDisposable(disposable)
        }
    }
}
