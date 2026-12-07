/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics.impl

import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnostic

/**
 * Keeps the reported diagnostics until [flush] passes them to the [delegate].
 *
 * The parallel frontend gives a separate buffer to each file, as the reporter of the compilation is not thread-safe.
 * The buffers are flushed from one thread in the order of the files, so the order of the diagnostics doesn't depend
 * on the order in which the threads have processed the files.
 */
class BufferingDiagnosticReporter(private val delegate: DiagnosticReporter) : DiagnosticReporter() {
    private val diagnostics: MutableList<Pair<KtDiagnostic, DiagnosticContext>> = mutableListOf()

    override var hasErrors: Boolean = false
        get() = field || delegate.hasErrors
        private set

    override var hasWarningsForWError: Boolean = false
        get() = field || delegate.hasWarningsForWError
        private set

    override fun report(diagnostic: KtDiagnostic?, context: DiagnosticContext) {
        if (diagnostic == null || context.isDiagnosticSuppressed(diagnostic)) return
        diagnostics += diagnostic to context
        hasErrors = hasErrors || diagnostic.severity.isError
        hasWarningsForWError = hasWarningsForWError || diagnostic.severity.isErrorWhenWError
    }

    fun flush() {
        for ([diagnostic, context] in diagnostics) {
            delegate.report(diagnostic, context)
        }
        diagnostics.clear()
    }
}
