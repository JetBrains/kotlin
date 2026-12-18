/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import com.intellij.mock.MockApplication
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Disposer
import com.intellij.psi.ParsingDiagnostics
import com.intellij.psi.PsiElement
import com.intellij.psi.impl.DebugUtil
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.idea.KotlinLanguage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

/**
 * Checks which Kotlin parses are reported to [ParsingDiagnostics].
 *
 * Each test registers its own handler as an application service, so the tests run one at a time.
 */
@Suppress("UnstableApiUsage")
@Execution(ExecutionMode.SAME_THREAD)
class KtParsingDiagnosticsTest : KotlinTestWithEnvironment() {
    @Test
    fun testFileAndLazyElements() {
        val text = """
            /** See [Foo]. */
            fun foo() {
                bar()
            }

            val lambda = { baz() }
        """.trimIndent()

        val reportedParses = collectReportedParses {
            KtPsiFactory(project).createFile("test.kt", text)
        }

        val expectedParses = listOf(
            text,
            "/** See [Foo]. */",
            "[Foo]",
            "{\n    bar()\n}",
            "{ baz() }",
        )
        assertEquals(expectedParses, reportedParses)
    }

    @Test
    fun testExpressionCodeFragment() {
        val reportedParses = collectReportedParses {
            KtExpressionCodeFragment(project, "fragment.kt", "foo()", imports = null, context = null)
        }

        assertEquals(listOf("foo()"), reportedParses)
    }

    @Test
    fun testBlockCodeFragment() {
        val reportedParses = collectReportedParses {
            KtBlockCodeFragment(project, "fragment.kt", "foo()", imports = null, context = null)
        }

        assertEquals(listOf("foo()"), reportedParses)
    }

    @Test
    fun testTypeCodeFragment() {
        val reportedParses = collectReportedParses {
            KtTypeCodeFragment(project, "fragment.kt", "List<String>", context = null)
        }

        assertEquals(listOf("List<String>"), reportedParses)
    }

    /**
     * Builds the whole tree of the element created by [createElement], including its lazy elements, and returns the texts of the Kotlin
     * parses reported on the current thread while doing it.
     *
     * The application is shared with other tests, so the parses of other threads are ignored.
     */
    private fun collectReportedParses(createElement: () -> PsiElement): List<String> {
        val testThread = Thread.currentThread()
        val reportedParses = mutableListOf<String>()
        val handler = ParsingDiagnostics.ParserDiagnosticsHandler { builder, language, parsingTimeNs ->
            if (Thread.currentThread() == testThread && language == KotlinLanguage.INSTANCE) {
                assertTrue(parsingTimeNs > 0) { "No parsing time reported for '${builder.originalText}'" }
                reportedParses += builder.originalText.toString()
            }
        }

        val disposable = Disposer.newDisposable()
        try {
            KotlinCoreApplicationEnvironment.underApplicationLock {
                (ApplicationManager.getApplication() as MockApplication).registerService(
                    ParsingDiagnostics.ParserDiagnosticsHandler::class.java,
                    handler,
                    disposable,
                )
            }

            DebugUtil.psiToString(createElement(), /* showWhitespaces = */ true)
        } finally {
            KotlinCoreApplicationEnvironment.underApplicationLock {
                Disposer.dispose(disposable)
            }
        }

        return reportedParses
    }
}
