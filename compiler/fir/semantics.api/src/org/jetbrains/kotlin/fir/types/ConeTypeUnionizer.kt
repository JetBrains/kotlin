/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError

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
            1 -> return flattened.single().let { it.withAttributes(it.attributes.add(attributes)) }
        }

        val unionType = ConeUnionType(flattened.toList(), attributes)

        for ([index, component] in flattened.withIndex()) {
            if (index > 0 && component is ConeErrorType) {
                return ConeErrorType(component.diagnostic, delegatedType = unionType)
            }
        }

        return unionType
    }

    private fun MutableList<ConeKotlinType>.addFlattened(component: ConeKotlinType, typeContext: ConeTypeContext) {
        if (component is ConeUnionType) {
            val filteredAttributes = component.attributes.removeIf { it is ConeAttributeWithConeType }
            for (nestedComponent in component.components) {
                // According to ConeUnionType contract, components cannot be union types themselves.
                add(nestedComponent.withAttributes(nestedComponent.attributes.add(filteredAttributes)))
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
    val first = components.first()
    if (first.isBoundedByRichErrorIgnoringNullability(session)) {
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
    val errorComponents = if (components.first().isBoundedByRichErrorIgnoringNullability(session)) components else components.drop(1)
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
