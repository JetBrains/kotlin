/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.messages.PsiSyntaxErrorReporter
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PsiSyntaxErrorReporterTest {
    private val testRootDisposable: Disposable = Disposer.newDisposable()

    @OptIn(CoreEnvironmentDeprecation::class)
    private val environment = KotlinCoreEnvironment.create(testRootDisposable, KotlinTestUtils.newConfiguration())
    private val psiFactory = KtPsiFactory(environment.project)

    @AfterEach
    fun tearDown() = disposeRootDisposable(testRootDisposable)

    private fun reportSyntaxErrors(text: String): PsiSyntaxErrorReporter.SyntaxErrorReport =
        PsiSyntaxErrorReporter.reportSyntaxErrors(psiFactory.createFile(text)) { _, _ -> }

    @Test
    fun testErrorFollowedByWhitespaceAndCommentOnly() {
        val report = reportSyntaxErrors(")\n\n// trailing comment\n")
        assertTrue(report.isHasErrors)
        assertTrue(report.isAllErrorsAtEof)
    }

    @Test
    fun testErrorInUnclosedDeclarationAtEof() {
        val report = reportSyntaxErrors("fun f() {\n\n// trailing comment\n")
        assertTrue(report.isHasErrors)
        assertTrue(report.isAllErrorsAtEof)
    }

    @Test
    fun testErrorInUnclosedDeclarationFollowedByDeclaration() {
        val report = reportSyntaxErrors("val a =\nval b = 2\n")
        assertTrue(report.isHasErrors)
        assertFalse(report.isAllErrorsAtEof)
    }

    @Test
    fun testErrorFollowedByCode() {
        val report = reportSyntaxErrors("fun get() {\n    1 + 2 2 3 4\n}\n")
        assertTrue(report.isHasErrors)
        assertFalse(report.isAllErrorsAtEof)
    }
}
