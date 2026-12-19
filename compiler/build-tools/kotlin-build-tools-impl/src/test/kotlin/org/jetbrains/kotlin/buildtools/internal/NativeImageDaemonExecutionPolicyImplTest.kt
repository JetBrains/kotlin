/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.cli.common.isWindows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile

@OptIn(UseFromImplModuleRestricted::class)
class NativeImageDaemonExecutionPolicyImplTest {

    @Test
    @DisplayName("Modifying a deep copy of the native image daemon policy does not affect the original policy")
    fun testDeepCopyIndependence() {
        val policy = NativeImageDaemonExecutionPolicyImpl(Path("dist")).apply {
            maxHeapSize = "1g"
            jdkHome = Path("jdk-17")
            shutdownDelayMillis = 42
            daemonRunDirPath = Path("run")
            logsPath = Path("logs")
        }
        val copy = policy.deepCopy()

        copy.maxHeapSize = "2g"
        copy.jdkHome = Path("jdk-21")
        copy.shutdownDelayMillis = null
        copy.daemonRunDirPath = Path("another-run")
        copy.logsPath = Path("another-logs")

        assertEquals("1g", policy.maxHeapSize)
        assertEquals(Path("jdk-17"), policy.jdkHome)
        assertEquals(42L, policy.shutdownDelayMillis)
        assertEquals(Path("run"), policy.daemonRunDirPath)
        assertEquals(Path("logs"), policy.logsPath)
    }

    @Test
    @DisplayName("MAX_HEAP_SIZE rejects values higher than 31GB")
    fun testMaxHeapSizeUpToLimit() {
        val policy = NativeImageDaemonExecutionPolicyImpl(Path("dist"))

        listOf("31g", "31743m", "32505855k", "33285996543").forEach { heapSize ->
            policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE] = heapSize
            assertEquals(heapSize, policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE])
        }

        listOf("32g", "31745m", "32505857k", "33285996545").forEach { heapSize ->
            val exception = assertThrows<IllegalArgumentException> {
                policy[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE] = heapSize
            }
            assertEquals(
                "Invalid value for MAX_HEAP_SIZE: '$heapSize'. Native images can't have max heap size greater than 32GB, including" +
                        " the base image heap. Try setting a value up to 31g.",
                exception.message,
            )
        }
    }

    @Test
    @DisplayName("JDK home verification is skipped when JDK_HOME is not set")
    fun testVerifyJdkHomeNotSet() {
        assertNull(NativeImageDaemonExecutionPolicyImpl(Path("dist")).verifyJdkHome())
    }

    @Test
    @DisplayName("JDK home verification fails when the JDK home does not exist")
    fun testVerifyJdkHomeMissing(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("missing-jdk")
        assertEquals("JDK home directory not found at $jdkHome", policyWithJdkHome(jdkHome).verifyJdkHome())
    }

    @Test
    @DisplayName("JDK home verification fails when the JDK home is a file")
    fun testVerifyJdkHomeIsFile(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("jdk").createFile()
        assertEquals("JDK home directory not found at $jdkHome", policyWithJdkHome(jdkHome).verifyJdkHome())
    }

    @Test
    @DisplayName("JDK home verification fails when the Java executable is missing")
    fun testVerifyJdkHomeWithoutJavaExecutable(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("jdk").createDirectories()
        jdkHome.createFileWithParents("lib", "modules")
        assertEquals(
            "Invalid JDK home at $jdkHome: Java executable not found at ${jdkHome.resolve("bin").resolve(javaExecutableName)}",
            policyWithJdkHome(jdkHome).verifyJdkHome(),
        )
    }

    @Test
    @DisplayName("JDK home verification fails when the class library is missing")
    fun testVerifyJdkHomeWithoutClassLibrary(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("jdk").createDirectories()
        jdkHome.createFileWithParents("bin", javaExecutableName)
        assertEquals(
            "Invalid JDK home at $jdkHome: neither 'lib/modules' (JDK 9+) nor 'jre/lib/rt.jar' (JDK 8) found",
            policyWithJdkHome(jdkHome).verifyJdkHome(),
        )
    }

    @Test
    @DisplayName("JDK home verification accepts the JDK 9+ layout")
    fun testVerifyJdkHomeModularLayout(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("jdk").createDirectories()
        jdkHome.createFileWithParents("bin", javaExecutableName)
        jdkHome.createFileWithParents("lib", "modules")
        assertNull(policyWithJdkHome(jdkHome).verifyJdkHome())
    }

    @Test
    @DisplayName("JDK home verification accepts the JDK 8 layout")
    fun testVerifyJdkHomeJdk8Layout(@TempDir tempDir: Path) {
        val jdkHome = tempDir.resolve("jdk").createDirectories()
        jdkHome.createFileWithParents("bin", javaExecutableName)
        jdkHome.createFileWithParents("jre", "lib", "rt.jar")
        assertNull(policyWithJdkHome(jdkHome).verifyJdkHome())
    }

    @Test
    @DisplayName("JDK home verification accepts the JDK running the test")
    fun testVerifyJdkHomeCurrentJdk() {
        assertNull(policyWithJdkHome(Path(System.getProperty("java.home"))).verifyJdkHome())
    }

    private val javaExecutableName = if (isWindows) "java.exe" else "java"

    private fun policyWithJdkHome(jdkHome: Path) =
        NativeImageDaemonExecutionPolicyImpl(Path("dist")).apply { this.jdkHome = jdkHome }

    private fun Path.createFileWithParents(vararg segments: String): Path =
        segments.fold(this) { path, segment -> path.resolve(segment) }.apply {
            parent.createDirectories()
            createFile()
        }
}
