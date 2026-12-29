/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.types.model.richErrorDimensionKind

/**
 * TODO: review
 * The part of the type that belongs to one of the dimensions of the `NonError` / `RichError` split of the type hierarchy:
 * `this & NonError?` when [isError] is `false`, and `this & RichError` otherwise.
 *
 * - `String` => `String` / `Nothing`
 * - `E1` => `Nothing` / `E1`
 * - `Any?` => `NonError?` / `RichError`
 * - `P | E1 | E2` => the part of `P` / the part of `P` together with `E1 | E2`
 * - `T`, when it might hold both non-errors and rich errors => [ConeErrornessDimensionType]
 */
fun ConeKotlinType.errornessDimensionSlice(isError: Boolean, context: ConeTypeContext): ConeKotlinType {
    return when (val type = fullyExpandedType(context.session)) {
        is ConeFlexibleType -> {
            // TODO: review
            // The rich error slice is never flexible: the bounds of a flexible type differ in nullability, mutability or rawness,
            // and none of that changes the rich errors that the type holds, as `null` is not one of them.
            // It's the slice of the upper bound, as it's the bound that holds rich errors in the case of `dynamic`.
            if (isError) return type.upperBound.errornessDimensionSlice(isError = true, context)
            val lowerBound = type.lowerBound.errornessDimensionSlice(isError, context)
            val upperBound = type.upperBound.errornessDimensionSlice(isError, context)
            if (lowerBound == upperBound) lowerBound else coneFlexibleOrSimpleType(context, lowerBound, upperBound, isTrivial = false)
        }
        is ConeUnionType -> {
            // TODO: review
            // Only the first component might hold non-errors, whatever it is: its non-error part is `Nothing` if it's a rich error
            val partOfFirst = type.components.first().errornessDimensionSlice(isError, context)
            if (!isError) return partOfFirst
            // TODO: review
            // An error component might be flexible too, e.g., `E1!`, and it holds the same rich errors as its lower bound
            val errorComponents = type.components.drop(1).map { it.lowerBoundIfFlexible() }
            ConeTypeUnionizer.unionizeNormalized(
                [StandardTypes.Nothing, partOfFirst] + errorComponents, ConeAttributes.Empty, context,
            )
        }
        // TODO: review
        // `null` belongs to the non-error part, so the other part of a part is always empty
        is ConeErrornessDimensionType -> if (type.isError == isError) type else StandardTypes.Nothing
        is ConeDefinitelyNotNullType -> when (type.richErrorDimensionKind(c = context)) {
            // TODO: review
            // `null` is the only non-error that `F : E1?` holds, so `F & Any` is its own rich error slice
            ERROR -> if (isError) type else StandardTypes.Nothing
            else -> {
                val originalPart = type.original.errornessDimensionSlice(isError, context)
                if (isError) originalPart else originalPart.makeConeTypeDefinitelyNotNullOrNotNull(context)
            }
        }
        is ConeIntersectionType -> when (type.richErrorDimensionKind(c = context)) {
            MIXED ->
                ConeTypeIntersector.intersectTypes(context, type.intersectedTypes.map { it.errornessDimensionSlice(isError, context) })
            else -> type.errornessDimensionSliceOfSimpleType(isError, context)
        }
        // TODO: review
        // What a type variable holds is unknown until it's fixed, so its slices are not defined.
        // They are not needed: a type variable as a subtype of a union just gets the union as its upper constraint.
        is ConeTypeVariableType ->
            error("The slice of a type variable is not defined until it's fixed: $type")
        is ConeClassLikeType, is ConeTypeParameterType, is ConeCapturedType, is ConeStubType, is ConeIntegerLiteralType ->
            type.errornessDimensionSliceOfSimpleType(isError, context)
    }
}

