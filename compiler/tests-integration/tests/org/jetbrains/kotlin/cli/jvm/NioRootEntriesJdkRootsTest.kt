/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.DeprecatedVirtualFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtFileSystem
import org.jetbrains.kotlin.test.CompilerTestUtil
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.Collections
import java.util.zip.ZipFile
import kotlin.io.path.writeText

/**
 * With FastJar available, a java-direct compilation with NIO entries reads JRT directly and uses FastJar for `ct.sym`, without
 * asking a [VirtualFileSystem] for them. With FastJar disabled or unavailable, the PSI classpath roots are registered eagerly, so
 * the JRT modules are asked for through the VFS, and `ct.sym` uses the core jar VFS.
 */
@OptIn(CoreEnvironmentDeprecation::class)
class NioRootEntriesJdkRootsTest {
    @TempDir
    lateinit var tempDir: Path

    private lateinit var sources: List<Path>

    @BeforeEach
    fun setUp() {
        val javaSource = tempDir.resolve("J.java")
        javaSource.writeText("public class J { public static java.util.Optional<String> empty() { return java.util.Optional.empty(); } }")
        val kotlinSource = tempDir.resolve("main.kt")
        kotlinSource.writeText("fun main() { println(J.empty().isPresent || java.util.Base64.getEncoder() == null) }")
        sources = listOf(javaSource, kotlinSource)
    }

    @Test
    fun jrtModules() {
        compileAndCollectJdkRootLookups(checkJdkRoots = ::checkJrtRoots)
    }

    @Test
    fun ctSymRelease8() {
        assertCtSymHasRelease(8)
        compileAndCheckCtSymRoots("-Xjdk-release=8")
    }

    @Test
    fun ctSymModulesRelease11() {
        assertCtSymHasRelease(11)
        compileAndCheckCtSymRoots("-Xjdk-release=11")
    }

    @Test
    fun psiJavaViewAsksForJrtModules() {
        assertTrue(compileAndCollectJdkRootLookups("-Xjava-direct=false").any { it.startsWith("jrt://") })
    }

    @Test
    fun psiJavaViewAsksForCtSym() {
        assertCtSymHasRelease(8)
        assertTrue(compileAndCollectJdkRootLookups("-Xjava-direct=false", "-Xjdk-release=8").any { it.contains("/ct.sym!/") })
    }

    @Test
    fun vfsEntriesAskForJrtModules() {
        assertTrue(compileAndCollectJdkRootLookups("-Xuse-nio-jvm-dependencies-index=false").any { it.startsWith("jrt://") })
    }

    @Test
    fun vfsEntriesAskForCtSym() {
        assertCtSymHasRelease(8)
        assertTrue(
            compileAndCollectJdkRootLookups("-Xuse-nio-jvm-dependencies-index=false", "-Xjdk-release=8").any { it.contains("/ct.sym!/") }
        )
    }

    @Test
    fun withoutFastJar() {
        assertTrue(compileAndCollectJdkRootLookups("-Xuse-fast-jar-file-system=false").any { it.startsWith("jrt://") })
        assertCtSymHasRelease(8)
        assertTrue(
            compileAndCollectJdkRootLookups("-Xuse-fast-jar-file-system=false", "-Xjdk-release=8").any { it.contains("/ct.sym!/") }
        )
    }

