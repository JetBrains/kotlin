/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon

import org.jetbrains.kotlin.daemon.common.CompilerId
import org.jetbrains.kotlin.daemon.common.JavaLanguageVersion
import org.jetbrains.kotlin.daemon.common.makeRunFileDigest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path

class MakeRunFileDigestTest {
    @TempDir
    lateinit var tempDir: Path

    private val classpath
        get() = listOf("/a/kotlin-compiler.jar").map { Path(it) }

    private fun createJdkHome(name: String): String = Files.createDirectories(tempDir.resolve(name)).toString()

    @Test
    @DisplayName("same inputs produce the same digest")
    fun sameInputsProduceSameDigest() {
        assertEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), classpath),
            makeRunFileDigest(JavaLanguageVersion.of(17), classpath)
        )
    }

    @Test
    @DisplayName("different JVM versions produce different digests")
    fun differentJvmVersionsProduceDifferentDigests() {
        assertNotEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), classpath),
            makeRunFileDigest(JavaLanguageVersion.of(21), classpath)
        )
    }

    @Test
    @DisplayName("equivalent JDK homes produce the same native image digest")
    fun equivalentJdkHomesProduceTheSameNativeImageDigest() {
        val jdkHome = Files.createDirectories(tempDir.resolve("jdk"))
        val sameJdkHome = jdkHome.resolve("..").resolve(jdkHome.fileName)
        val executable = File("/dist-a/kotlin-daemon-native-image")

        assertEquals(
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(executable, "2.5.20", jdkHome.toString()),
            ),
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(executable, "2.5.20", sameJdkHome.toString()),
            ),
        )
    }

    @Test
    @DisplayName("different classpaths produce different digests")
    fun differentClasspathsProduceDifferentDigests() {
        val other = listOf("/b/kotlin-compiler.jar").map { Path(it) }
        assertNotEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), classpath),
            makeRunFileDigest(JavaLanguageVersion.of(17), other)
        )
    }

    @Test
    @DisplayName("native image digest includes the executable and the compiler version")
    fun nativeImageDigestIncludesExecutableAndCompilerVersion() {
        val jdkHome = createJdkHome("jdk")
        assertNotEquals(
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-a/kotlin-daemon-native-image"), "2.5.20", jdkHome),
            ),
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-a/kotlin-daemon-native-image"), "2.5.30", jdkHome),
            )
        )
        assertNotEquals(
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-a/kotlin-daemon-native-image"), "2.5.20", jdkHome),
            ),
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-b/kotlin-daemon-native-image"), "2.5.20", jdkHome),
            )
        )
        assertEquals(
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-a/kotlin-daemon-native-image"), "2.5.20", jdkHome),
            ),
            makeRunFileDigest(
                JavaLanguageVersion.of(17),
                CompilerId.makeNativeImageCompilerId(File("/dist-a/kotlin-daemon-native-image"), "2.5.20", jdkHome),
            )
        )
    }

    @Test
    @DisplayName("native image digest includes the JDK home")
    fun nativeImageDigestIncludesJdkHome() {
        val jdk17Home = createJdkHome("jdk-17")
        val jdk21Home = createJdkHome("jdk-21")
        val executable = File("/dist-a/kotlin-daemon-native-image")
        assertNotEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), CompilerId.makeNativeImageCompilerId(executable, "2.5.20", jdk17Home)),
            makeRunFileDigest(JavaLanguageVersion.of(17), CompilerId.makeNativeImageCompilerId(executable, "2.5.20", jdk21Home)),
        )
        assertEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), CompilerId.makeNativeImageCompilerId(executable, "2.5.20", jdk21Home)),
            makeRunFileDigest(JavaLanguageVersion.of(17), CompilerId.makeNativeImageCompilerId(executable, "2.5.20", jdk21Home)),
        )
    }

    @Test
    @DisplayName("classpath is normalised: duplicates and ordering do not affect the digest")
    fun classpathIsNormalisedBeforeDigesting() {
        val withDuplicatesAndDifferentOrder = listOf(
            "/a/kotlin-compiler.jar",
            "/a/kotlin-compiler.jar",
            "/b/scripting.jar",
        ).map { Path(it) }
        val canonical = listOf("/b/scripting.jar", "/a/kotlin-compiler.jar").map { Path(it) }
        assertEquals(
            makeRunFileDigest(JavaLanguageVersion.of(17), canonical),
            makeRunFileDigest(JavaLanguageVersion.of(17), withDuplicatesAndDifferentOrder)
        )
    }
}
