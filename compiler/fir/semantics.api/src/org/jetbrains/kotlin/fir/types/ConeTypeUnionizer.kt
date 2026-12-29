/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.TypeCheckerState

object ConeTypeUnionizer {
    /**
     * Creates a union type from the given [components] in their order.
     *
     * - Nested union types are flattened, flexible types with union bounds are converted to union types with flexible components.
     * - If only one component remains, it's returned instead of a union type.
     * - If any component except the first one is an error type, the union is wrapped into an error type.
     *
     * `Nothing` is neither removed nor added, this means multiple representations of the same type are possible, e.g.
     * `Nothing | MyError | MyOtherError` and `MyError | MyOtherError` or
     * `Nothing? | MyError | MyOtherError` and `MyError? | MyOtherError`.
     *
     * Duplicate components aren't removed either, e.g. `MyError | MyError | MyOtherError` and `MyError | MyOtherError`
     * are different representations of the same type.
     *
     * The well-formedness of the resulting union type is not checked.
     * It's checked by `FirResolvedUnionTypeRefChecker` for explicitly written union types.
     */
    @OptIn(DelicateUnionConstructor::class)
    fun unionize(
        components: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        val flattened = mutableListOf<ConeKotlinType>()
        for (component in components) {
            flattened.addFlattened(component, typeContext)
        }

        when (flattened.size) {
            0 -> return StandardTypes.Nothing.withAttributes(attributes)
            1 -> return flattened.single().withAttributes(attributes)
        }

        val unionType = ConeUnionType(flattened.toList(), attributes)

        for ([index, component] in flattened.withIndex()) {
            if (index > 0 && component is ConeErrorType) {
                return ConeErrorType(component.diagnostic, delegatedType = unionType)
            }
        }

        return unionType
    }

    /**
     * TODO: review
     * Creates a union type from the given [components] for the type inference.
     * Unlike the result of [unionize], it's normalized:
     *
     * - `Nothing` among the error components is dropped. It might come after substituting a type parameter bounded by `RichError`
     *   with an inferred `Nothing` type argument, i.e. when there are no errors.
     * - Duplicate error components are dropped. The ones without a lookup tag (e.g., type variables) are only deduplicated
     *   among themselves.
     * - `Nothing` as the non-error component is dropped.
     * - The error components are dropped when the non-error component is `Any`, as it holds all the rich errors.
     *   `NonError | RichError` is `Any` too.
     * - The error components that are covered by the rest of the union are dropped, see [dropCoveredErrors].
     * - `X & NonError? | R1 | .. | Rn` is replaced with `X | R1 | .. | Rn` when `X & RichError <: R1 | .. | Rn`.
     *   `X` is `X & NonError? | X & RichError`, so adding `X & RichError` to the union changes nothing in that case:
     *   `F & NonError? | F & RichError | E2 = F | E2`. Otherwise, `X` would bring the rich errors that the union doesn't have.
     *
     * The same union is given for the same set of values whatever way it's built:
     * by the substitution of type variables, by the common supertype, or by the intersection of types.
     */
    fun unionizeNormalized(
        components: List<ConeKotlinType>,
        attributes: ConeAttributes,
        typeContext: ConeTypeContext,
    ): ConeKotlinType {
        // TODO: review
        // It flattens the nested unions. There's nothing to normalize if it's a single component or an error type.
        val union = unionize(components, attributes, typeContext)
        if (union !is ConeUnionType) return union

        val session = typeContext.session

        // TODO: review
        // A union might hold a type variable when only some variables of a constraint are fixed: `Mv <: Tv | Ev` becomes
        // `Mv <: Tv | E1` once `Ev` is fixed (see partiallyFixedUnion.kt). The dimension of a type variable is not defined until
        // it's fixed, so the first component stays where it is then, and the rest are the errors, as they are for any union.
        val first = union.components.first()
        val isFirstTypeVariable = first.unwrapToSimpleTypeUsingLowerBound() is ConeTypeVariableType
        val isFirstBoundedByRichError = !isFirstTypeVariable && first.isBoundedByRichErrorIgnoringNullability(session)
        var nonError = union.nonErrorComponent(session, isFirstBoundedByRichError)
        if (nonError.isAnyOrNullableAny) return nonError.withAttributes(attributes)
        var errors = union.errorComponents(session, isFirstBoundedByRichError)
            .filterNot { it.isNothing }.distinctBy { it.lookupTagIfAny ?: it }

        // TODO: review
        // `RichError` covers all other errors
        errors.firstOrNull { it.isRichErrorItself() }?.let { richError ->
            if (nonError is ConeClassLikeType && nonError.classId == StandardClassIds.NonError) {
                return (if (nonError.isMarkedNullable) StandardTypes.NullableAny else StandardTypes.Any).withAttributes(attributes)
            }
            errors = [richError]
        }

        // TODO: review
        // The rest is about the subtyping between the components, and it's only non-class ones that might be subtypes of others:
        // a rich error class is final, so it's a subtype of `RichError` and itself only, and both cases are processed above
        val originalOfNonError = nonError.originalOfErrornessDimension(typeContext)
        if (errors.isNotEmpty() && (originalOfNonError != null || errors.any { it !is ConeClassLikeType })) {
            // TODO: review
            // The subtyping is not defined for type variables out of their constraint system, so only the trivial case is covered
            // when the union holds some, e.g., `String | Ev` for `Mv <: Tv | Ev` once `Tv` is fixed (see partiallyFixedUnion.kt)
            val isSubtypingAvailable = union.components.none { component -> component.contains { it is ConeTypeVariableType } }
            val typeCheckerState = typeContext.newTypeCheckerState(errorTypesEqualToAnything = false, stubTypesEqualToAnything = false)
            if (isSubtypingAvailable) {
                errors = dropCoveredErrors(errors, typeCheckerState, typeContext)
            }

            if (originalOfNonError != null) {
                val richErrorsOfOriginal = originalOfNonError.errornessDimensionSlice(isError = true, typeContext)
                val isCovered = richErrorsOfOriginal in errors || isSubtypingAvailable && AbstractTypeChecker.isSubtypeOf(
                    typeCheckerState, richErrorsOfOriginal, unionize(errors, ConeAttributes.Empty, typeContext),
                )
                if (isCovered) {
                    nonError = originalOfNonError
                    errors -= richErrorsOfOriginal
                }
            }

            // TODO: review
            // A non-class error might be a subtype of the non-error component, e.g., `X & RichError` is a subtype of `X`
            if (isSubtypingAvailable && !nonError.isNothing) {
                errors = errors.filterNot { it !is ConeClassLikeType && AbstractTypeChecker.isSubtypeOf(typeCheckerState, it, nonError) }
            }
        }

        val normalizedComponents = if (nonError.isNothing) errors else [nonError] + errors
        // TODO: review
        // In most cases, there's nothing to normalize
        if (normalizedComponents == union.components) return union
        return unionize(normalizedComponents, attributes, typeContext)
    }