    /**
     * Compiles [sources] in an application whose `jrt` and core jar file systems record the JDK roots asked for as
     * `<protocol>://<path>`, and runs [checkJdkRoots] on the recorded roots and on the FastJar file system, whose archive and
     * handler state is cleared when the application is disposed.
     */
    private fun compileAndCollectJdkRootLookups(
        vararg extraArgs: String,
        checkJdkRoots: (List<String>, FastJarFileSystem?) -> Unit = { _, _ -> },
    ): List<String> {
        val disposable = Disposer.newDisposable()
        try {
            assertNull(KotlinCoreApplicationEnvironment.instance, "another test keeps the application environment alive")
            val environment = KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(disposable, ::RecordingEnvironment)
            assertInstanceOf(RecordingEnvironment::class.java, environment)
            val args = sources.map(Path::toString) + listOf("-d", tempDir.resolve("out").toString()) + extraArgs
            val [output, exitCode] = CompilerTestUtil.executeCompiler(K2JVMCompiler(), args)
            assertEquals(ExitCode.OK, exitCode, output)
            val jrtLookups = (environment.jrtFileSystem as RecordingFileSystem).lookups
            val jarLookups = (environment.jarFileSystem as RecordingFileSystem).lookups
            val lookups = jrtLookups + jarLookups.filter { it.contains("/ct.sym!/") }
            checkJdkRoots(lookups, environment.fastJarFileSystem)
            return lookups
        } finally {
            disposeRootDisposable(disposable)
        }
    }

    private fun compileAndCheckCtSymRoots(vararg extraArgs: String) {
        compileAndCollectJdkRootLookups(*extraArgs, checkJdkRoots = ::checkCtSymRoots)
    }

    /** Checks that the compilation reads the JRT modules without the VFS while FastJar is available, and through it when it is not. */
    private fun checkJrtRoots(lookups: List<String>, fastJarFileSystem: FastJarFileSystem?) {
        if (fastJarFileSystem == null) {
            assertTrue(lookups.any { it.startsWith("jrt://") }, "without FastJar, the JRT modules are asked for through the VFS")
        } else {
            assertEquals(emptyList<String>(), lookups, "with FastJar, the JDK roots are read without asking the VFS")
        }
    }

    /** Checks that the compilation reads the `ct.sym` roots through FastJar while it is available, and through the VFS when it is not. */
    private fun checkCtSymRoots(lookups: List<String>, fastJarFileSystem: FastJarFileSystem?) {
        if (fastJarFileSystem == null) {
            assertTrue(lookups.any { it.contains("/ct.sym!/") }, "without FastJar, the ct.sym roots are asked for through the VFS")
            return
        }
        assertEquals(emptyList<String>(), lookups, "with FastJar, the JDK roots are read without asking the VFS")
        val ctSymPath = ctSym.toPath()
        assertTrue(fastJarFileSystem.archives.cachedArchivePaths.contains(ctSymPath)) { "$ctSymPath is not read by the NIO entries" }
        assertFalse(fastJarFileSystem.hasHandler(ctSymPath)) { "a VFS handler was created for $ctSymPath" }
    }

    private class RecordingEnvironment(parentDisposable: Disposable) :
        KotlinCoreApplicationEnvironment(parentDisposable, unitTestMode = false) {
        override fun createJrtFileSystem(): VirtualFileSystem = RecordingFileSystem(CoreJrtFileSystem())

        override fun createJarFileSystem(): VirtualFileSystem = RecordingFileSystem(CoreJarFileSystem())
    }

    private class RecordingFileSystem(private val delegate: VirtualFileSystem) : DeprecatedVirtualFileSystem() {
        val lookups: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override fun getProtocol(): String = delegate.protocol

        override fun findFileByPath(path: String): VirtualFile? {
            lookups += "${delegate.protocol}://$path"
            return delegate.findFileByPath(path)
        }

        override fun refresh(asynchronous: Boolean) {}

        override fun refreshAndFindFileByPath(path: String): VirtualFile? = findFileByPath(path)
    }

    private val jdkHome: File
        get() = File(System.getProperty("java.home"))

    private val ctSym: File
        get() = File(jdkHome, "lib/ct.sym")

    private fun assertCtSymHasRelease(release: Int) {
        val code = release.toString(36).uppercase()
        val hasRelease = ctSym.isFile && ZipFile(ctSym).use { zip ->
            zip.entries().asSequence().map { it.name.substringBefore('/') }.any { "-" !in it && code in it }
        }
        assertTrue(hasRelease, "the ct.sym of the test JVM must have release $release")
    }
}