@OptIn(DelicateErrornessDimensionConstructor::class)
private fun ConeSimpleKotlinType.errornessDimensionSliceOfSimpleType(isError: Boolean, context: ConeTypeContext): ConeKotlinType {
    // TODO: review
    // `E1?` is effectively `Nothing? | E1`, and `null` belongs to the non-error part
    val isMarkedNullable = isMarkedNullable
    val notNullType = if (isMarkedNullable) withNullability(false, context) else this
    return when (notNullType.richErrorDimensionKind(c = context)) {
        NON_ERROR -> if (isError) StandardTypes.Nothing else this
        ERROR -> when {
            isError -> notNullType
            isMarkedNullable -> StandardTypes.NullableNothing
            else -> StandardTypes.Nothing
        }
        MIXED -> when {
            // TODO: review
            // The only class that has both parts is `Any`
            this is ConeClassLikeType -> when {
                isError -> StandardTypes.RichError
                isMarkedNullable -> StandardTypes.NullableNonError
                else -> StandardTypes.NullableNonError.withNullability(false, context)
            }
            else -> ConeErrornessDimensionType(if (isError) notNullType else this, isError)
        }
    }
}

/**
 * TODO: review
 * `X` for `X & NonError?` and `X & RichError`, `X & Any` for `(X & NonError?) & Any`, and `null` for other types.
 */
fun ConeKotlinType.originalOfErrornessDimension(context: ConeTypeContext): ConeKotlinType? {
    return when (this) {
        is ConeErrornessDimensionType -> original
        is ConeDefinitelyNotNullType ->
            (original as? ConeErrornessDimensionType)?.original?.makeConeTypeDefinitelyNotNullOrNotNull(context)
        else -> null
    }
}

/**
 * TODO: review
 * The same parts of the supertypes of [ConeErrornessDimensionType.original].
 * The nullability of the part is not taken into account, as for supertypes of other type constructors.
 *
 * Note that [ConeErrornessDimensionType.original] is a supertype of the part too, but it's not there: it gives nothing
 * besides its own supertypes to the clients that look for the members or the classes of the part.
 * See [ConeTypeContext.supertypes] for the supertypes of the part as a type constructor.
 */
fun ConeErrornessDimensionType.supertypes(context: ConeTypeContext): List<ConeKotlinType> {
    return ConeErrornessDimensionTypeConstructor(original.getConstructor(), isError).supertypesBesidesOriginal(context)
}

/**
 * TODO: review
 * The same parts of the supertypes of [ConeErrornessDimensionTypeConstructor.originalConstructor],
 * see [ConeErrornessDimensionType.supertypes].
 */
fun ConeErrornessDimensionTypeConstructor.supertypesBesidesOriginal(context: ConeTypeContext): List<ConeKotlinType> {
    val originalSupertypes = with(context) { originalConstructor.supertypes() }
    if (originalSupertypes.isEmpty()) return [if (isError) StandardTypes.RichError else StandardTypes.NullableNonError]
    return originalSupertypes.map { it.errornessDimensionSlice(isError, context) }
}

/**
 * TODO: review
 * The type of [ConeErrornessDimensionTypeConstructor.originalConstructor], i.e., `X` for the type constructor of `X & NonError?`
 * or `X & RichError`. See [ConeErrornessDimensionType] for the types that might be an original.
 */
fun ConeErrornessDimensionTypeConstructor.originalType(
    isMarkedNullable: Boolean = false,
    attributes: ConeAttributes = ConeAttributes.Empty,
): ConeSimpleKotlinType {
    return when (val constructor = originalConstructor) {
        is ConeTypeParameterLookupTag -> ConeTypeParameterType(constructor, isMarkedNullable, attributes)
        is ConeCapturedTypeConstructor -> ConeCapturedType(isMarkedNullable, constructor, attributes)
        is ConeTypeVariableTypeConstructor -> ConeTypeVariableType(isMarkedNullable, constructor, attributes)
        is ConeStubTypeConstructor -> ConeStubTypeForTypeVariableInSubtyping(constructor, isMarkedNullable)
        else -> error("Unexpected original type constructor of ConeErrornessDimensionType: $constructor")
    }
}

/**
 * TODO: review
 * The intersection type that the part denotes, i.e., `original & NonError?` or `original & RichError`.
 * It's supposed to be used only for presenting the type by the clients that have no notion of such parts,
 * as [ConeTypeIntersector] would turn it back to [ConeErrornessDimensionType].
 */
@OptIn(DelicateIntersectionConstructor::class)
fun ConeErrornessDimensionType.toIntersectionType(): ConeIntersectionType {
    val dimensionType = if (isError) StandardTypes.RichError else StandardTypes.NullableNonError
    return ConeIntersectionType([original, dimensionType], upperBoundForApproximation = null)
}
