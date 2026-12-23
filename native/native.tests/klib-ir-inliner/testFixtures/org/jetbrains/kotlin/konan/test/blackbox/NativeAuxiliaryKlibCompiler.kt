/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.klib

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.test.klib.AuxiliaryKlibCompiler
import org.jetbrains.kotlin.test.klib.CustomKlibCompilerException
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AuxiliaryLibrary
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.configuration.nativeEnvironmentConfigurator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

/**
 * Compiles auxiliary libraries with the given K/Native compiler, against the standard library of the distribution
 * that the first stage of the test uses. It is not always the distribution of the compiler: a test of the forward
 * compatibility of KLIBs compiles its modules with the current compiler against the standard library of an older one.
 */
class NativeAuxiliaryKlibCompiler(
    testServices: TestServices,
    private val compilerSettings: CustomNativeCompilerSettings,
) : AuxiliaryKlibCompiler(testServices) {
    private val nativeHome: File
        get() = testServices.nativeEnvironmentConfigurator.nativeHome

    override fun compilationKey(module: TestModule): String =
        listOf(nativeHome.absolutePath, target(module).name, languageVersion(module)?.versionString).joinToString()

    override fun compile(library: AuxiliaryLibrary, sources: List<File>, module: TestModule, outputDirectory: File): File {
        val klibFile = outputDirectory.resolve("${library.name}.klib")
        val compilerOutput = ByteArrayOutputStream()
        val exitCode = PrintStream(compilerOutput).use { printStream ->
            compilerSettings.compiler.callCompiler(
                output = printStream,
                listOf(
                    CommonCompilerArguments::disableDefaultScriptingPlugin.cliArgument,
                    K2NativeCompilerArguments::produce.cliArgument, "library",
                    K2NativeCompilerArguments::moduleName.cliArgument, library.name,
                    K2NativeCompilerArguments::outputName.cliArgument, klibFile.path,
                    K2NativeCompilerArguments::kotlinHome.cliArgument, nativeHome.absolutePath,
                    K2NativeCompilerArguments::target.cliArgument, target(module).name,
                    K2NativeCompilerArguments::nodefaultlibs.cliArgument,
                ),
                languageVersion(module)?.let {
                    listOf(
                        CommonCompilerArguments::languageVersion.cliArgument(it.versionString),
                        CommonCompilerArguments::manuallyConfiguredFeatures.cliArgument + ":+${LanguageFeature.ExportKlibToOlderAbiVersion.name}",
                    )
                },
                sources.map { it.absolutePath },
            )
        }
        if (exitCode != ExitCode.OK) {
            throw CustomKlibCompilerException(exitCode, compilerOutput.toString(Charsets.UTF_8.name()))
        }
        return klibFile
    }

    private fun target(module: TestModule): KonanTarget = testServices.nativeEnvironmentConfigurator.getNativeTarget(module)

    /**
     * The language settings of a test are not for a library shared by tests, so the default language version is used.
     * The exception is a test of the forward compatibility of KLIBs, which exports its KLIBs to the ABI of its language version,
     * as an older compiler is going to link them.
     */
    private fun languageVersion(module: TestModule): LanguageVersion? =
        module.languageVersionSettings.languageVersion.takeIf {
            module.languageVersionSettings.supportsFeature(LanguageFeature.ExportKlibToOlderAbiVersion)
        }
}
