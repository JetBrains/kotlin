/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.internal.testing.TCServiceMessagesTestExecutionSpec
import org.jetbrains.kotlin.gradle.targets.js.WASM_WASI_START_UNIT_TESTS_EXPORT
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.wasm.wasmtime.WasmtimeExec
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.test.assertIs

class WasmtimeArgsTest {

    @OptIn(ExperimentalWasmDsl::class)
    @Test
    fun checkAdditionalWasmtimeRunArgsAreAppended() {
        val project = buildProjectWithMPP {
            kotlin {
                wasmWasi {
                    wasmtime {
                        wasmtimeRunArgs.add("--dir=.")
                    }
                    binaries.executable()
                }
            }
        }.evaluate()

        val expected = listOf("--dir=.")
        assertEquals(expected, project.wasmtimeRunArgs(DEVELOPMENT_RUN_TASK))
        assertEquals(expected, project.wasmtimeRunArgs(PRODUCTION_RUN_TASK))
    }

    @OptIn(ExperimentalWasmDsl::class)
    @Test
    fun checkToolArgsArePassedToWasmtimeTestAndNodeJsArgsAreNot() {
        val project = buildProjectWithMPP {
            kotlin {
                wasmWasi {
                    wasmtime {
                        testTask {
                            it.toolArgs.add("-D")
                            it.toolArgs.add("logging=y")
                            // Node.js-specific arguments must not be passed to wasmtime
                            @Suppress("DEPRECATION")
                            it.nodeJsArgs.add("--max-old-space-size=4096")
                        }
                    }
                    binaries.executable()
                }
            }
        }.evaluate()

        val testTask = project.tasks.named(TEST_TASK, KotlinJsTest::class.java).get()
        testTask.inputFileProperty.set(project.layout.buildDirectory.file("test.wasm"))
        val spec = assertIs<TCServiceMessagesTestExecutionSpec>(testTask.buildTestExecutionSpec())

        assertEquals(
            listOf("-D", "logging=y", "--invoke", WASM_WASI_START_UNIT_TESTS_EXPORT),
            spec.processArgs.take(4),
        )
    }

    @OptIn(ExperimentalWasmDsl::class)
    private fun Project.wasmtimeRunArgs(taskName: String): List<String> =
        tasks.named(taskName, WasmtimeExec::class.java).get().wasmtimeArgs.get()

    private companion object {
        const val DEVELOPMENT_RUN_TASK = "wasmWasiWasmtimeDevelopmentRun"
        const val PRODUCTION_RUN_TASK = "wasmWasiWasmtimeProductionRun"
        const val TEST_TASK = "wasmWasiWasmtimeTest"
    }
}
