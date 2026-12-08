/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.model.richErrorDimension

object ConeTypeIntersector {
    /**
     * TODO: review
     * `(P1 | E1 | E2) & (P2 | E2 | E3) = (P1 & P2) | E2`
     *
     * A type without rich errors is considered as a union with no error components, a sole rich error class as a union with `Nothing`
     * as the primary component, and `Any` as a union containing all the errors.
     *
     * Other types that might hold rich errors (e.g., type parameters) are distributed over the components:
     * `T & (P | E1 | E2) = (T & P) | (T & E1) | (T & E2)`, where `T & Ei` is simplified to `Ei` if `Ei <: T`, and dropped if `T`
     * can't contain `Ei`.
     */
    private fun intersectTypesWithUnions(
        context: ConeTypeContext,
        inputTypes: List<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType?,
    ): ConeKotlinType {
        val primaryTypes = mutableListOf<ConeKotlinType>()
        val distributedTypes = mutableListOf<ConeKotlinType>()
        var commonErrors: List<ConeKotlinType>? = null

        fun intersectErrors(errors: List<ConeKotlinType>) {
            commonErrors = commonErrors?.filter { it in errors } ?: errors
        }

        for (type in inputTypes) {
            when (type) {
                is ConeUnionType -> {
                    primaryTypes += type.primaryType
                    // TODO: review
                    // `P | RichError` contains all the errors, so it doesn't restrict the ones from the other types
                    if (type.richErrorTypes.none { it is ConeClassLikeType && it.classId == StandardClassIds.RichError }) {
                        intersectErrors(type.richErrorTypes)
                    }
                }
                is ConeClassLikeType if type.classId == StandardClassIds.Any -> primaryTypes += type
                // TODO: review
                // What a type variable holds is unknown until it's fixed, so it's treated as a type that might hold both parts
                is ConeTypeVariableType -> {
                    primaryTypes += type
                    distributedTypes += type
                }
                is ConeDefinitelyNotNullType if type.original is ConeTypeVariableType -> {
                    primaryTypes += type
                    distributedTypes += type
                }
                is ConeClassLikeType, is ConeTypeParameterType, is ConeCapturedType, is ConeDefinitelyNotNullType,
                is ConeIntersectionType, is ConeFlexibleType, is ConeStubType, is ConeIntegerLiteralType,
                    -> when (type.richErrorDimension(c = context)) {
                    NON_ERROR -> {
                        primaryTypes += type
                        intersectErrors(emptyList())
                    }
                    ERROR if type is ConeClassLikeType -> {
                        primaryTypes += StandardTypes.Nothing
                        intersectErrors([type])
                    }
                    ERROR -> {
                        primaryTypes += StandardTypes.Nothing
                        distributedTypes += type
                    }
                    MIXED -> {
                        primaryTypes += type
                        distributedTypes += type
                    }
                }
            }
        }

        val primaryType = intersectTypes(context, primaryTypes, upperBoundForApproximation)
        // TODO: review
        // `commonErrors` is null if none of `inputTypes` restricts the errors
        val errors = (commonErrors ?: [StandardTypes.RichError]).mapNotNull { error ->
            distributedTypes.fold<ConeKotlinType, ConeKotlinType?>(error) { result, type ->
                result?.let { intersectRichErrorWith(context, result, type) }
            }
        }
        if (errors.isEmpty()) return primaryType
        return ConeTypeUnifier.unify(primaryType, errors, ConeAttributes.Empty, context)
    }

    private fun intersectRichErrorWith(context: ConeTypeContext, richError: ConeKotlinType, type: ConeKotlinType): ConeKotlinType? =
        when {
            AbstractTypeChecker.isSubtypeOf(context, richError, type) -> richError
            !type.mayContainRichError(context, richError, visited = mutableSetOf()) -> null
            else -> intersectTypes(context, [richError, type])
        }

