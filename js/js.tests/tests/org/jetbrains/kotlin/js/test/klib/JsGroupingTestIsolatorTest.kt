/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.klib

import org.jetbrains.kotlin.js.test.runners.AbstractJsCodegenBoxTest
import org.jetbrains.kotlin.test.model.GroupingTestIsolator.BatchToken
import org.jetbrains.kotlin.test.services.moduleStructure
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class JsGroupingTestIsolatorTest : AbstractJsCodegenBoxTest() {
    private enum class Grouping {
        /** Runs alone. The expected token is exactly [BatchToken.Isolated]. */
        ISOLATED,

        /**
         * Shares a batch with plain tests. The expected token is whatever a plain test gets, not [BatchToken.Regular]:
         * in this runner, the isolator adds the helpers of the batch to the token, so even a plain test gets a custom token.
         * So [batchTokens] computes the token of a plain test first, and compares against it.
         */
        WITH_PLAIN_TESTS,

        /**
         * Is batched only with the tests of the same settings. The expected token is any other one: neither [ISOLATED]
         * nor [WITH_PLAIN_TESTS].
         */
        WITH_SAME_SETTINGS_ONLY,
    }

    private class Case(val name: String, val expected: Grouping, val source: String)

    private val cases = listOf(
        Case("ignoredOnAnotherBackend", Grouping.WITH_PLAIN_TESTS, "// IGNORE_BACKEND: WASM\n$BOX"),
        Case("declarations", Grouping.WITH_PLAIN_TESTS, "package foo\n\nclass A {\n    fun ok() = \"OK\"\n}\n\nfun box() = A().ok()\n"),

        Case("withStdlib", Grouping.WITH_SAME_SETTINGS_ONLY, "// WITH_STDLIB\n$BOX"),
        Case("fullRuntime", Grouping.WITH_SAME_SETTINGS_ONLY, "// KJS_WITH_FULL_RUNTIME\n$BOX"),
        Case("languageFeature", Grouping.WITH_SAME_SETTINGS_ONLY, "// LANGUAGE: +ContextParameters\n$BOX"),
        Case("optIn", Grouping.WITH_SAME_SETTINGS_ONLY, "// OPT_IN: kotlin.ExperimentalStdlibApi\n$BOX"),
        Case("constAndLet", Grouping.WITH_SAME_SETTINGS_ONLY, "// USE_CONST_AND_LET_FOR_VARIABLES\n$BOX"),
        Case("delegatedTranspilation", Grouping.WITH_SAME_SETTINGS_ONLY, "// DELEGATE_JS_TRANSPILATION\n$BOX"),
        Case("onlyIrDce", Grouping.WITH_SAME_SETTINGS_ONLY, "// ONLY_IR_DCE\n$BOX"),
        Case("onlyDev", Grouping.WITH_SAME_SETTINGS_ONLY, "// ONLY_DEV\n$BOX"),

        Case("ignoredOnJs", Grouping.ISOLATED, "// IGNORE_BACKEND: JS_IR\n$BOX"),
        Case("ignoredOnAnyBackend", Grouping.ISOLATED, "// IGNORE_BACKEND_K2: ANY\n$BOX"),
        Case("callMain", Grouping.ISOLATED, "// CALL_MAIN\n$BOX"),
        Case("splitPerModule", Grouping.ISOLATED, "// SPLIT_PER_MODULE\n$BOX"),
        Case("keep", Grouping.ISOLATED, "// KEEP: box\n$BOX"),
        Case("outputSize", Grouping.ISOLATED, "// JS_DCE_EXPECTED_OUTPUT_SIZE: 1_000\n$BOX"),
        Case("swcOutputSize", Grouping.ISOLATED, "// JS_DCE_EXPECTED_OUTPUT_SIZE_SWC: 1_000\n$BOX"),
        Case("irDump", Grouping.ISOLATED, "// DUMP_IR\n$BOX"),
        Case("firDump", Grouping.ISOLATED, "// FIR_DUMP\n$BOX"),
        Case("jsAstCheck", Grouping.ISOLATED, "// CHECK_NOT_CALLED: foo\n$BOX"),
        Case("recompiledFile", Grouping.ISOLATED, "// FILE: main.kt\n// RECOMPILE\n$BOX"),
        Case("jsFile", Grouping.ISOLATED, "// FILE: main.kt\n$BOX// FILE: lib.js\nfunction foo() {}\n"),
        Case(
            "severalModules", Grouping.ISOLATED,
            "// MODULE: lib\n// FILE: lib.kt\nfun ok() = \"OK\"\n\n// MODULE: main(lib)\n// FILE: main.kt\nfun box() = ok()\n",
        ),
        Case("externalDeclaration", Grouping.ISOLATED, "external fun foo(): String\n$BOX"),
        Case("jsCode", Grouping.ISOLATED, "fun foo(): String = js(\"'OK'\")\n$BOX"),
        Case("jsAnnotation", Grouping.ISOLATED, "@JsName(\"bar\")\nfun foo() = \"OK\"\n$BOX"),
        Case("dynamicType", Grouping.ISOLATED, "fun foo(x: dynamic) = \"OK\"\n$BOX"),
        Case("mainFunction", Grouping.ISOLATED, "fun main() {}\n$BOX"),
        Case(
            "associatedObject", Grouping.ISOLATED,
            "annotation class Key(val kClass: kotlin.reflect.KClass<*>) // AssociatedObjectKey\n$BOX",
        ),
        Case("kotlinTestAnnotation", Grouping.ISOLATED, "import kotlin.test.Test\n\nclass A {\n    @Test\n    fun foo() {}\n}\n$BOX"),
        Case("keptPackage", Grouping.ISOLATED, "package helpers\n\n$BOX"),
        Case(
            "ownPackageInString", Grouping.ISOLATED,
            "package foo\n\nclass A\n\nfun box() = if (\"foo.A\" != \"\") \"OK\" else \"FAIL\"\n",
        ),
        Case("jsClass", Grouping.ISOLATED, "class A\n\nfun box() = if (A::class.js != null) \"OK\" else \"FAIL\"\n"),
        Case("exceptionClass", Grouping.ISOLATED, "class MyException : Exception()\n$BOX"),
        Case(
            "suspendFunctionType", Grouping.ISOLATED,
            "@Suppress(\"IMPLEMENTING_SUSPEND_FUNCTION_INTERFACE\")\nclass A : suspend () -> Unit {\n" +
                    "    override suspend fun invoke() {}\n}\n$BOX",
        ),
    )

    @Test
    fun batchTokens() {
        withTestDataDirectory { directory ->
            val tokenOfPlainTest = computeBatchToken(directory, "plain", BOX)
            assertNotEquals<BatchToken>(BatchToken.Isolated, tokenOfPlainTest, "A plain test must not be isolated")
            val mismatches = cases.mapNotNull { case ->
                val token = computeBatchToken(directory, case.name, case.source)
                val actual = when (token) {
                    BatchToken.Isolated -> Grouping.ISOLATED
                    tokenOfPlainTest -> Grouping.WITH_PLAIN_TESTS
                    else -> Grouping.WITH_SAME_SETTINGS_ONLY
                }
                "${case.name}: expected ${case.expected}, but was $actual ($token)".takeIf { actual != case.expected }
            }
            assertTrue(mismatches.isEmpty(), mismatches.joinToString("\n"))
        }
    }

    @Test
    fun testsAskingForFullRuntimeByDifferentDirectivesShareBatch() {
        withTestDataDirectory { directory ->
            assertEquals(
                computeBatchToken(directory, "withStdlib", "// WITH_STDLIB\n$BOX"),
                computeBatchToken(directory, "fullRuntime", "// KJS_WITH_FULL_RUNTIME\n$BOX"),
            )
        }
    }

    @Test
    fun testsWithDifferentSettingsDoNotShareBatch() {
        withTestDataDirectory { directory ->
            assertNotEquals(
                computeBatchToken(directory, "withStdlib", "// WITH_STDLIB\n$BOX"),
                computeBatchToken(directory, "constAndLet", "// USE_CONST_AND_LET_FOR_VARIABLES\n$BOX"),
            )
        }
    }

    private fun withTestDataDirectory(action: (File) -> Unit) {
        val directory = createTempDirectory("JsGroupingTestIsolatorTest").toFile()
        try {
            action(directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun computeBatchToken(directory: File, name: String, source: String): BatchToken {
        val testDataFile = directory.resolve("$name.kt").apply { writeText(source) }
        initTestRunnerAndCreateModuleStructure(testDataFile.path)
        try {
            val configuration = nonGroupingRunner.testConfiguration
            val isolator = configuration.groupingTestIsolators.filterIsInstance<JsGroupingTestIsolator>().single()
            return isolator.computeBatchToken(nonGroupingRunner.testServices.moduleStructure)
        } finally {
            nonGroupingRunner.finalizeAndDispose()
            groupingStageRunner.finalizeAndDispose()
        }
    }

    private companion object {
        const val BOX = "fun box() = \"OK\"\n"
    }
}
