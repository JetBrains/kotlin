/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFileChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.ExpressionCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirQualifiedAccessExpressionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.type.FirResolvedTypeRefChecker
import org.jetbrains.kotlin.fir.analysis.checkers.type.TypeCheckers
import org.jetbrains.kotlin.fir.analysis.extensions.FirAdditionalCheckersExtension
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.diagnostics.FirDiagnosticHolder
import org.jetbrains.kotlin.fir.expressions.FirCall
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeDiagnosticWithCandidates
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeUnresolvedError
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeUnresolvedNameError
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.types.ConeErrorType
import org.jetbrains.kotlin.fir.types.FirErrorTypeRef
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.khint.diagnostics.FirErrorsKhint.WHAT_TO_DO
import org.jetbrains.kotlin.khint.diagnostics.FirErrorsKhint.WHAT_TO_IMPORT

class FirKhintCheckersExtension(session: FirSession, classpath: ClasspathIndex) : FirAdditionalCheckersExtension(session) {
    private val hints = HintFinder(session, classpath)

    override val expressionCheckers: ExpressionCheckers = object : ExpressionCheckers() {
        override val qualifiedAccessExpressionCheckers: Set<FirQualifiedAccessExpressionChecker> = setOf(UnresolvedCallHintChecker(hints))
    }

    override val declarationCheckers: DeclarationCheckers = object : DeclarationCheckers() {
        override val fileCheckers: Set<FirFileChecker> = setOf(UnresolvedImportHintChecker(hints))
    }

    override val typeCheckers: TypeCheckers = object : TypeCheckers() {
        override val resolvedTypeRefCheckers: Set<FirResolvedTypeRefChecker> = setOf(UnresolvedTypeHintChecker(hints))
    }
}

/** An unresolved name, or a call that no candidate accepts. */
private class UnresolvedCallHintChecker(private val hints: HintFinder) : FirQualifiedAccessExpressionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirQualifiedAccessExpression) {
        val reference = expression.calleeReference
        val receiver = expression.explicitReceiver?.resolvedType
        if (receiver is ConeErrorType) return // The receiver has its own error, and its own hint.
        val hint = when (val error = (reference as? FirDiagnosticHolder)?.diagnostic) {
            is ConeUnresolvedNameError -> hints.forUnresolvedName(error.name.asString(), receiver, context.scopeSession)
            is ConeDiagnosticWithCandidates if !expression.hasBrokenArgument() ->
                hints.forRejectedCandidate(error.candidates.mapNotNull { it.symbol as? FirCallableSymbol<*> })
            else -> null
        } ?: return
        reporter.reportOn(reference.source ?: expression.source, WHAT_TO_DO, hint)
    }

    /** `println(cart.typo())` reports `println` as ambiguous, too. The inner error is the one to fix. */
    private fun FirQualifiedAccessExpression.hasBrokenArgument(): Boolean =
        this is FirCall && arguments.any { it.resolvedType is ConeErrorType }
}

private class UnresolvedImportHintChecker(private val hints: HintFinder) : FirFileChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirFile) {
        for (import in declaration.imports) {
            val name = import.importedFqName?.takeUnless { import.isAllUnder } ?: continue
            val hint = hints.forImport(name) ?: continue
            reporter.reportOn(import.source, WHAT_TO_IMPORT, hint)
        }
    }
}

private class UnresolvedTypeHintChecker(private val hints: HintFinder) : FirResolvedTypeRefChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(typeRef: FirResolvedTypeRef) {
        val error = (typeRef as? FirErrorTypeRef)?.diagnostic as? ConeUnresolvedError ?: return
        val hint = hints.forUnresolvedClass(error.qualifier) ?: return
        reporter.reportOn(typeRef.source, WHAT_TO_DO, hint)
    }
}
