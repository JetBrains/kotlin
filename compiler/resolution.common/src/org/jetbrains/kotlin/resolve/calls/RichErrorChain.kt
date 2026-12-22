/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.resolve.calls

import org.jetbrains.kotlin.types.model.*

/**
 * TODO: review
 * A step in the chain of supertypes of the rich error part of some type: `head & RichError | richErrors`.
 *
 * For `H : F | E2` and `F : CharSequence | E1`, the chain is `H & RichError`, `F & RichError | E2`, `E1 | E2`.
 *
 * @property head the type which rich error part is the only non-trivial component, or `null` for the last link of the chain
 */
class RichErrorChainLink(val head: RigidTypeMarker?, val richErrors: List<RigidTypeMarker>)

/**
 * TODO: review
 * The chain of supertypes of the rich error part of [head], see [RichErrorChainLink].
 * It ends with the link that has only rich error classes, i.e., the rich errors that [head] is bounded with.
 *
 * Only the first supertype is used on each step, as normally there's no more than one supertype that might hold rich errors.
 */
context(c: TypeSystemTypeFactoryContext)
fun richErrorChain(head: RigidTypeMarker): List<RichErrorChainLink> {
    val result = mutableListOf<RichErrorChainLink>()
    val richErrors = mutableListOf<RigidTypeMarker>()
    var currentHead: RigidTypeMarker? = head.originalIfDefinitelyRichError()
    while (currentHead != null) {
        result += RichErrorChainLink(currentHead, richErrors.toList())
        // TODO: review
        // A type with no supertypes known (e.g., a type variable) might hold any rich error, as `Any?` does
        val supertype = currentHead.typeConstructor().supertypes().firstOrNull() ?: c.nullableAnyType()
        currentHead = headOfNextRichErrorChainLink(supertype.lowerBoundIfFlexible(), richErrors)
    }
    result += RichErrorChainLink(head = null, richErrors)
    return result
}

/**
 * TODO: review
 * @return the type which rich error part is the non-trivial component of [supertype], or `null` if there's no such
 */
context(c: TypeSystemTypeFactoryContext)
private fun headOfNextRichErrorChainLink(supertype: RigidTypeMarker, richErrors: MutableList<RigidTypeMarker>): RigidTypeMarker? {
    val supertypeConstructor = supertype.typeConstructor()
    supertypeConstructor.getNonErrorComponentOfUnion()?.let { primaryType ->
        val errorComponents = supertypeConstructor.getErrorComponentsOfUnion().map { it.lowerBoundIfFlexible() }
        headOfNextRichErrorChainLink(primaryType.lowerBoundIfFlexible(), richErrors)?.let { head ->
            richErrors += errorComponents
            return head
        }
        // TODO: review
        // When the non-error component gives no head, the first non-class error component becomes it:
        // `F` in `F | E3` for `F : E1 | E2`, where the non-error component is `Nothing`
        val errorHead = errorComponents.firstOrNull { !it.isClassType() }
        richErrors += errorComponents.filter { it !== errorHead }
        return errorHead?.originalIfDefinitelyRichError()
    }

    return when {
        supertype.richErrorDimensionKind() == NON_ERROR -> null
        !supertype.isClassType() -> supertype.originalIfDefinitelyRichError()
        else -> {
            richErrors += when {
                supertype.typeConstructor().isAnyConstructor() -> c.richErrorType()
                // Convert E1? to E1
                else -> supertype.withNullability(false)
            }
            null
        }
    }
}

/**
 * TODO: review
 * `X` for `X & RichError`, otherwise the type itself.
 * The heads of the chain links are compared by their type constructors, so `F & RichError` should give the same chain as `F`.
 */
context(c: TypeSystemContext)
private fun RigidTypeMarker.originalIfDefinitelyRichError(): RigidTypeMarker {
    return originalOfErrornessDimension(isError = true) ?: this
}

/**
 * TODO: review
 * `X` for `X & RichError` when [isError] is `true`, and for `X & NonError?` otherwise. `null` for other types.
 */
context(c: TypeSystemContext)
private fun RigidTypeMarker.originalOfErrornessDimension(isError: Boolean): RigidTypeMarker? {
    val origin = typeConstructor().getOriginalOfErrornessDimension() ?: return null
    if ((richErrorDimensionKind() == ERROR) != isError) return null
    return if (isDefinitelyNotNullType()) origin.makeDefinitelyNotNullOrNotNull() else origin
}
