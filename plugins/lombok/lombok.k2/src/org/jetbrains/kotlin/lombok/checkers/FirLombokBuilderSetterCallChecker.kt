/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirFunctionCallChecker
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.generators.AbstractBuilderGenerator.Companion.whyNotIncludedInBuilder
import org.jetbrains.kotlin.lombok.generators.correspondingPropertyForBuilderSetter

object FirLombokBuilderSetterCallChecker : FirFunctionCallChecker(MppCheckerKind.Platform) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirFunctionCall) {
        val setterSymbol = expression.calleeReference.toResolvedNamedFunctionSymbol() ?: return
        @OptIn(SymbolInternals::class)
        val propertySymbol = setterSymbol.fir.correspondingPropertyForBuilderSetter as? FirPropertySymbol ?: return
        if (propertySymbol.whyNotIncludedInBuilder(parameterNames = emptySet(), resolveInProcess = false) == null) return

        reporter.reportOn(
            expression.calleeReference.source,
            LombokFirDiagnostics.LOMBOK_RESOLVED_TO_EXCLUDED_BUILDER_SETTER,
            propertySymbol,
            context,
        )
    }
}
