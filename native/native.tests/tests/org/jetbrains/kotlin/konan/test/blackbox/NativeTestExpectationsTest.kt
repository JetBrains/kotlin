/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.konan.test.blackbox.support.ExpectedFailures
import org.jetbrains.kotlin.konan.test.blackbox.support.compilation.CompilationToolException
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.OptimizationMode
import org.jetbrains.kotlin.konan.test.blackbox.support.util.getAbsoluteFile
import org.jetbrains.kotlin.test.TestInfrastructureException
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.opentest4j.TestAbortedException
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame

@Tag("infrastructure")
class NativeTestExpectationsTest {
    @TempDir
    lateinit var root: File

    @TestMetadata("compiler/testData/codegen/box/arithmetic")
    class Methods {
        @TestMetadata("division.kt")
        fun testBox() {}
    }

    private val id = "${Methods::class.java.name}#testBox"
    private val enclosing = NativeTestExpectationsTest::class.java

    private fun read(vararg lines: String): ExpectedFailures {
        val file = root.resolve("known failures.tsv")
        file.writeText(lines.joinToString("\n"))
        return ExpectedFailures.read(file)
    }

    @Test
    fun isolatesOnlyTheListedMethodInTheRequestedMode() {
        val failures = read("# comment", "", "$id\tDEBUG\tFAIL\tmissing symbol", "$id\tOPT\tSKIP\tno optimizer")
        val debug = failures.forClass(enclosing, OptimizationMode.DEBUG)
        val file = getAbsoluteFile("compiler/testData/codegen/box/arithmetic/division.kt")
        val entry = requireNotNull(debug[Methods::class.java, "testBox"])
        assertSame(entry, debug[file])
        assertEquals(ExpectedFailures.Action.FAIL, entry.action)
        assertNull(debug[file.resolveSibling("other.kt")])
        assertNull(debug[enclosing, "testBox"])
        assertEquals(ExpectedFailures.Action.SKIP, failures.forClass(enclosing, OptimizationMode.OPT)[file]?.action)
        assertNull(failures.forClass(enclosing, OptimizationMode.NO)[file])
        assertNull(failures.forClass(String::class.java, OptimizationMode.DEBUG)[file])
    }

    @Test
    fun dynamicTestsUseTheCompleteDisplayName() {
        val name = "test.Collections.works for two elements"
        val expectations = read("${enclosing.name}#$name\tNO\tFAIL\tknown issue").forClass(enclosing, OptimizationMode.NO)
        assertEquals("known issue", expectations[enclosing, name]?.reason)
        assertNull(expectations[enclosing, "default"])
    }

    @Test
    fun rejectsInvalidAndDuplicateEntriesWithLineNumbers() {
        val line = "$id\tDEBUG\tFAIL\tknown failure"
        for (invalid in listOf(
            line, "$id\tDEBUG\tbad", "$id\tNO\tFAIL\t", "$id\tDEBUG\tFAIL\ta\tb",
            "$id\tUNKNOWN\tSKIP\treason", "$id\tDEBUG\tIGNORE\treason", "missing\tDEBUG\tSKIP\treason",
        )) {
            val failure = assertFailsWith<IllegalArgumentException> { read(line, invalid) }
            assertContains(failure.message.orEmpty(), "known failures.tsv:2")
        }
    }

    @Test
    fun distinguishesFailuresFromSkipsAndInfrastructureErrors() {
        val entry = ExpectedFailures.Entry(id, OptimizationMode.DEBUG, ExpectedFailures.Action.FAIL, "known crash")
        val failed = assertFailsWith<TestAbortedException> { entry.run(false) { throw AssertionError("SIGSEGV") } }
        assertContains(failed.message.orEmpty(), "XFAIL $id DEBUG (known crash)")
        val compilation = assertFailsWith<TestAbortedException> { entry.run(true) { throw CompilationToolException("link") } }
        assertContains(compilation.message.orEmpty(), "XFAIL")
        assertFailsWith<TestInfrastructureException> { entry.run(false) { throw TestInfrastructureException("executor") } }
        assertFailsWith<IllegalStateException> { entry.run(false) { error("unexpected") } }
        val unrelated = TestAbortedException("unrelated assumption")
        assertSame(unrelated, assertFailsWith<TestAbortedException> { entry.run(false) { throw unrelated } })
        assertContains(assertFailsWith<AssertionError> { entry.run(false) {} }.message.orEmpty(), "XPASS")
        assertContains(assertFailsWith<TestAbortedException> { entry.run(true) {} }.message.orEmpty(), "Compiled without running")
    }

    @Test
    fun skipsBeforeInvokingTheBody() {
        val entry = ExpectedFailures.Entry(id, OptimizationMode.OPT, ExpectedFailures.Action.SKIP, "unavailable")
        val failure = assertFailsWith<TestAbortedException> { entry.run(false) { error("must not run") } }
        assertContains(failure.message.orEmpty(), "SKIP $id OPT (unavailable)")
    }
}
