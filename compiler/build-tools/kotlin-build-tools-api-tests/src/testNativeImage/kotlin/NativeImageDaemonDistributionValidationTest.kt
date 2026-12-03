/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.writeText

@DisplayName("Validation of the native image distribution used by the native image daemon execution policy")
class NativeImageDaemonDistributionValidationTest : BaseCompilationTest() {

    @Test
    @DisplayName("Fails when the native image distribution has a different compiler version")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDistributionVersionMismatch(@TempDir distPath: Path) {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        createFakeDistribution(distPath)
        distPath.resolve("compiler.version").writeText("1.0.0")

        val expectedMessage = "has version 1.0.0, but the expected version is ${kotlinToolchains.getCompilerVersion()}"
        runSingleShotNativeImageDaemonTest(kotlinToolchains, distPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                module("basic-multimodule-project/module-1").compileAndThrow { thrown ->
                    val messages = generateSequence(thrown) { it.cause }.mapNotNull { it.message }.toList()
                    assertTrue(messages.any { expectedMessage in it }) {
                        "Expected an exception with message containing '${expectedMessage}', got: $messages"
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("Fails when the native image distribution has no compiler version file")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testDistributionVersionFileMissing(@TempDir distPath: Path) {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        createFakeDistribution(distPath)

        runSingleShotNativeImageDaemonTest(kotlinToolchains, distPath) { daemonPolicy, _ ->
            jvmProject(kotlinToolchains to daemonPolicy) {
                module("basic-multimodule-project/module-1").compileAndThrow { thrown ->
                    val messages = generateSequence(thrown) { it.cause }.mapNotNull { it.message }.toList()
                    assertTrue(messages.any { "Native image distribution version file not found" in it }) {
                        "Expected an exception with message containing '${"Native image distribution version file not found"}', got: $messages"
                    }
                }
            }
        }
    }

    private fun createFakeDistribution(distPath: Path) {
        val binDir = distPath.resolve("bin").createDirectories()
        binDir.resolve("kotlin-daemon-native-image").createFile()
        binDir.resolve("kotlin-daemon-native-image.exe").createFile()
    }

}
