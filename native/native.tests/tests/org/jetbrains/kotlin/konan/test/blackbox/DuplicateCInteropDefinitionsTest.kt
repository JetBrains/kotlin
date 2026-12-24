/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.TestCompilationResult.Companion.assertSuccess
import org.jetbrains.kotlin.konan.test.blackbox.support.LoggedData
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCInteropArgs
import org.jetbrains.kotlin.konan.test.blackbox.support.TestCompilerArgs
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertIs

@Tag("cinterop")
class DuplicateCInteropDefinitionsTest : AbstractNativeSimpleTest() {
    @Test
    fun duplicateCInteropFunctionIsReportedAsCompilationError() {
        // Linking a host binary needs the matching host toolchain.
        assumeFalse(targets.areDifferentTargets())

        val defText = """
            language = C
            ---
            int shared_fn(int x) { return x + 1; }
        """.trimIndent()
        // Distinct def names give the klibs distinct unique names, so the
        // compiler reaches LLVM linking instead of rejecting the duplicate name.
        val firstDef = buildDir.resolve("first.def").apply { writeText(defText) }
        val secondDef = buildDir.resolve("second.def").apply { writeText(defText) }
        val cinteropArgs = TestCInteropArgs(listOf("-pkg", "cinterop"))
        val first = cinteropToLibrary(firstDef, buildDir.resolve("first"), cinteropArgs).assertSuccess().resultingArtifact
        val second = cinteropToLibrary(secondDef, buildDir.resolve("second"), cinteropArgs).assertSuccess().resultingArtifact

        val sources = buildDir.resolve("sources").apply { mkdirs() }
        sources.resolve("main.kt").writeText(
            """
                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

                fun main() {
                    println(cinterop.shared_fn(1))
                }
            """.trimIndent()
        )

        val testCase = generateTestCaseWithSingleModule(sources, TestCompilerArgs.EMPTY)
        val result = compileToExecutableInOneStage(
            testCase,
            first.asLibraryDependency(),
            second.asLibraryDependency(),
        )

        val failure = assertIs<TestCompilationResult.CompilationToolFailure>(result)
        val output = assertIs<LoggedData.CompilationToolCall>(failure.loggedData).toolOutput

        assertContains(
            output,
            "duplicate C interop definition 'knifunptr_cinterop_shared_fn_0'. Two cinterop libraries declare the same C function or global in the same package. Link only one of these libraries, or pass a different package to cinterop with '-pkg'.",
        )
        assertFalse(output.contains("exception:"), output)
        assertFalse(output.contains("java.lang.Error"), output)
        assertFalse(output.contains("compilation failed:"), output)
    }
}
