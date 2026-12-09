/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError

object ConeTypeUnionizer {
    fun unionize(
        primaryType: ConeKotlinType,
        richErrorTypes: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        return when (primaryType) {
            is ConeRigidType -> unionize(primaryType, richErrorTypes, attributes, typeContext)
            is ConeFlexibleType -> unionize(primaryType, richErrorTypes, attributes, typeContext)
        }
    }

    private fun unionize(
        primaryType: ConeFlexibleType,
        richErrorTypes: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        val lowerBound = primaryType.lowerBound
        if (lowerBound is ConeUnionType) {
            val upperBound = primaryType.upperBound
            check(upperBound is ConeUnionType) { "Lower bound is a union type but upper bound isn't: $primaryType" }
            val flexiblePrimaryType =
                coneFlexibleOrSimpleType(typeContext, lowerBound.primaryType, upperBound.primaryType, primaryType.isTrivial)
            return unionize(flexiblePrimaryType, lowerBound.richErrorTypes, attributes, typeContext)
        }

        return unifyWithoutFlatteningPrimary(primaryType, attributes, richErrorTypes)
    }

    private fun unionize(
        primaryType: ConeRigidType,
        richErrorTypes: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        if (richErrorTypes.isEmpty()) return primaryType.withAttributes(attributes)

        if (primaryType is ConeUnionType) {
            val filteredAttributes = primaryType.attributes.removeIf { it is ConeAttributeWithConeType }
            return unionize(
                primaryType.primaryType.withAttributes(filteredAttributes),
                primaryType.richErrorTypes.map { it.withAttributes(filteredAttributes) } + richErrorTypes,
                attributes,
                typeContext
            )
        }

        if (primaryType.isMarkedNullable) {
            val nonNullablePrimary = primaryType.withNullability(false, typeContext)
            if (nonNullablePrimary.isBoundedByRichError(typeContext.session)) {
                return unionize(StandardTypes.NullableNothing, [nonNullablePrimary] + richErrorTypes, attributes, typeContext)
            }
        }

        return unifyWithoutFlatteningPrimary(primaryType, attributes, richErrorTypes)
    }

    @OptIn(DelicateUnionConstructor::class)
    private fun unifyWithoutFlatteningPrimary(
        primaryType: ConeKotlinType,
        attributes: ConeAttributes,
        richErrorTypes: List<ConeKotlinType>,
    ): ConeKotlinType {
        require(primaryType !is ConeUnionType) { "Primary type must not be a union type" }

        val flattenedErrorTypes = richErrorTypes.flatMap { it.flattenRecursively() }

        if (flattenedErrorTypes.size == 1 && primaryType.isNothing) {
            return flattenedErrorTypes.single().withAttributes(attributes)
        }

        val unionType = ConeUnionType(primaryType, flattenedErrorTypes.distinctBy { it.lookupTagIfAny }, attributes)

        for (richError in flattenedErrorTypes) {
            if (richError is ConeErrorType) return ConeErrorType(richError.diagnostic, delegatedType = unionType)
            if (richError.isMarkedNullable) return ConeErrorType(NullableErrorComponentInUnionTypeDiagnostic, delegatedType = unionType)
        }

        return unionType
    }

    private fun ConeKotlinType.flattenRecursively(): List<ConeKotlinType> {
        return if (this is ConeUnionType) {
            if (!primaryType.isNothing) {
                val diagnostic = when {
                    primaryType.isNullableNothing -> NullableNestedUnionTypeDiagnostic
                    else -> NonErrorComponentInNestedUnionTypeDiagnostic
                }
                return [ConeErrorType(diagnostic, delegatedType = this)]
            }
            val filteredAttributes = attributes.removeIf { it is ConeAttributeWithConeType }
            richErrorTypes.flatMap { it.withAttributes(filteredAttributes).flattenRecursively() }
        } else {
            [this]
        }
    }

    val NullableErrorComponentInUnionTypeDiagnostic: ConeSimpleDiagnostic =
        ConeSimpleDiagnostic("Nullable error component", NullableErrorComponentInUnionType)
    val NullableNestedUnionTypeDiagnostic: ConeSimpleDiagnostic =
        ConeSimpleDiagnostic("Nullable nested union type", NullableNestedUnionType)
    val NonErrorComponentInNestedUnionTypeDiagnostic: ConeSimpleDiagnostic =
        ConeSimpleDiagnostic("Non-error component in nested union type", NonErrorComponentInNestedUnionType)
    val NonErrorComponentWrongPositionInUnionTypeDiagnostic: ConeSimpleDiagnostic =
        ConeSimpleDiagnostic("Non-error component must appear first", NonErrorComponentWrongPositionInUnionType)
}
