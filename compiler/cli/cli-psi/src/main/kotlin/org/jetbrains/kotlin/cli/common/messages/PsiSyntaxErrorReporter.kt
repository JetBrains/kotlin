/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common.messages

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiWhiteSpace
import org.jetbrains.kotlin.KtPsiSourceFile
import org.jetbrains.kotlin.KtRealPsiSourceElement
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.diagnostics.InternalDiagnosticFactoryMethod
import org.jetbrains.kotlin.diagnostics.NonSuppressingDiagnosticContext
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.builder.FirSyntaxErrors
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.syntax.PsiParseTreeKind

/** A separate pass, because the raw FIR builder for PSI does not report the syntax errors. */
object PsiSyntaxErrorReporter {
    class SyntaxErrorReport(val isHasErrors: Boolean, val isAllErrorsAtEof: Boolean)

    fun reportSyntaxErrors(file: PsiElement, diagnosticCollector: BaseDiagnosticsCollector): SyntaxErrorReport {
        // syntax errors can't be suppressed anyway
        val context = NonSuppressingDiagnosticContext(
            containingFile = KtPsiSourceFile(file.containingFile),
            languageVersionSettings = LanguageVersionSettingsImpl.DEFAULT,
            parseTreeKind = PsiParseTreeKind,
        )
        return reportSyntaxErrors(file) { element, message ->
            @OptIn(InternalDiagnosticFactoryMethod::class)
            val diagnostic = FirSyntaxErrors.SYNTAX.on(
                KtRealPsiSourceElement(element),
                message,
                positioningStrategyKind = null,
                context,
            )
            diagnosticCollector.report(diagnostic, context)
        }
    }

    fun reportSyntaxErrors(
        file: PsiElement,
        createAndReportSyntaxError: (PsiErrorElement, message: String) -> Unit,
    ): SyntaxErrorReport {
        class ErrorReportingVisitor : KtTreeVisitorVoid() {
            var hasErrors = false
            var allErrorsAtEof = true

            private fun PsiElement.isAtEof(): Boolean {
                var element = this
                while (true) {
                    val next = element.nextSibling
                    if (next != null) {
                        if (next !is PsiWhiteSpace && next !is PsiComment) return false
                        element = next
                    } else {
                        val parent = element.parent
                        if (parent == null || parent === file) return true
                        element = parent
                    }
                }
            }

            override fun visitErrorElement(element: PsiErrorElement) {
                val description = element.errorDescription
                if (allErrorsAtEof && !element.isAtEof()) {
                    allErrorsAtEof = false
                }
                hasErrors = true
                createAndReportSyntaxError(
                    element,
                    if (description.isEmpty()) "Syntax error" else description
                )
            }
        }

        val visitor = ErrorReportingVisitor()

        file.accept(visitor)

        return SyntaxErrorReport(visitor.hasErrors, visitor.allErrorsAtEof)
    }
}
