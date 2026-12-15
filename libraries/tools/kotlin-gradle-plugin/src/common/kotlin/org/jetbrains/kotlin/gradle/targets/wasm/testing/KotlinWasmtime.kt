/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.wasm.testing

import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.internal.testing.TCServiceMessagesClientSettings
import org.jetbrains.kotlin.gradle.internal.testing.TCServiceMessagesTestExecutionSpec
import org.jetbrains.kotlin.gradle.targets.js.RequiredKotlinJsDependency
import org.jetbrains.kotlin.gradle.targets.js.WASM_WASI_START_UNIT_TESTS_EXPORT
import org.jetbrains.kotlin.gradle.targets.js.internal.parseNodeJsStackTraceAsJvm
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTestFramework
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinTestRunnerCliArgs
import org.jetbrains.kotlin.gradle.targets.wasm.wasmtime.WasmtimePlugin
import org.jetbrains.kotlin.gradle.targets.wasm.wasmtimeInvokeArgs
import org.jetbrains.kotlin.gradle.utils.getFile
import org.jetbrains.kotlin.gradle.utils.processes.ProcessLaunchOptions

@ExperimentalWasmDsl
internal class KotlinWasmtime(
    kotlinJsTest: KotlinJsTest,
) : KotlinJsTestFramework {
    override val settingsState: String = "KotlinWasmtime"

    private val testPath = kotlinJsTest.path

    @Transient
    override val compilation: KotlinJsIrCompilation = kotlinJsTest.compilation

    private val projectLayout = kotlinJsTest.project.layout
    private val wasmtime = WasmtimePlugin.applyWithEnvSpec(kotlinJsTest.project)

    override val workingDir: Provider<Directory> =
        projectLayout.dir(kotlinJsTest.inputFileProperty.asFile.map { it.parentFile })

    override val executable: Provider<String> = wasmtime.executable

    override fun createTestExecutionSpec(
        task: KotlinJsTest,
        launchOpts: ProcessLaunchOptions,
        nodeJsArgs: MutableList<String>,
        debug: Boolean,
    ): TCServiceMessagesTestExecutionSpec {
        val compiledFile = task.inputFileProperty.getFile()

        val clientSettings = TCServiceMessagesClientSettings(
            task.name,
            testNameSuffix = task.targetName,
            prependSuiteName = true,
            stackTraceParser = ::parseNodeJsStackTraceAsJvm,
            ignoreOutOfRootNodes = true,
        )

        val cliArgs = KotlinTestRunnerCliArgs(
            include = task.includePatterns,
            exclude = task.excludePatterns,
        )

        val args = mutableListOf<String>().apply {
            addAll(internalWasmtimeArgs(task))
            addAll(wasmtimeInvokeArgs(WASM_WASI_START_UNIT_TESTS_CALL))
            add(compiledFile.absolutePath)
            addAll(cliArgs.toList())
        }

        launchOpts.workingDir.set(compiledFile.parentFile)

        return TCServiceMessagesTestExecutionSpec(
            processLaunchOptions = launchOpts,
            processArgs = args,
            checkExitCode = false,
            clientSettings = clientSettings,
            dryRunArgs = args + "--dryRun",
        )
    }

    override val requiredNpmDependencies: Set<RequiredKotlinJsDependency> = emptySet()

    @Deprecated("No longer used. Scheduled for removal in Kotlin 2.7.")
    override fun getPath(): String = "$testPath:kotlinTestFrameworkStub"

    /**
     * KT-90272: ad-hoc way to pass arguments to `wasmtime` until there is a proper DSL (KT-92775):
     * `task.inputs.property("kotlin.internal.wasmtime.cliArgs", listOf("--dir", "path"))`.
     *
     * `nodeJsArgs` are deliberately not passed to `wasmtime`: builds may configure Node.js-only options for all [KotlinJsTest] tasks.
     */
    private fun internalWasmtimeArgs(task: KotlinJsTest): List<String> {
        val wasmtimeArgs = task.inputs.properties[WASMTIME_CLI_ARGS_INPUT_PROPERTY] ?: return emptyList()
        require(wasmtimeArgs is Iterable<*>) {
            "Input property '$WASMTIME_CLI_ARGS_INPUT_PROPERTY' of task '${task.path}' must be a list of strings, " +
                    "but it is '${wasmtimeArgs::class.java.name}'"
        }
        return wasmtimeArgs.map { it.toString() }
    }

    companion object {
        const val WASMTIME_CLI_ARGS_INPUT_PROPERTY = "kotlin.internal.wasmtime.cliArgs"
        const val WASM_WASI_START_UNIT_TESTS_CALL = "$WASM_WASI_START_UNIT_TESTS_EXPORT()"
    }
}
