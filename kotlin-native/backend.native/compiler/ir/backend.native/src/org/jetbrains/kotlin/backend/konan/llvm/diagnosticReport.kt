/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm

import org.jetbrains.kotlin.backend.konan.KonanCompilationException
import org.jetbrains.kotlin.backend.konan.NativeBackendDiagnostics
import org.jetbrains.kotlin.config.LoggingContext
import org.jetbrains.kotlin.ir.IrDiagnosticReporter

internal open class DefaultLlvmDiagnosticHandler(
        private val loggingContext: LoggingContext,
        private val diagnosticReporter: IrDiagnosticReporter,
        private val policy: Policy = Policy.Default,
) : LlvmDiagnosticHandler {
    interface Policy {
        fun suppressWarning(diagnostic: LlvmDiagnostic): Boolean = false

        object Default : Policy
    }

    override fun handle(diagnostics: List<LlvmDiagnostic>) {
        diagnostics.forEach {
            when (it.severity) {
                LlvmDiagnostic.Severity.ERROR -> reportLlvmError(it.message)
                LlvmDiagnostic.Severity.WARNING -> if (loggingContext.inVerbosePhase || !policy.suppressWarning(it)) {
                    diagnosticReporter.report(NativeBackendDiagnostics.LLVM_WARNING, it.message)
                } else {
                    // else block is required by the compiler.
                }
                LlvmDiagnostic.Severity.REMARK,
                LlvmDiagnostic.Severity.NOTE -> {
                    loggingContext.log { "${it.severity}: ${it.message}" }
                }
            }.also {} // Make exhaustive.
        }
    }

    private fun reportLlvmError(message: String): Nothing {
        val duplicate = duplicateGlobalSymbol.matchEntire(message.trim())
        if (duplicate != null) {
            val symbol = duplicate.groupValues[1]
            val text = duplicateDefinitionMessage(symbol)
            // KonanCompilationException stops compilation without a stack trace, but
            // K2Native does not print the exception message. Report the diagnostic first.
            diagnosticReporter.report(NativeBackendDiagnostics.NATIVE_BACKEND_ERROR, text)
            throw KonanCompilationException(text)
        }
        throw Error(message)
    }

    private fun duplicateDefinitionMessage(symbol: String): String {
        return if (symbol.startsWith("knifunptr_")) {
            "Duplicate C interop definition '$symbol'. Two cinterop libraries declare the same C function or global in the same package. Link only one of these libraries, or pass a different package to cinterop with '-pkg'."
        } else {
            "Duplicate definition of global symbol '$symbol'. Link only one definition of this symbol."
        }
    }

    private companion object {
        val duplicateGlobalSymbol =
            Regex("""Linking globals named '([^']+)': symbol multiply defined!""")
    }
}
