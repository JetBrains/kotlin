/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.wasm.test.converters

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.platform.wasm.WasmTarget
import org.jetbrains.kotlin.test.klib.AuxiliaryKlibCompiler
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.WasmEnvironmentConfigurator
import java.io.File

/**
 * Compiles auxiliary libraries with the current version of the K/Wasm compiler, against the standard library and kotlin-test
 * of the tests.
 */
class WasmAuxiliaryKlibCompiler(testServices: TestServices, private val wasmTarget: WasmTarget) : AuxiliaryKlibCompiler(testServices) {
    override fun compilationKey(module: TestModule): String =
        listOf(wasmTarget.alias, languageVersion(module).versionString, standardLibraries().joinToString()).joinToString()

    override fun compile(library: AuxiliaryLibrary, sources: List<File>, module: TestModule, outputDirectory: File): File {
        val klibFile = outputDirectory.resolve("${library.name}.klib")
        WasmFirstStageInvoker(testServices).compileSourcesToKlib(
            wasmTarget,
            sources,
            klibFile,
            languageVersion(module),
            customOptIns = emptyList(),
            allowKotlinPackage = false,
            returnValueCheckerModes = emptyList(),
            regularDependencies = standardLibraries(),
            friendDependencies = emptySet(),
        )
        return klibFile
    }

    private fun standardLibraries(): Set<String> = setOf(
        WasmEnvironmentConfigurator.stdlibPath(wasmTarget, testServices),
        WasmEnvironmentConfigurator.kotlinTestPath(wasmTarget, testServices),
    )

    /**
     * The language settings of a test are not for a library shared by tests. The exception is a test of the forward compatibility
     * of KLIBs, which exports its KLIBs to the ABI of its language version, as an older compiler is going to link them:
     * [WasmFirstStageInvoker] does so for a language version below the latest stable one.
     */
    private fun languageVersion(module: TestModule): LanguageVersion =
        if (module.languageVersionSettings.supportsFeature(LanguageFeature.ExportKlibToOlderAbiVersion))
            module.languageVersionSettings.languageVersion
        else
            LanguageVersion.LATEST_STABLE
}
