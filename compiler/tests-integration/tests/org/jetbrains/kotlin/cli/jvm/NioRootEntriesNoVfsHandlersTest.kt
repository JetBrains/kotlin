/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.test.CompilerTestUtil
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.jar.Manifest
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * With NIO root entries, the jars of the classpath and of the explicit module path are read through the archive cache of FastJar,
 * and the compilation creates no VFS handler for them.
 */
@OptIn(CoreEnvironmentDeprecation::class)
class NioRootEntriesNoVfsHandlersTest {
    @TempDir
    lateinit var tempDir: Path

    private val disposable = Disposer.newDisposable()

    @BeforeEach
    fun keepApplicationEnvironmentAlive() {
        KotlinCoreEnvironment.create(disposable, KotlinTestUtils.newConfiguration().apply { put(JVMConfigurationKeys.NO_JDK, true) })
        checkNotNull(KotlinCoreApplicationEnvironment.instance).idleCleanup()
    }

    @AfterEach
    fun disposeApplicationEnvironment() {
        disposeRootDisposable(disposable)
    }

    private fun javaJar(name: String, className: String, manifest: Manifest? = null, withModuleInfo: String? = null): Path {
        val src = tempDir.resolve("$name-src").createDirectories()
        val out = tempDir.resolve("$name-out").createDirectories()
        val sources = mutableListOf<String>()
        val source = src.resolve("$name/$className.java").apply { parent.createDirectories() }
        source.writeText("package $name;\n\npublic class $className {\n    public static int answer() { return 1; }\n}\n")
        sources += source.toString()
        if (withModuleInfo != null) {
            val moduleInfo = src.resolve("module-info.java")
            moduleInfo.writeText(withModuleInfo)
            sources += moduleInfo.toString()
        }
        javac("--release", "11", "-d", out.toString(), *sources.toTypedArray())
        return zipDir(out, tempDir.resolve("$name.jar"), manifest)
    }

    private fun compile(name: String, sources: List<Path>, vararg extraArgs: String, useNioIndex: Boolean = true) {
        val nioIndexArg = if (useNioIndex) "-Xuse-nio-jvm-dependencies-index" else "-Xuse-nio-jvm-dependencies-index=false"
        val args = sources.map { it.toString() } +
                listOf("-d", tempDir.resolve(name).toString(), "-Xjava-direct", nioIndexArg) + extraArgs
        val [output, exitCode] = CompilerTestUtil.executeCompiler(K2JVMCompiler(), args)
        assertEquals(ExitCode.OK, exitCode) { output }
    }

    /** The FastJar file system of the application environment, whose archives and handlers the tests observe. */
    private fun assumeFastJarFileSystem(): FastJarFileSystem {
        val fastJarFileSystem = checkNotNull(KotlinCoreApplicationEnvironment.instance).fastJarFileSystem
        assumeTrue(fastJarFileSystem != null, "FastJar is not available on this JVM")
        return checkNotNull(fastJarFileSystem)
    }

    private fun assertReadOnlyByNio(vararg jars: Path) {
        val fastJarFileSystem = assumeFastJarFileSystem()
        for (jar in jars) {
            assertTrue(fastJarFileSystem.archives.cachedArchivePaths.contains(jar)) { "$jar is not read by the NIO entries" }
            assertFalse(fastJarFileSystem.hasHandler(jar)) { "a VFS handler was created for $jar" }
        }
    }

    @Test
    fun classpathJarsAreReadWithoutVfsHandlers() {
        val classpathJar = javaJar("cp", "Cp")
        val second = javaJar("cp2", "Cp2")
        val main = tempDir.resolve("main.kt")
        main.writeText("fun compute(): Int = cp.Cp.answer() + cp2.Cp2.answer()\n")

        compile("classpath", listOf(main), "-cp", listOf(classpathJar, second).joinToString(File.pathSeparator))
        assertReadOnlyByNio(classpathJar, second)
    }

    @Test
    fun vfsEntriesCreateVfsHandlersForClasspathJars() {
        val fastJarFileSystem = assumeFastJarFileSystem()
        val classpathJar = javaJar("cp", "Cp")
        val main = tempDir.resolve("main.kt")
        main.writeText("fun compute(): Int = cp.Cp.answer()\n")

        compile("classpath-vfs", listOf(main), "-cp", classpathJar.toString(), useNioIndex = false)
        assertTrue(fastJarFileSystem.hasHandler(classpathJar)) {
            "with VFS entries a handler is created for $classpathJar, so the no-handler check can fail"
        }
    }

    @Test
    fun modulePathJarsAreReadWithoutVfsHandlers() {
        assumeJdk11OrNewer()

        val named = javaJar("named", "Named", withModuleInfo = "module named {\n    exports named;\n}\n")
        val automatic = javaJar(
            "automatic",
            "Automatic",
            manifest = Manifest().apply {
                mainAttributes.putValue("Manifest-Version", "1.0")
                mainAttributes.putValue("Automatic-Module-Name", "auto.lib")
            },
        )
        val moduleInfo = tempDir.resolve("app/module-info.java").apply { parent.createDirectories() }
        moduleInfo.writeText("module app {\n    requires kotlin.stdlib;\n    requires named;\n    requires auto.lib;\n}\n")
        val main = tempDir.resolve("app/main.kt")
        main.writeText("package app\n\nfun compute(): Int = named.Named.answer() + automatic.Automatic.answer()\n")

        compile("modules", listOf(moduleInfo, main), "-Xmodule-path=$named${File.pathSeparator}$automatic")
        assertReadOnlyByNio(named, automatic)
    }
}