    private fun ConeKotlinType.isRichErrorItself(): Boolean {
        return this is ConeClassLikeType && classId == StandardClassIds.RichError
    }

    /**
     * TODO: review
     * Leaves the smallest subset of the error components, i.e., drops the ones that are covered by the rest:
     * `[L, E1, E2]` => `[E1, E2]` for `L : E1 | E2`.
     *
     * Only a non-class error might be covered, as a rich error class is a subtype of `RichError` and itself only.
     *
     * An error is checked against the ones that are not dropped by that moment. Subtyping is transitive, so the dropped ones
     * remain covered whatever is dropped after them, and the order of [errors] matters only for which of the equal types stays.
     * E.g., `[F, E1, E2, E3, H]` => `[E1, E2, E3]` for `F : E1 | E2` and `H : F | E3`: `F` is dropped first, and then `H` is still
     * covered by `E1 | E2 | E3` through its bound `F | E3`.
     */
    private fun dropCoveredErrors(
        errors: List<ConeKotlinType>,
        typeCheckerState: TypeCheckerState,
        typeContext: ConeTypeContext,
    ): List<ConeKotlinType> {
        val result = errors.toMutableList()
        for (error in errors) {
            if (error is ConeClassLikeType) continue
            val otherErrors = result.filter { it !== error }
            if (otherErrors.isEmpty()) break
            if (AbstractTypeChecker.isSubtypeOf(typeCheckerState, error, unionize(otherErrors, ConeAttributes.Empty, typeContext))) {
                result.remove(error)
            }
        }
        return result
    }

