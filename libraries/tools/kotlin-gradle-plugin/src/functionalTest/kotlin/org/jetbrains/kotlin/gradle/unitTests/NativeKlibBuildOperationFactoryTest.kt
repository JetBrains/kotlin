/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.compilerRunner.btapi.konan.extractNativeKlibOperationInputs
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class NativeKlibBuildOperationFactoryTest {
    private val source = File("src/main.kt").absolutePath
    private val destination = File("build/out").absolutePath
    private val binary = File("libfoo.a").absolutePath

    private fun extractInputs(freeCompilerArgs: List<String>) = extractNativeKlibOperationInputs(
        K2NativeCompilerArguments().apply {
            outputName = destination
            produce = "library"
            moduleName = "module"
            freeArgs = freeCompilerArgs + source
        }.toArgumentStrings(addFreeArgsDelimiter = true)
    )

    @Test
    fun `sources and destination are extracted`() {
        val inputs = extractInputs(emptyList())

        assertEquals(listOf(source), inputs.sources.map { it.toString() })
        assertEquals(destination, inputs.destination.toString())
    }

    @Test
    fun `absolute paths passed as option values are not sources`() {
        val inputs = extractInputs(listOf("-include-binary", binary))

        assertEquals(listOf(source), inputs.sources.map { it.toString() })
        assertEquals(listOf(binary), parse(inputs.arguments).includeBinaries.toList())
    }

    @Test
    fun `arguments managed by the operation are dropped`() {
        val inputs = extractInputs(emptyList())

        val parsed = parse(inputs.arguments)
        assertNull(parsed.outputName)
        assertNull(parsed.produce)
        assertEquals("module", parsed.moduleName)
        assertFalse("--" in inputs.arguments)
    }

    private fun parse(arguments: List<String>): K2NativeCompilerArguments = parseCommandLineArguments(arguments)
}
