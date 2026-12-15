/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.testOld.klib

import org.jetbrains.kotlin.backend.common.signatureIndex
import org.jetbrains.kotlin.js.testOld.utils.runJsCompiler
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.writeText
import kotlin.test.fail

class JsKlibCliSanityTest {
    @TempDir
    lateinit var tmpDir: Path

    @Test
    fun `Compiler generates signature index for unpacked Klibs`() {
        doTestCompilerGeneratesSignatureIndex(produceUnpackedKlib = true)
    }

    @Test
    fun `Compiler generates signature index for packed Klibs`() {
        doTestCompilerGeneratesSignatureIndex(produceUnpackedKlib = false)
    }

    private fun doTestCompilerGeneratesSignatureIndex(produceUnpackedKlib: Boolean) {
        val sourceFile = tmpDir.resolve("$MODULE_NAME.kt")
        sourceFile.writeText(
            """
                package $MODULE_NAME

                fun foo(): String = "foo"
                fun bar() = println(foo()) // Calls a function from another library (stdlib).
            """.trimIndent()
        )

        val klibPath: Path = if (produceUnpackedKlib) tmpDir.resolve(MODULE_NAME) else tmpDir.resolve("$MODULE_NAME.klib")

        runJsCompiler {
            if (produceUnpackedKlib) {
                nopack = true
                outputDir = klibPath.absolutePathString()
            } else {
                outputDir = tmpDir.absolutePathString()
            }
            libraries = StandardLibrariesPathProviderForKotlinProject.fullJsStdlib().absolutePath
            moduleName = MODULE_NAME
            irModuleName = MODULE_NAME
            freeArgs = listOf(sourceFile.absolutePathString())
        }

        val loaderResult = KlibLoader { libraryPaths(klibPath) }.load()
        assertFalse(loaderResult.hasProblems) { "Failed to load the library: $klibPath" }

        val generatedKlib = loaderResult.librariesStdlibFirst.single()

        val signatureIndex = generatedKlib.signatureIndex ?: fail("No signature index in library: $klibPath")
        assertTrue(signatureIndex.exportedTopLevelSignatures.isNotEmpty()) { "No exported signatures in library: $klibPath" }
        assertTrue(signatureIndex.importedTopLevelSignatures.isNotEmpty()) { "No imported signatures in library: $klibPath" }
    }

    companion object {
        private const val MODULE_NAME = "sample"
    }
}
