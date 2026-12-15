/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.wasm

import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCoreLibs
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInWasm
import org.junit.jupiter.api.DisplayName
import kotlin.test.assertEquals

/**
 * Wasm test runners start the test process twice: first a dry run with `--dryRun`, of which only the exit code is checked,
 * then the real run, whose output is reported.
 * If kotlin.test misreads its arguments, test bodies are also executed by the dry run, or a `--tests` filter is ignored.
 * Neither is visible in the test report, so every test body here prints a marker to stderr,
 * which reaches the build output from both processes.
 */
@MppGradlePluginTests
@DisplayName("Kotlin/Wasm tests are executed exactly once")
@MustRunOnChangesInGradle
class WasmTestsRunOnceIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
        get() = super.defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    // TODO KT-92241: install from MockNpmRegistry instead of the real npm registry. Needs its own Wasm tooling directory, because tooling installed under the shared kotlinUserHome is reused by other tests.
    @TestMetadata("base-kotlin-multiplatform-library")
    @DisplayName("wasmJs Node.js tests are executed exactly once")
    @GradleTest
    fun testWasmJsNode(gradleVersion: GradleVersion) {
        testTestsRunOnce(gradleVersion, ":wasmJsNodeTest")
    }

    @TestMetadata("base-kotlin-multiplatform-library")
    @DisplayName("wasmJs D8 tests are executed exactly once")
    @GradleTest
    @MustRunOnChangesInWasm
    fun testWasmJsD8(gradleVersion: GradleVersion) {
        testTestsRunOnce(gradleVersion, ":wasmJsD8Test")
    }

    @TestMetadata("base-kotlin-multiplatform-library")
    @DisplayName("wasmWasi Wasmtime tests are executed exactly once")
    @GradleTest
    @MustRunOnChangesInCoreLibs
    fun testWasmWasiWasmtime(gradleVersion: GradleVersion) {
        testTestsRunOnce(gradleVersion, ":wasmWasiWasmtimeTest")
    }

    private fun testTestsRunOnce(gradleVersion: GradleVersion, testTask: String) {
        project("base-kotlin-multiplatform-library", gradleVersion) {
            setupProject()

            build(testTask) {
                assertTasksExecuted(testTask)
                assertEquals(listOf("RunOnceTest.testOne", "RunOnceTest.testTwo"), executedTestBodies())
            }
            // Not a set, so that duplicated test cases are visible
            assertEquals(
                listOf("org.example.RunOnceTest#testOne", "org.example.RunOnceTest#testTwo"),
                readTestCases(testTask).map { it.id }.sorted(),
            )

            build(testTask, "--tests", "org.example.RunOnceTest.testOne") {
                assertTasksExecuted(testTask)
                assertEquals(listOf("RunOnceTest.testOne"), executedTestBodies())
            }
            assertEquals(listOf("org.example.RunOnceTest#testOne"), readTestCases(testTask).map { it.id })
        }
    }

    private fun BuildResult.executedTestBodies(): List<String> =
        testBodyMarkerRegex.findAll(output).map { it.groupValues[1] }.sorted().toList()

    @OptIn(ExperimentalWasmDsl::class)
    private fun TestProject.setupProject() {
        buildScriptInjection {
            kotlinMultiplatform.wasmJs {
                nodejs()
                d8()
            }
            kotlinMultiplatform.wasmWasi {
                wasmtime()
            }
            kotlinMultiplatform.sourceSets.getByName("commonTest").dependencies {
                implementation(kotlin("test"))
            }
        }

        kotlinSourcesDir("commonTest").source("org/example/RunOnceTest.kt") {
            """
            package org.example

            import kotlin.test.Test

            expect fun reportExecution(testName: String)

            class RunOnceTest {
                @Test
                fun testOne() {
                    reportExecution("RunOnceTest.testOne")
                }

                @Test
                fun testTwo() {
                    reportExecution("RunOnceTest.testTwo")
                }
            }
            """.trimIndent()
        }

        kotlinSourcesDir("wasmJsTest").source("org/example/reportExecution.kt") {
            """
            package org.example

            private fun consoleError(message: String): Unit = js("console.error(message)")

            actual fun reportExecution(testName: String) {
                consoleError("$TEST_BODY_MARKER" + testName)
            }
            """.trimIndent()
        }

        // printing to STDERR is necessary, because on dry run STDOUT is ignored
        kotlinSourcesDir("wasmWasiTest").source("org/example/reportExecution.kt") {
            """
            package org.example

            actual fun reportExecution(testName: String) {
                @Suppress("INVISIBLE_REFERENCE")
                printError("$TEST_BODY_MARKER" + testName)
                @Suppress("INVISIBLE_REFERENCE")
                printError("\r\n")
            }
            """.trimIndent()
        }
    }

    companion object {
        private const val TEST_BODY_MARKER = "TEST_BODY_EXECUTED: "
        private val testBodyMarkerRegex = Regex(TEST_BODY_MARKER + "([\\w.]+)")
    }
}