    private fun MutableList<ConeKotlinType>.addFlattened(component: ConeKotlinType, typeContext: ConeTypeContext) {
        if (component is ConeUnionType) {
            val filteredAttributes = component.attributes.removeIf { it is ConeAttributeWithConeType }
            for (nestedComponent in component.components) {
                // According to ConeUnionType contract, components cannot be union types themselves.
                add(nestedComponent.withAttributes(filteredAttributes))
            }
            return
        }

        if (component is ConeFlexibleType && component.lowerBound is ConeUnionType) {
            val lowerBound = component.lowerBound as ConeUnionType
            val upperBound = component.upperBound
            check(upperBound is ConeUnionType) { "Lower bound is a union type but upper bound isn't: $component" }
            add(coneFlexibleOrSimpleType(typeContext, lowerBound.components.first(), upperBound.components.first(), component.isTrivial))
            lowerBound.components.drop(1).forEach(::add)
            return
        }

        add(component)
    }
}

private fun ConeKotlinType.isBoundedByRichErrorIgnoringNullability(session: FirSession): Boolean {
    return withNullability(false, session.typeContext).isBoundedByRichError(session)
}

/**
 * Returns the non-error component of the union type, e.g., `String?` for `String? | E1 | E2`.
 *
 * If the first component is a nullable or flexible error component,
 * returns `Nothing` with the nullability and attributes of the first component,
 * except attributes with cone types like type alias abbreviations, e.g., `@A Nothing?` for `@A E1? | E2`.
 *
 * If the first component is a non-nullable error component, returns `Nothing`.
 */
fun ConeUnionType.nonErrorComponent(session: FirSession): ConeKotlinType {
    return nonErrorComponent(session, components.first().isBoundedByRichErrorIgnoringNullability(session))
}

// TODO: review
// Whether the first component is a rich error is found once by the callers that need both the non-error and the error components
private fun ConeUnionType.nonErrorComponent(session: FirSession, isFirstBoundedByRichError: Boolean): ConeKotlinType {
    val first = components.first()
    if (isFirstBoundedByRichError) {
        // Attributes with cone types (e.g., abbreviations) refer to the error component and don't apply to `Nothing`.
        val attributes = first.attributes.removeIf { it is ConeAttributeWithConeType }
        return when {
            first.hasFlexibleMarkedNullability ->
                StandardTypes.Nothing.toTrivialFlexibleType(session.typeContext).withAttributes(attributes)
            first.isMarkedNullable -> StandardTypes.NullableNothing.withAttributes(attributes)
            else -> StandardTypes.Nothing
        }
    }
    return first
}

/**
 * Returns the non-error component of the union type, e.g., `String?` for `String? | E1 | E2`.
 *
 * If the first component is a nullable or flexible error component,
 * returns `Nothing` with the nullability and attributes of the first component,
 * except attributes with cone types like type alias abbreviations, e.g., `@A Nothing?` for `@A E1? | E2`.
 *
 * If the first component is a non-nullable error component, returns `Nothing`.
 */
context(sessionHolder: SessionHolder)
fun ConeUnionType.nonErrorComponent(): ConeKotlinType {
    return nonErrorComponent(session = sessionHolder.session)
}

/**
 * Returns the non-nullable error components of the union type, e.g., `[E1, E2]` for `String? | E1 | E2` and `E1? | E2?`.
 *
 * Duplicate components are kept, e.g., `[E1, E1, E2]` for `E1? | E1 | E2`.
 */
fun ConeUnionType.errorComponents(session: FirSession): List<ConeKotlinType> {
    return errorComponents(session, components.first().isBoundedByRichErrorIgnoringNullability(session))
}

private fun ConeUnionType.errorComponents(session: FirSession, isFirstBoundedByRichError: Boolean): List<ConeKotlinType> {
    val errorComponents = if (isFirstBoundedByRichError) components else components.drop(1)
    return errorComponents.map { it.withNullability(false, session.typeContext) }
}

/**
 * Returns the non-nullable error components of the union type, e.g., `[E1, E2]` for `String? | E1 | E2` and `E1? | E2?`.
 *
 * Duplicate components are kept, e.g., `[E1, E1, E2]` for `E1? | E1 | E2`.
 */
context(sessionHolder: SessionHolder)
fun ConeUnionType.errorComponents(): List<ConeKotlinType> {
    return errorComponents(session = sessionHolder.session)
}

/**
 * Returns [nonErrorComponent] if this is a union type, otherwise returns this type.
 */
fun ConeKotlinType.nonErrorComponentIfUnion(session: FirSession): ConeKotlinType {
    return if (this is ConeUnionType) nonErrorComponent(session) else this
}

/**
 * Returns [nonErrorComponent] if this is a union type, otherwise returns this type.
 */
context(sessionHolder: SessionHolder)
fun ConeKotlinType.nonErrorComponentIfUnion(): ConeKotlinType {
    return nonErrorComponentIfUnion(session = sessionHolder.session)
}
