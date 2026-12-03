/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError

object ConeTypeUnifier {
    fun unify(
        primaryType: ConeKotlinType,
        richErrorTypes: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        return when (primaryType) {
            is ConeRigidType -> unify(primaryType, richErrorTypes, attributes, typeContext)
            is ConeFlexibleType -> unify(primaryType, richErrorTypes, attributes, typeContext)
        }
    }

    private fun unify(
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
            return unify(flexiblePrimaryType, lowerBound.richErrorTypes, attributes, typeContext)
        }

        return unifyWithoutFlatteningPrimary(primaryType, attributes, richErrorTypes)
    }

    private fun unify(
        primaryType: ConeRigidType,
        richErrorTypes: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        require(richErrorTypes.isNotEmpty()) { "Empty list of rich error types" }

        if (primaryType is ConeUnionType) {
            return unify(primaryType.primaryType, primaryType.richErrorTypes + richErrorTypes, attributes, typeContext)
        }

        if (primaryType.isMarkedNullable) {
            val nonNullablePrimary = primaryType.withNullability(false, typeContext)
            if (nonNullablePrimary.isBoundedByRichError(typeContext.session)) {
                return unify(StandardTypes.NullableNothing, [nonNullablePrimary] + richErrorTypes, attributes, typeContext)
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

        // TODO: review
        // `Nothing` might come as an error component after substituting a type parameter bounded by `RichError`
        // with an inferred `Nothing` type argument, i.e. when there are no errors.
        // Components without a lookup tag (e.g., type variables during inference) are only deduplicated among themselves.
        val flattenedErrorTypes = richErrorTypes.flatMap { it.flattenRecursively() }
            .filterNot { it.isNothing }
            .distinctBy { it.lookupTagIfAny ?: it }

        if (flattenedErrorTypes.isEmpty()) {
            return primaryType.withAttributes(attributes)
        }

        if (flattenedErrorTypes.size == 1 && primaryType.isNothing) {
            return flattenedErrorTypes.single().withAttributes(attributes)
        }

        val unionType = ConeUnionType(primaryType, flattenedErrorTypes, attributes)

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
            richErrorTypes.flatMap { it.flattenRecursively() }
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
