/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.type

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory0
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError
import org.jetbrains.kotlin.fir.types.*

object FirResolvedUnionTypeRefChecker : FirResolvedTypeRefChecker(Common) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(typeRef: FirResolvedTypeRef) {
        val source = typeRef.source ?: return

        val isMalformed = (typeRef.delegatedTypeRef as? FirUnionTypeRef)?.let { checkComponents(it, source) } == true

        val type = typeRef.coneType.fullyExpandedType()

        if (type is ConeUnionType && !isMalformed) {
            checkMultipleTypeParametersCanHoldError(type, source)
        }

        type.forEachType {
            if (it is ConeUnionType && it.components.first() is ConeDynamicType) {
                reporter.reportOn(source, FirErrors.DYNAMIC_IN_UNION_TYPE)
            }
        }
    }

    /**
     * @return `true` if a diagnostic was reported.
     */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkComponents(unionTypeRef: FirUnionTypeRef, source: KtSourceElement): Boolean {
        val componentTypes = unionTypeRef.types.drop(1).mapNotNull { it.coneTypeOrNull?.fullyExpandedType() }

        val diagnostic = componentTypes.firstNotNullOfOrNull { it.nullabilityOrNestedUnionDiagnosticOrNull() }
            ?: componentTypes.firstNotNullOfOrNull { it.wrongPositionDiagnosticOrNull() }
            ?: return false

        reporter.reportOn(source, diagnostic)
        return true
    }

    context(context: CheckerContext)
    private fun ConeKotlinType.nullabilityOrNestedUnionDiagnosticOrNull(): KtDiagnosticFactory0? {
        return when {
            this is ConeErrorType -> null
            this is ConeUnionType -> when {
                isMarkedNullable -> FirErrors.NULLABLE_NESTED_UNION_TYPE
                !isBoundedByRichError(context.session) -> FirErrors.NON_ERROR_COMPONENT_IN_NESTED_UNION_TYPE
                else -> null
            }
            isMarkedNullable && withNullability(false, context.session.typeContext).isBoundedByRichError(context.session) ->
                FirErrors.NULLABLE_ERROR_COMPONENT_IN_UNION_TYPE
            else -> null
        }
    }

    context(context: CheckerContext)
    private fun ConeKotlinType.wrongPositionDiagnosticOrNull(): KtDiagnosticFactory0? {
        return when {
            this is ConeErrorType || this is ConeUnionType -> null
            !withNullability(false, context.session.typeContext).isBoundedByRichError(context.session) ->
                FirErrors.NON_ERROR_COMPONENT_WRONG_POSITION_IN_UNION_TYPE
            else -> null
        }
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkMultipleTypeParametersCanHoldError(type: ConeUnionType, source: KtSourceElement) {
        val canFirstComponentContainRichError =
            type.components.first().let { it is ConeTypeParameterType && !it.isSubtypeOf(StandardTypes.NullableNonError) }
        val errorCompatibleTypeParameterCount =
            type.components.drop(1).count { it is ConeTypeParameterType } + if (canFirstComponentContainRichError) 1 else 0
        if (errorCompatibleTypeParameterCount > 1) {
            reporter.reportOn(source, FirErrors.MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR)
        }
    }
}