    /**
     * TODO: review
     * Rich error classes are final and have no type arguments, so an intersection of such a class [richError] with a type is empty
     * unless [richError] is a subtype of all its upper bounds.
     * For other kinds of [richError] (`RichError` itself, type parameters), the intersection is conservatively considered non-empty.
     */
    private fun ConeKotlinType.mayContainRichError(
        context: ConeTypeContext,
        richError: ConeKotlinType,
        visited: MutableSet<ConeKotlinType>,
    ): Boolean {
        if (richError !is ConeClassLikeType || richError.classId == StandardClassIds.RichError) return true
        if (AbstractTypeChecker.isSubtypeOf(context, richError, this)) return true
        val upperBounds: Collection<ConeKotlinType> = when (this) {
            is ConeErrorType -> return true
            is ConeClassLikeType, is ConeUnionType, is ConeIntegerLiteralType -> return false
            is ConeFlexibleType -> return upperBound.mayContainRichError(context, richError, visited)
            is ConeDefinitelyNotNullType -> return original.mayContainRichError(context, richError, visited)
            is ConeTypeParameterType -> lookupTag.typeParameterSymbol.resolvedBounds.map { it.coneType }
            is ConeTypeVariableType -> (typeConstructor.originalTypeParameter as? ConeTypeParameterLookupTag)
                ?.typeParameterSymbol?.resolvedBounds?.map { it.coneType }
                ?: return true
            is ConeCapturedType -> constructor.supertypes ?: return true
            is ConeIntersectionType -> intersectedTypes
            is ConeStubType -> return true
        }
        if (!visited.add(this)) return true
        return upperBounds.all { it.mayContainRichError(context, richError, visited) }
    }

    /**
     * TODO: review
     * Simplifies intersections with `NonError` or `RichError` themselves, which are used for obtaining a part of a type:
     *
     * - `String & RichError = Nothing`, `E1 & NonError? = Nothing`: the type has nothing in the requested dimension
     * - `String & NonError? = String`, `E1 & RichError = E1`: the whole type belongs to the requested dimension
     *
     * @return `null` if there's no such component or some of the other types might belong to both dimensions (e.g., `T & NonError?`)
     */
    private fun intersectWithRichErrorDimensionType(
        context: ConeTypeContext,
        inputTypes: List<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType?,
    ): ConeKotlinType? {
        val dimensionType = inputTypes.firstOrNull {
            it is ConeClassLikeType && (it.classId == StandardClassIds.NonError || it.classId == StandardClassIds.RichError)
        } ?: return null
        val requestedDimension = dimensionType.richErrorDimension(c = context)
        val otherTypes = inputTypes.filter { it !== dimensionType }

        var isWholeInRequestedDimension = true
        for (type in otherTypes) {
            // TODO: review
            // What a type variable holds is unknown until it's fixed
            val rigidType = type.lowerBoundIfFlexible()
            if (((rigidType as? ConeDefinitelyNotNullType)?.original ?: rigidType) is ConeTypeVariableType) return null
            when (type.richErrorDimension(c = context)) {
                requestedDimension -> {}
                MIXED -> isWholeInRequestedDimension = false
                else -> {
                    val canBeNull = inputTypes.all { it.canBeNull(context.session) }
                    return if (canBeNull) StandardTypes.NullableNothing else StandardTypes.Nothing
                }
            }
        }
        if (!isWholeInRequestedDimension) return null

        val result = intersectTypes(context, otherTypes, upperBoundForApproximation)
        return if (dimensionType.isMarkedNullable) result else result.makeConeTypeDefinitelyNotNullOrNotNull(context)
    }

