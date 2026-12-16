/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.UnsupportedToolchainException
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinWasmStdlibKlibLocation
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Path

class WasmProject(
    kotlinToolchain: KotlinToolchains,
    defaultStrategyConfig: ExecutionPolicy,
    projectDirectory: Path,
    val icMode: KlibIcMode = KlibIcMode.HISTORY,
) : AbstractProject<WasmKlibCompilationOperation, WasmKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder>(
    kotlinToolchain,
    defaultStrategyConfig,
    projectDirectory,
) {
    private val registeredModules = mutableSetOf<WasmModule>()

    override fun module(
        moduleName: String,
        dependencies: List<Dependency>,
        snapshotConfig: SnapshotConfig,
        stdlibClasspath: List<Path>?,
        compileJavaSources: Boolean,
        moduleCompilationConfigAction: (WasmKlibCompilationOperation.Builder) -> Unit,
    ): WasmModule {
        require(!compileJavaSources) { "Compiling Java sources is not supported for Kotlin/Wasm modules" }
        val moduleDirectory = projectDirectory.resolve(moduleName)
        val sanitizedModuleName = moduleName.replace(invalidModuleNameCharactersRegex, "_")
        val module = WasmModule(
            kotlinToolchain = kotlinToolchain,
            buildSession = kotlinBuild,
            project = this,
            moduleName = sanitizedModuleName,
            moduleDirectory = moduleDirectory,
            dependencies = dependencies,
            defaultStrategyConfig = defaultStrategyConfig,
            moduleCompilationConfigAction = moduleCompilationConfigAction,
            stdlibKlibLocation = stdlibClasspath ?: listOf(
                currentKotlinWasmStdlibKlibLocation
            ),
            registeredModules = registeredModules,
            icMode = icMode,
            snapshotConfig = snapshotConfig,
        )
        registeredModules.add(module)
        initModule(module, moduleName)
        return module
    }
}

fun BaseCompilationTest.wasmProject(
    kotlinToolchain: KotlinToolchains,
    strategyConfig: ExecutionPolicy,
    icMode: KlibIcMode = KlibIcMode.HISTORY,
    action: WasmProject.() -> Unit,
) {
    kotlinToolchain.assumeWasmIsSupported()
    WasmProject(kotlinToolchain, strategyConfig, getWorkingDirectoryForPolicy(strategyConfig), icMode).use { project ->
        project.action()
    }
}

fun BaseCompilationTest.wasmProject(
    executionStrategy: CompilerExecutionStrategyConfiguration,
    icMode: KlibIcMode = KlibIcMode.HISTORY,
    action: WasmProject.() -> Unit,
) {
    wasmProject(executionStrategy.first, executionStrategy.second, icMode, action)
}

fun KotlinToolchains.assumeWasmIsSupported() {
    try {
        wasm
    } catch (_: UnsupportedToolchainException) {
        assumeTrue(false) { "Kotlin/Wasm is not supported on this version" }
    }
}
