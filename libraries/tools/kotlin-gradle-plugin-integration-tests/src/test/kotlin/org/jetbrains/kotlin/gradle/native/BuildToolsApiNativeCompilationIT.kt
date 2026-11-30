/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.api.logging.LogLevel
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.compilerRunner.asFinishLogMessage
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.uklibs.applyMultiplatform
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.absolutePathString
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@DisplayName("Kotlin/Native klib compilation via the Build Tools API")
@NativeGradlePluginTests
@MustRunOnChangesInGradle
@MustRunOnChangesInBuildToolsApi
class BuildToolsApiNativeCompilationIT : KGPBaseTest() {
    override val defaultBuildOptions = super.defaultBuildOptions.copy(runViaBuildToolsApi = true)

    @DisplayName("Platform and shared native metadata klibs are compiled in-process even if the daemon strategy is requested")
    @TestMetadata("k2-native-intermediate-metadata")
    @GradleTest
    fun testPlatformAndMetadataKlibs(gradleVersion: GradleVersion) {
        nativeProject(
            "k2-native-intermediate-metadata",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(compilerExecutionStrategy = KotlinCompilerExecutionStrategy.DAEMON),
        ) {
            val tasks = listOf(":compileNativeMainKotlinMetadata", ":compileKotlinLinuxX64")
            build(*tasks.toTypedArray()) {
                assertTasksExecuted(tasks)
                tasks.forEach { assertCompiledViaBuildToolsApi(it) }
            }
            build(*tasks.toTypedArray()) {
                assertTasksUpToDate(tasks)
            }
        }
    }

    @DisplayName("The native tool runner is used if the Build Tools API is disabled")
    @TestMetadata("native-kotlin-options")
    @GradleTest
    fun testDisabled(gradleVersion: GradleVersion) {
        nativeProject("native-kotlin-options", gradleVersion, buildOptions = defaultBuildOptions.copy(runViaBuildToolsApi = false)) {
            build(":compileKotlinHost") {
                assertTasksExecuted(":compileKotlinHost")
                assertOutputContains("Run in-process tool \"konanc\"")
            }
        }
    }

    @DisplayName("The Build Tools API is used by default")
    @TestMetadata("native-kotlin-options")
    @GradleTest
    fun testEnabledByDefault(gradleVersion: GradleVersion) {
        nativeProject("native-kotlin-options", gradleVersion, buildOptions = defaultBuildOptions.copy(runViaBuildToolsApi = null)) {
            build(":compileKotlinHost") {
                assertTasksExecuted(":compileKotlinHost")
                assertCompiledViaBuildToolsApi(":compileKotlinHost")
            }
        }
    }

    @DisplayName("Compiled klibs can be used by test compilation, and linked into a binary")
    @TestMetadata("native-incremental-simple")
    @GradleTest
    fun testFriendModulesAndLinking(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-simple", gradleVersion) {
            projectPath.resolve("src/hostMain/kotlin/internal.kt").writeText("internal fun internalFunction() = 42")
            projectPath.resolve("src/hostTest/kotlin").createDirectories().resolve("test.kt")
                .writeText("fun useInternal() = internalFunction()")
            build(":compileTestKotlinHost", ":linkDebugExecutableHost") {
                assertTasksExecuted(":compileKotlinHost", ":compileTestKotlinHost", ":linkDebugExecutableHost")
                assertCompiledViaBuildToolsApi(":compileTestKotlinHost")
            }
        }
    }

    @DisplayName("Compiler plugins are applied")
    @TestMetadata("compilerPlugins/pluginUsesJdkClass")
    @GradleTest
    fun testCompilerPlugin(gradleVersion: GradleVersion) {
        nativeProject("compilerPlugins/pluginUsesJdkClass", gradleVersion) {
            build(":library:compileKotlinLinuxX64") {
                assertTasksExecuted(":library:compileKotlinLinuxX64")
                assertCompiledViaBuildToolsApi(":library:compileKotlinLinuxX64")
            }
        }
    }

    @DisplayName("Absolute paths passed as values of free compiler arguments aren't considered as sources")
    @TestMetadata("native-kotlin-options")
    @GradleTest
    fun testAbsolutePathsInFreeCompilerArgs(gradleVersion: GradleVersion) {
        nativeProject("native-kotlin-options", gradleVersion) {
            val binary = projectPath.resolve("libfoo.a").also { it.writeBytes(byteArrayOf(1, 2, 3)) }.absolutePathString()
            buildScriptInjection {
                project.applyMultiplatform {
                    compilerOptions.freeCompilerArgs.addAll("-include-binary", binary)
                }
            }
            build(":compileKotlinHost") {
                assertTasksExecuted(":compileKotlinHost")
                extractNativeTasksCommandLineArgumentsFromOutput(":compileKotlinHost") {
                    assertCommandLineArgumentsContainSequentially("-include-binary", binary)
                    assertEquals(1, args.count { it == binary }, "$binary must be passed only as an option value: $args")
                }
            }
        }
    }

    @DisplayName("Compilation errors are reported")
    @TestMetadata("native-kotlin-options")
    @GradleTest
    fun testCompilationError(gradleVersion: GradleVersion) {
        nativeProject("native-kotlin-options", gradleVersion) {
            projectPath.resolve("src/hostMain/kotlin/main.kt").appendText("\nfun broken(): Int = \"\"")
            buildAndFail(":compileKotlinHost") {
                assertTasksFailed(":compileKotlinHost")
                // With `--warning-mode=all`, errors are printed by Gradle itself since Gradle 9.3, so the location format depends on its version
                assertOutputContains("Return type mismatch in function 'broken': expected 'Int', actual 'String'.")
                assertOutputContains("src/hostMain/kotlin/main.kt:")
            }
        }
    }

    @DisplayName("Configuration cache is reused")
    @TestMetadata("native-kotlin-options")
    @GradleTest
    fun testConfigurationCache(gradleVersion: GradleVersion) {
        nativeProject("native-kotlin-options", gradleVersion, buildOptions = defaultBuildOptions.withConfigurationCache) {
            build(":compileKotlinHost") {
                assertConfigurationCacheStored()
            }
            build(":compileKotlinHost", "--rerun") {
                assertTasksExecuted(":compileKotlinHost")
            }
            projectPath.resolve("src/hostMain/kotlin/main.kt").appendText("\nfun added() = 1")
            build(":compileKotlinHost", "--rerun") {
                assertConfigurationCacheReused()
                assertTasksExecuted(":compileKotlinHost")
                assertCompiledViaBuildToolsApi(":compileKotlinHost")
            }
        }
    }

    private fun BuildResult.assertCompiledViaBuildToolsApi(taskPath: String) {
        val taskOutput = getOutputForTask(taskPath, LogLevel.INFO)
        assertTrue(
            taskOutput.lineSequence().any { it.trim().endsWith(KotlinCompilerExecutionStrategy.IN_PROCESS.asFinishLogMessage) },
            "$taskPath must be executed in-process via the Build Tools API, actual output:\n$taskOutput"
        )
    }
}