    fun intersectTypes(
        context: ConeTypeContext,
        types: Collection<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType? = null,
    ): ConeKotlinType {
        when (types.size) {
            0 -> error("Expected some types")
            1 -> return types.single()
        }

        val inputTypes = mutableListOf<ConeKotlinType>().apply {
            for (inputType in types) {
                if (inputType is ConeIntersectionType) {
                    addAll(inputType.intersectedTypes)
                } else {
                    add(inputType)
                }
            }
        }

        // Note: we aren't sure how to intersect raw & dynamic types properly (see KT-55762)
        if (inputTypes.any { it is ConeFlexibleType } && inputTypes.none { it.isRaw() || it is ConeDynamicType }) {
            // (A..B) & C = (A & C)..(B & C)
            val lowerBound = intersectTypes(context, inputTypes.map { it.lowerBoundIfFlexible() }, upperBoundForApproximation)
            val upperBound = intersectTypes(context, inputTypes.map { it.upperBoundIfFlexible() }, upperBoundForApproximation)
            // Special case - if C is `Nothing?`, then the result is `Nothing!`; but if it is non-null,
            // then this code is unreachable, so it's more useful to do resolution/diagnostics
            // under the assumption that it is purely nullable.
            return if (lowerBound.isNothing) upperBound else coneFlexibleOrSimpleType(context, lowerBound, upperBound, isTrivial = false)
        }
        if (inputTypes.any { it is ConeUnionType }) {
            return intersectTypesWithUnions(context, inputTypes, upperBoundForApproximation)
        }
        intersectWithRichErrorDimensionType(context, inputTypes, upperBoundForApproximation)?.let { return it }

        val isResultNotNullable = inputTypes.any { !it.canBeNull(context.session) }
        val inputTypesMadeNotNullIfNeeded = inputTypes.mapTo(LinkedHashSet()) {
            if (isResultNotNullable) it.makeConeTypeDefinitelyNotNullOrNotNull(context) else it
        }
        if (inputTypesMadeNotNullIfNeeded.size == 1) return inputTypesMadeNotNullIfNeeded.single()

        /*
         * Here we drop types from intersection set for cases like that:
         *
         * interface A
         * interface B : A
         *
         * type = (A & B & ...)
         *
         * We want to drop A from that set, because it's useless for type checking. But in case if
         *   A came from inference and B came from smartcast we want to save both types in intersection
         */
        val resultList = inputTypesMadeNotNullIfNeeded.toMutableList()
        val languageVersionSettings = context.session.languageVersionSettings
        resultList.removeIfNonSingleErrorOrInRelation(languageVersionSettings) { candidate, other -> other.isStrictSubtypeOf(context, candidate) }
        assert(resultList.isNotEmpty()) { "no types left after removing strict supertypes: ${inputTypes.joinToString()}" }

        ConeIntegerLiteralIntersector.findCommonIntersectionType(resultList)?.let { return it }

        resultList.removeIfNonSingleErrorOrInRelation(languageVersionSettings) { candidate, other -> AbstractTypeChecker.equalTypes(context, candidate, other) }
        assert(resultList.isNotEmpty()) { "no types left after removing equal types: ${inputTypes.joinToString()}" }

        @OptIn(DelicateIntersectionConstructor::class)
        return resultList.singleOrNull() ?: ConeIntersectionType(resultList, upperBoundForApproximation)
    }

    private fun MutableCollection<ConeKotlinType>.removeIfNonSingleErrorOrInRelation(
        versionSettings: LanguageVersionSettings,
        predicate: (candidate: ConeKotlinType, other: ConeKotlinType) -> Boolean,
    ) {
        // We skip captured types with recursive supertypes because they can lead to infinite recursion through
        // AbstractTypeChecker.isSubtypeOfForSingleClassifierType calling ConeTypeIntersector.intersectTypes.
        // See compiler/fir/analysis-tests/testData/resolve/inference/capturedTypes/elvisWithDeepGeneric.kt.can-freeze-ide
        // TODO should be removed if KT-82633 is resolved
        fun ConeKotlinType.shouldBeSkipped(): Boolean {
            if (!versionSettings.supportsFeature(LanguageFeature.ChangedIntersectionWithRecursiveCapturedType)) return false
            val capturedType = unwrapToSimpleTypeUsingLowerBound() as? ConeCapturedType ?: return false
            return capturedType.constructor.supertypes?.any { superType ->
                superType.typeArguments.any {
                    it.type?.unwrapToSimpleTypeUsingLowerBound()?.unwrapToSimpleTypeUsingLowerBound() == capturedType
                }
            } == true
        }

        val iterator = iterator()
        while (iterator.hasNext()) {
            val candidate = iterator.next()
            if (candidate is ConeErrorType && size > 1 ||
                !candidate.shouldBeSkipped() && any { other ->
                    other !== candidate && !other.shouldBeSkipped() && predicate(candidate, other)
                }
            ) {
                iterator.remove()
            }
        }
    }

    private fun ConeKotlinType.isStrictSubtypeOf(context: ConeTypeContext, supertype: ConeKotlinType): Boolean =
        AbstractTypeChecker.isSubtypeOf(context, this, supertype) && !AbstractTypeChecker.isSubtypeOf(context, supertype, this)
}
