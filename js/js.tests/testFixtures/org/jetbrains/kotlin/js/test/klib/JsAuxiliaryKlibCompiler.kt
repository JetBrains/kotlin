/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.klib

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.test.klib.AuxiliaryKlibCompiler
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.JsEnvironmentConfigurator
import java.io.File

/**
 * Compiles auxiliary libraries with the current version of the K/JS compiler, against the standard library, and kotlin-test
 * if any, that the module needing the library is compiled against.
 */
class JsAuxiliaryKlibCompiler(testServices: TestServices) : AuxiliaryKlibCompiler(testServices) {
    override fun compilationKey(module: TestModule): String =
        listOf(languageVersion(module)?.versionString, standardLibraries(module).joinToString()).joinToString()

    override fun compile(library: AuxiliaryLibrary, sources: List<File>, module: TestModule, outputDirectory: File): File {
        val klibFile = outputDirectory.resolve("${library.name}.klib")
        JsFirstStageInvoker.compileSourcesToKlib(
            sources = sources,
            klibOutputFile = klibFile,
            libraries = standardLibraries(module),
            languageVersion = languageVersion(module),
        )
        return klibFile
    }

    private fun standardLibraries(module: TestModule): List<String> =
        JsEnvironmentConfigurator.getStandardLibrariesPathsForModule(module, testServices)

    /**
     * The language settings of a test are not for a library shared by tests, so the default language version is used.
     * The exception is a test of the forward compatibility of KLIBs, which exports its KLIBs to the ABI of its language version,
     * as an older compiler is going to link them: [JsFirstStageInvoker] does so for a language version below the latest stable one.
     */
    private fun languageVersion(module: TestModule): LanguageVersion? =
        module.languageVersionSettings.languageVersion.takeIf {
            module.languageVersionSettings.supportsFeature(LanguageFeature.ExportKlibToOlderAbiVersion)
        }
}
