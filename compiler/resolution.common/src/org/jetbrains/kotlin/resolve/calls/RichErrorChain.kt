/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.resolve.calls

import org.jetbrains.kotlin.types.model.*

/**
 * TODO: review
 * The chain of supertypes of the rich error part of some type. Each of them is `head & RichError | E1 | ..`, and the next one
 * is got by replacing the head with its bound, until there's no head left.
 *
 * For `H : F | E2` and `F : CharSequence | E1`, the supertypes are `H & RichError`, `F & RichError | E2`, `E1 | E2`.
 * So the heads are `H` with no rich errors and `F` with one, and [richErrors] are `[E2, E1]`.
 *
 * @property heads the heads of the supertypes, starting with the type itself
 * @property richErrors the rich errors gathered through the whole chain, i.e., the ones that the type is bounded with.
 * The supertype of a head has only the first [RichErrorChainHead.richErrorsCount] of them.
 */
class RichErrorChain(val heads: List<RichErrorChainHead>, val richErrors: List<RigidTypeMarker>)

/**
 * TODO: review
 * @property type the type which rich error part is the only non-trivial component of a supertype of the chain
 * @property richErrorsCount the number of rich errors gathered on the way to the head, see [RichErrorChain.richErrors]
 */
class RichErrorChainHead(val type: RigidTypeMarker, val richErrorsCount: Int)

/**
 * TODO: review
 * The chain of supertypes of the rich error part of [type], see [RichErrorChain].
 *
 * Only the first supertype is used on each step, as normally there's no more than one supertype that might hold rich errors.
 * So an intersection type, like `R & (E1 | E2)`, is represented by its first component, and the rich errors that the other
 * components are bounded with are not taken into account.
 */
context(c: TypeSystemTypeFactoryContext)
fun richErrorChain(type: RigidTypeMarker): RichErrorChain {
    val heads = mutableListOf<RichErrorChainHead>()
    val richErrors = mutableListOf<RigidTypeMarker>()
    var currentHead: RigidTypeMarker? = type.originalIfDefinitelyRichError()
    while (currentHead != null) {
        heads += RichErrorChainHead(currentHead, richErrors.size)
        // TODO: review
        // A type with no supertypes known (e.g., a type variable) might hold any rich error, as `Any?` does
        val supertype = currentHead.typeConstructor().supertypes().firstOrNull() ?: c.nullableAnyType()
        currentHead = nextHeadOfRichErrorChain(supertype.lowerBoundIfFlexible(), richErrors)
    }
    return RichErrorChain(heads, richErrors)
}

/**
 * TODO: review
 * @return the type which rich error part is the non-trivial component of [supertype], or `null` if there's no such
 */
context(c: TypeSystemTypeFactoryContext)
private fun nextHeadOfRichErrorChain(supertype: RigidTypeMarker, richErrors: MutableList<RigidTypeMarker>): RigidTypeMarker? {
    val supertypeConstructor = supertype.typeConstructor()
    if (supertypeConstructor.isUnion()) {
        val components = supertypeConstructor.getUnionComponents().map { it.lowerBoundIfFlexible() }
        val otherComponents = components.drop(1)
        nextHeadOfRichErrorChain(components.first(), richErrors)?.let { head ->
            richErrors += otherComponents
            return head
        }
        // TODO: review
        // When the first component gives no head, the first non-class one among the others becomes it:
        // `R` in `String | R | E3` for `R : RichError`
        val errorHead = otherComponents.firstOrNull { !it.isClassType() }
        richErrors += otherComponents.filter { it !== errorHead }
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
 * `X` for `X & RichError`, otherwise the type itself, including `X & NonError?`.
 * The heads of the chains are compared by their type constructors, so `F & RichError` should give the same chain as `F`.
 */
context(c: TypeSystemContext)
private fun RigidTypeMarker.originalIfDefinitelyRichError(): RigidTypeMarker {
    val original = getOriginalOfErrornessDimension() ?: return this
    return if (richErrorDimensionKind() == ERROR) original else this
}
