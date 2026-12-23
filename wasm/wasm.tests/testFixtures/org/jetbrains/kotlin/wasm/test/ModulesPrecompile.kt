/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.wasm.test

import org.jetbrains.kotlin.backend.common.phaser.then
import org.jetbrains.kotlin.backend.wasm.WasmCompilerResult
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArgumentsConfigurator
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.toLanguageVersionSettings
import org.jetbrains.kotlin.cli.common.testEnvironment
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.executePhaseIsolatedWithActions
import org.jetbrains.kotlin.cli.pipeline.web.wasm.*
import org.jetbrains.kotlin.codegen.forTestCompile.TestCompilePaths.KOTLIN_WASM_JS_KOTLIN_TEST_KLIB_PATH
import org.jetbrains.kotlin.codegen.forTestCompile.TestCompilePaths.KOTLIN_WASM_JS_STDLIB_KLIB_PATH
import org.jetbrains.kotlin.config.AnalysisFlags.allowFullyQualifiedNameInKClass
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.js.config.*
import org.jetbrains.kotlin.platform.wasm.WasmTarget
import org.jetbrains.kotlin.test.DebugMode
import org.jetbrains.kotlin.test.testInfraError
import org.jetbrains.kotlin.wasm.config.*
import org.jetbrains.kotlin.wasm.test.handlers.writeTo
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private val outputDir: File
    get() = File(System.getProperty("kotlin.wasm.test.root.out.dir") ?: testInfraError("Please set output dir path"))
private val stdlibPath =
    File(System.getProperty(KOTLIN_WASM_JS_STDLIB_KLIB_PATH) ?: testInfraError("Please set stdlib path")).canonicalPath
private val kotlinTestPath =
    File(System.getProperty(KOTLIN_WASM_JS_KOTLIN_TEST_KLIB_PATH) ?: testInfraError("Please set kotlin-test path")).canonicalPath

const val precompiledStdlibOutputName: String = "kotlin-kotlin-stdlib"
const val precompiledKotlinTestOutputName: String = "kotlin-kotlin-test"

internal enum class PrecompileSetup(
    val debugFriendly: Boolean,
    val newExceptionProposal: Boolean,
    val wasmCoroutinesStackSwitching: Boolean,
    val stdlibOutputDir: File,
    val kotlinTestOutputDir: File,
) {
    REGULAR(
        debugFriendly = false,
        newExceptionProposal = false,
        wasmCoroutinesStackSwitching = false,
        File(outputDir, "out/precompile/$precompiledStdlibOutputName"),
        File(outputDir, "out/precompile/$precompiledKotlinTestOutputName")
    ),
    NEW_EXCEPTION_PROPOSAL(
        debugFriendly = false,
        newExceptionProposal = true,
        wasmCoroutinesStackSwitching = false,
        File(outputDir, "out/precompile_new_exception/$precompiledStdlibOutputName"),
        File(outputDir, "out/precompile_new_exception/$precompiledKotlinTestOutputName")
    ),
    STACK_SWITCHING_PROPOSAL(
        debugFriendly = false,
        newExceptionProposal = false,
        wasmCoroutinesStackSwitching = true,
        File(outputDir, "out/precompile_stack_switching/$precompiledStdlibOutputName"),
        File(outputDir, "out/precompile_stack_switching/$precompiledKotlinTestOutputName")
    ),
    DEBUG_FRIENDLY(
        debugFriendly = true,
        newExceptionProposal = false,
        wasmCoroutinesStackSwitching = false,
        stdlibOutputDir = File(outputDir, "out/precompile_debug_friendly/$precompiledStdlibOutputName"),
        kotlinTestOutputDir = File(outputDir, "out/precompile_debug_friendly/$precompiledKotlinTestOutputName")
    ),
}

internal fun precompileWasmModules(setup: PrecompileSetup) {
    val debugMode = DebugMode.fromSystemProperty("kotlin.wasm.debugMode")
    val configuration = createPrecompileConfiguration(setup, debugMode)

    compileWasmModule(
        configuration,
        includes = stdlibPath,
        libraries = listOf(stdlibPath),
        outputName = precompiledStdlibOutputName,
        outputDir = setup.stdlibOutputDir,
    ).writeTo(setup.stdlibOutputDir, precompiledStdlibOutputName, debugMode)

    val relativeStdlibPath = setup.stdlibOutputDir.relativeTo(setup.kotlinTestOutputDir).path.replace('\\', '/')
    val rawResolutionMap = "<kotlin>:$relativeStdlibPath/$precompiledStdlibOutputName"
    configuration.wasmDependencyResolutionMap = rawResolutionMap

    compileWasmModule(
        configuration,
        includes = kotlinTestPath,
        libraries = listOf(stdlibPath, kotlinTestPath),
        outputName = precompiledKotlinTestOutputName,
        outputDir = setup.kotlinTestOutputDir,
    ).writeTo(setup.kotlinTestOutputDir, precompiledKotlinTestOutputName, debugMode)
}

