/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.declaration

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.getExplicitModifier
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.fir.declarations.utils.isSuspend
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.types.abbreviatedTypeOrSelf
import org.jetbrains.kotlin.fir.types.classLikeLookupTagIfAny
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds

object FirSuspendLimitationsChecker : FirFunctionChecker(MppCheckerKind.Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirFunction) {
        if (!declaration.isSuspend) {
            return
        }

        if (declaration.annotations.any { it.isKotlinTestAnnotation(context.session) }) {
            declaration.getExplicitModifier(KotlinSyntaxTokenIds.SUSPEND_MODIFIER)?.let {
                reporter.reportOn(it.source, FirErrors.UNSUPPORTED_SUSPEND_TEST)
            }
        }
    }

    private fun FirAnnotation.isKotlinTestAnnotation(session: FirSession): Boolean {
        val nonExpandedType = annotationTypeRef.coneType.abbreviatedTypeOrSelf
        return nonExpandedType.classLikeLookupTagIfAny?.classId == StandardClassIds.Annotations.Test
                || toAnnotationClassId(session) == StandardClassIds.Annotations.Test
    }
}
