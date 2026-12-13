/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.declarations.utils.isLocal
import org.jetbrains.kotlin.fir.java.declarations.FirJavaClass
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.config.lombokService

object FirLombokUtilityClassChecker : FirRegularClassChecker(MppCheckerKind.Platform) {
    @OptIn(SymbolInternals::class, DirectDeclarationsAccess::class)
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirRegularClass) {
        val utilityClass = context.session.lombokService
            .getUtilityClass(declaration.symbol) ?: return

        val source = utilityClass.annotation.source ?: declaration.source ?: return

        if (declaration.classKind != ClassKind.CLASS) {
            reporter.reportOn(
                source,
                LombokFirDiagnostics.UTILITY_CLASS_ONLY_SUPPORTED_ON_CLASS,
                context,
            )
            return
        }

        if (declaration.symbol.isLocal) {
            reporter.reportOn(
                source,
                LombokFirDiagnostics.UTILITY_CLASS_ON_LOCAL_CLASS,
                context,
            )
            return
        }

        if (declaration !is FirJavaClass) {
            var hasInvalidModifier = false

            if (declaration.symbol.isInner) {
                reporter.reportOn(
                    source,
                    LombokFirDiagnostics.UTILITY_CLASS_ON_INNER_CLASS,
                    context,
                )
                hasInvalidModifier = true
            }

            if (declaration.status.modality == Modality.OPEN) {
                reporter.reportOn(
                    source,
                    LombokFirDiagnostics.UTILITY_CLASS_ON_OPEN_CLASS,
                    context,
                )
                hasInvalidModifier = true
            }

            if (hasInvalidModifier) return
        }

        val enclosingClasses = context.containingDeclarations
            .filterIsInstance<FirClassSymbol<*>>()
            .asReversed()

        if (enclosingClasses.any { it.fir.status.isInner }) {
            reporter.reportOn(
                source,
                LombokFirDiagnostics.UTILITY_CLASS_CANNOT_BE_MADE_STATIC,
                context,
            )
            return
        }

        declaration.declarations
            .filterIsInstance<FirConstructor>()
            .filter { it.source?.kind !is KtFakeSourceElementKind.ImplicitConstructor }
            .forEach { constructor ->
                constructor.source?.let { constructorSource ->
                    reporter.reportOn(
                        constructorSource,
                        LombokFirDiagnostics.UTILITY_CLASS_CANNOT_HAVE_DECLARED_CONSTRUCTORS,
                        context,
                    )
                }
            }
    }
}
