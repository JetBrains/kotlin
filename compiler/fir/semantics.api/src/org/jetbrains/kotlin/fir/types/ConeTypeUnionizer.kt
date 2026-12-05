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
     * - Duplicate components are removed.
     * - If only one component remains, it's returned instead of a union type.
     * - If any component except the first one is an error type, the union is wrapped into an error type.
     *
     * `Nothing` is neither removed nor added, this means multiple representations of the same type are possible, e.g.
     * `Nothing | MyError | MyOtherError` and `MyError | MyOtherError` or
     * `Nothing? | MyError | MyOtherError` and `MyError? | MyOtherError`.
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
        val flattened = LinkedHashSet<ConeKotlinType>()
        for (component in components) {
            flattened.addFlattened(component, typeContext)
        }

        when (flattened.size) {
            0 -> return StandardTypes.Nothing.withAttributes(attributes)
            1 -> return flattened.single().withAttributes(attributes)
        }

        val unionType = ConeUnionType(flattened, attributes)

        for ([index, component] in flattened.withIndex()) {
            if (index > 0 && component is ConeErrorType) {
                return ConeErrorType(component.diagnostic, delegatedType = unionType)
            }
        }

        return unionType
    }

    private fun LinkedHashSet<ConeKotlinType>.addFlattened(component: ConeKotlinType, typeContext: ConeTypeContext) {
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
 * If the union type has no non-error component, returns `Nothing` with the nullability of the first component,
 * e.g., `Nothing?` for `E1? | E2`.
 */
fun ConeUnionType.nonErrorComponent(session: FirSession): ConeKotlinType {
    val first = components.first()
    if (first.isBoundedByRichErrorIgnoringNullability(session)) {
        return when {
            first.hasFlexibleMarkedNullability -> StandardTypes.Nothing.toTrivialFlexibleType(session.typeContext)
            else -> StandardTypes.nothing(first.isMarkedNullable)
        }
    }
    return first
}

/**
 * Returns the non-error component of the union type, e.g., `String?` for `String? | E1 | E2`.
 * If the union type has no non-error component, returns `Nothing` with the nullability of the first component,
 * e.g., `Nothing?` for `E1? | E2`.
 */
context(sessionHolder: SessionHolder)
fun ConeUnionType.nonErrorComponent(): ConeKotlinType {
    return nonErrorComponent(session = sessionHolder.session)
}

/**
 * Returns the non-nullable error components of the union type, e.g., `[E1, E2]` for `String? | E1 | E2` and `E1? | E2?`.
 */
fun ConeUnionType.errorComponents(session: FirSession): List<ConeKotlinType> {
    val errorComponents = if (components.first().isBoundedByRichErrorIgnoringNullability(session)) components else components.drop(1)
    return errorComponents.map { it.withNullability(false, session.typeContext) }
}

/**
 * Returns the non-nullable error components of the union type, e.g., `[E1, E2]` for `String? | E1 | E2` and `E1? | E2?`.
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