private class PrecompiledAuxiliaryModule(val klib: File, val initFile: File)

private val precompiledAuxiliaryModules = ConcurrentHashMap<Pair<PrecompileSetup, String>, PrecompiledAuxiliaryModule>()

/**
 * Compiles [klib], an auxiliary KLIB named after its module, into a Wasm module of its own, once per [setup],
 * and returns the module's `.mjs` file. A single-module test imports it the way it imports the standard library.
 */
internal fun precompileAuxiliaryWasmModule(setup: PrecompileSetup, klib: File): File {
    val moduleName = klib.nameWithoutExtension

    val precompiledModule = precompiledAuxiliaryModules.computeIfAbsent(setup to moduleName) {
        val debugMode = DebugMode.fromSystemProperty("kotlin.wasm.debugMode")
        val configuration = createPrecompileConfiguration(setup, debugMode)
        val moduleOutputDir = File(setup.stdlibOutputDir.parentFile, moduleName)

        fun relativePath(dependencyOutputDir: File, dependencyOutputName: String): String =
            dependencyOutputDir.relativeTo(moduleOutputDir).path.replace('\\', '/') + "/" + dependencyOutputName

        configuration.wasmDependencyResolutionMap = listOf(
            "<kotlin>:" + relativePath(setup.stdlibOutputDir, precompiledStdlibOutputName),
            "<kotlin-test>:" + relativePath(setup.kotlinTestOutputDir, precompiledKotlinTestOutputName),
        ).joinToString(",")

        val compilerResult = compileWasmModule(
            configuration,
            includes = klib.canonicalPath,
            libraries = listOf(stdlibPath, kotlinTestPath, klib.canonicalPath),
            outputName = moduleName,
            outputDir = moduleOutputDir,
        )
        // The files of a module refer to each other by the name the compiler gave them.
        compilerResult.writeTo(moduleOutputDir, compilerResult.baseFileName, debugMode)

        PrecompiledAuxiliaryModule(klib, File(moduleOutputDir, "${compilerResult.baseFileName}.mjs"))
    }
    if (precompiledModule.klib != klib) {
        testInfraError("Two auxiliary KLIBs are named '$moduleName': ${precompiledModule.klib} and $klib")
    }

    return precompiledModule.initFile
}

private fun createPrecompileConfiguration(setup: PrecompileSetup, debugMode: DebugMode): CompilerConfiguration {
    val languageSettings = KotlinWasmCompilerArguments().toLanguageVersionSettings(
        CommonCompilerArgumentsConfigurator.Reporter.DoNothing,
        mapOf(allowFullyQualifiedNameInKClass to true)
    )

    return CompilerConfiguration.create().also {
        it.wasmDebug = true
        it.wasmEnableArrayRangeChecks = true
        it.wasmCompilation = true
        it.wasmTarget = WasmTarget.JS
        it.wasmGenerateWat = debugMode >= DebugMode.DEBUG
        it.useDebuggerCustomFormatters = debugMode >= DebugMode.DEBUG
        it.languageVersionSettings = languageSettings
        it.testEnvironment = true
        it.wasmIncludedModuleOnly = true
        it.wasmUseNewExceptionProposal = setup.newExceptionProposal
        it.wasmForceDebugFriendlyCompilation = setup.debugFriendly
        it.wasmUseStackSwitchingProposal = setup.wasmCoroutinesStackSwitching
    }
}

/** Compiles the KLIB at [includes] into a Wasm module of its own. */
private fun compileWasmModule(
    configuration: CompilerConfiguration,
    includes: String,
    libraries: List<String>,
    outputName: String,
    outputDir: File,
): WasmCompilerResult {
    with(configuration) {
        this.outputDir = outputDir
        this.outputName = outputName
        this.libraries = libraries
        this.includes = includes
    }

    return (WasmIrLoadingPipelinePhase then
            WasmIrLinkingPipelinePhase then
            WasmIrLoweringPipelinePhase then
            WasmSingleModuleBackendIrGenerationPipelinePhase then
            WasmOutputGenerationPipelinePhase)
        .executePhaseIsolatedWithActions(ConfigurationPipelineArtifact(configuration) {})!!
        .result
        .single()
}
