/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.declaration

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.isInlineClass
import org.jetbrains.kotlin.fir.analysis.checkers.requireFeatureSupport
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyGetter
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertySetter
import org.jetbrains.kotlin.fir.declarations.utils.hasExplicitBackingField
import org.jetbrains.kotlin.fir.declarations.utils.isAbstract
import org.jetbrains.kotlin.fir.declarations.utils.isInstanceExtension
import org.jetbrains.kotlin.fir.declarations.utils.isLateInit
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.types.*

object FirInapplicableLateinitChecker : FirPropertyChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirProperty) {
        if (!declaration.isLateInit || declaration.returnTypeRef is FirErrorTypeRef) {
            return
        }

        // Local `lateinit val`s are prohibited regardless of the language feature, see the end of the function.
        if (declaration.isVal && declaration.symbol !is FirLocalPropertySymbol) {
            declaration.requireFeatureSupport(
                LanguageFeature.LateinitVals,
                positioningStrategyKind = PositioningStrategyKinds.LATEINIT_MODIFIER,
            )
        }

        if (declaration.initializer != null) {
            if (declaration.symbol is FirLocalPropertySymbol) {
                reporter.reportError(declaration.source, "is not allowed on local variables with initializer")
            } else {
                reporter.reportError(declaration.source, "is not allowed on properties with initializer")
            }
        }

        if (declaration.delegate != null) {
            reporter.reportError(declaration.source, "is not allowed on delegated properties")
        }

        if (declaration.isVar && declaration.returnTypeRef.coneType.canBeNull()) {
            reporter.reportError(declaration.source, "is not allowed on properties of a type with nullable upper bound")
        }

        if (declaration.isVar && declaration.returnTypeRef.coneType.isPrimitive) {
            if (declaration.symbol is FirLocalPropertySymbol) {
                reporter.reportError(declaration.source, "is not allowed on local variables of primitive types")
            } else {
                reporter.reportError(declaration.source, "is not allowed on properties of primitive types")
            }
        }

        if (declaration.hasExplicitBackingField) {
            reporter.reportError(declaration.source, "must be moved to the field declaration")
        }

        if ((declaration.hasGetter() || declaration.hasSetter()) && declaration.delegate == null) {
            reporter.reportError(declaration.source, "is not allowed on properties with a custom getter or setter")
        }

        if (declaration.isInstanceExtension) {
            reporter.reportError(declaration.source, "is not allowed on extension properties")
        }

        if (declaration.contextParameters.isNotEmpty()) {
            reporter.reportError(declaration.source, "is not allowed on properties with context parameters")
        }

        if (declaration.isAbstract) {
            reporter.reportError(declaration.source, "is not allowed on abstract properties")
        }

        if (declaration.returnTypeRef.coneType.isInlineClass(context.session)) {
            val declarationType = declaration.returnTypeRef.coneType.fullyExpandedType()
            val variables = if (declaration.symbol is FirLocalPropertySymbol) "local variables" else "properties"
            when {
                declarationType.isUnsignedType -> reporter.reportError(
                    declaration.source,
                    "is not allowed on $variables of unsigned types"
                )
                else -> reporter.reportError(
                    declaration.source,
                    "is not allowed on $variables of inline class types"
                )
            }
        }

        if (declaration.isVal && declaration.symbol is FirLocalPropertySymbol) {
            reporter.reportError(declaration.source, "is only allowed on mutable local variables")
        }
    }

    private fun FirProperty.hasGetter(): Boolean = getter != null && getter !is FirDefaultPropertyGetter
    private fun FirProperty.hasSetter(): Boolean = setter != null && setter !is FirDefaultPropertySetter

    context(context: CheckerContext)
    private fun DiagnosticReporter.reportError(source: KtSourceElement?, target: String) {
        reportOn(source, FirErrors.INAPPLICABLE_LATEINIT_MODIFIER, target)
    }
}
