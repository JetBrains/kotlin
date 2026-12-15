/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.wasm.test.klib

import org.jetbrains.kotlin.backend.common.signatureIndex
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.js.KotlinWasmCompiler
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.platform.wasm.WasmTarget
import org.jetbrains.kotlin.test.services.configuration.WasmEnvironmentConfigurator
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.fail

class WasmKlibCliSanityTest {
    @TempDir
    lateinit var tmpDir: Path

    @Test
    fun `Compiler generates signature index for unpacked Klibs`() {
        for (target in WasmTarget.entries) {
            doTestCompilerGeneratesSignatureIndex(target, produceUnpackedKlib = true)
        }
    }

    @Test
    fun `Compiler generates signature index for packed Klibs`() {
        for (target in WasmTarget.entries) {
            doTestCompilerGeneratesSignatureIndex(target, produceUnpackedKlib = false)
        }
    }

    private fun doTestCompilerGeneratesSignatureIndex(target: WasmTarget, produceUnpackedKlib: Boolean) {
        val targetDir = tmpDir.resolve(target.alias).createDirectories()

        val sourceFile = targetDir.resolve("$MODULE_NAME.kt")
        sourceFile.writeText(
            """
                package $MODULE_NAME

                fun foo(): String = "foo"
                fun bar() = println(foo()) // Calls a function from another library (stdlib).
            """.trimIndent()
        )

        val klibPath: Path = if (produceUnpackedKlib) targetDir.resolve(MODULE_NAME) else targetDir.resolve("$MODULE_NAME.klib")

        runWasmCompiler {
            if (produceUnpackedKlib) {
                nopack = true
                outputDir = klibPath.absolutePathString()
            } else {
                outputDir = targetDir.absolutePathString()
            }
            wasmTarget = target.alias
            libraries = WasmEnvironmentConfigurator.stdlibPath(target)
            moduleName = MODULE_NAME
            irModuleName = MODULE_NAME
            freeArgs = listOf(sourceFile.absolutePathString())
        }

        val loaderResult = KlibLoader { libraryPaths(klibPath) }.load()
        assertFalse(loaderResult.hasProblems) { "Failed to load the ${target.alias} library: $klibPath" }

        val generatedKlib = loaderResult.librariesStdlibFirst.single()

        val signatureIndex = generatedKlib.signatureIndex ?: fail("No signature index in ${target.alias} library: $klibPath")
        assertTrue(signatureIndex.exportedTopLevelSignatures.isNotEmpty()) { "No exported signatures in ${target.alias} library: $klibPath" }
        assertTrue(signatureIndex.importedTopLevelSignatures.isNotEmpty()) { "No imported signatures in ${target.alias} library: $klibPath" }
    }

    private fun runWasmCompiler(argsBuilder: KotlinWasmCompilerArguments.() -> Unit) {
        val args = KotlinWasmCompilerArguments().apply(argsBuilder)
        val messageCollector = MessageCollectorImpl()

        val exitCode = KotlinWasmCompiler().exec(messageCollector, Services.EMPTY, args)
        if (exitCode != ExitCode.OK) fail(
            buildString {
                appendLine("Compilation failed with exit code: $exitCode")
                appendLine("Command-line arguments: " + args.toArgumentStrings().joinToString(" "))
                appendLine("Compiler output:")
                appendLine(messageCollector.toString())
            }
        )
    }

    companion object {
        private const val MODULE_NAME = "sample"
    }
}
