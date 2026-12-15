/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.wasm.testing.KotlinWasmtime
import org.jetbrains.kotlin.gradle.targets.wasm.testing.KotlinWasmtime.Companion.WASMTIME_CLI_ARGS_INPUT_PROPERTY
import org.jetbrains.kotlin.gradle.targets.wasm.testing.KotlinWasmtime.Companion.WASM_WASI_START_UNIT_TESTS_CALL
import org.jetbrains.kotlin.gradle.targets.wasm.wasmtime.WasmtimeExec
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.utils.processes.ProcessLaunchOptions.Companion.processLaunchOptions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

@OptIn(ExperimentalWasmDsl::class)
class WasmtimeArgsTest {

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

    @Test
    fun checkInternalCliArgsArePassedToWasmtimeTestAndNodeJsArgsAreNot() {
        val processArgs = wasmtimeTestProcessArgs(
            internalCliArgs = listOf("--dir", "foo"),
            // Node.js-specific arguments must not be passed to wasmtime
            nodeJsArgs = mutableListOf("--max-old-space-size=4096"),
        )

        assertEquals(
            listOf("--dir", "foo", "--invoke", WASM_WASI_START_UNIT_TESTS_CALL),
            processArgs.take(4),
        )
        assertEquals(emptyList<String>(), processArgs.filter { it.startsWith("--max-old-space-size") })
    }

    @Test
    fun checkWasmtimeTestHasNoExtraArgsByDefault() {
        assertEquals(
            listOf("--invoke", WASM_WASI_START_UNIT_TESTS_CALL),
            wasmtimeTestProcessArgs(internalCliArgs = null).take(2),
        )
    }

    @Test
    fun checkInternalCliArgsOfWrongTypeAreRejected() {
        assertFailsWith<IllegalArgumentException> {
            wasmtimeTestProcessArgs(internalCliArgs = "--dir=foo")
        }
    }

    private fun wasmtimeTestProcessArgs(
        internalCliArgs: Any?,
        nodeJsArgs: MutableList<String> = mutableListOf(),
    ): List<String> {
        val project = buildProjectWithMPP {
            kotlin {
                wasmWasi {
                    wasmtime {
                        testTask {
                            if (internalCliArgs != null) {
                                it.inputs.property(WASMTIME_CLI_ARGS_INPUT_PROPERTY, internalCliArgs)
                            }
                        }
                    }
                    binaries.executable()
                }
            }
        }.evaluate()

        val testTask = project.tasks.named(TEST_TASK, KotlinJsTest::class.java).get()
        testTask.inputFileProperty.set(project.layout.buildDirectory.file("test.wasm"))

        return assertIs<KotlinWasmtime>(testTask.testFramework).createTestExecutionSpec(
            task = testTask,
            launchOpts = project.objects.processLaunchOptions(),
            nodeJsArgs = nodeJsArgs,
            debug = false,
        ).processArgs
    }

    private fun Project.wasmtimeRunArgs(taskName: String): List<String> =
        tasks.named(taskName, WasmtimeExec::class.java).get().wasmtimeArgs.get()

    private companion object {
        const val DEVELOPMENT_RUN_TASK = "wasmWasiWasmtimeDevelopmentRun"
        const val PRODUCTION_RUN_TASK = "wasmWasiWasmtimeProductionRun"
        const val TEST_TASK = "wasmWasiWasmtimeTest"
    }
}
