/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.symbolProviders

import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirSession
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.toClassSymbol
import org.jetbrains.kotlin.fir.scopes.ConeSubstitutionScopeKey
import org.jetbrains.kotlin.fir.scopes.SubstitutionScopeKeyFactory
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.ConeClassLikeLookupTag
import org.jetbrains.kotlin.fir.types.ConeFlexibleType
import org.jetbrains.kotlin.fir.types.ConeErrornessDimensionType
import org.jetbrains.kotlin.fir.types.ConeIntersectionType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeUnionType
import org.jetbrains.kotlin.fir.types.classLikeLookupTagIfAny
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.lowerBoundIfFlexible
import org.jetbrains.kotlin.fir.types.type
import org.jetbrains.kotlin.fir.types.typeAnnotations

/**
 * An LL-specific [SubstitutionScopeKeyFactory] that includes type annotation lookup tags in the substitution scope cache key.
 *
 * [ConeLookupTagBasedType][org.jetbrains.kotlin.fir.types.ConeLookupTagBasedType] equality intentionally ignores type annotations
 * (the compiler treats `Foo<String>` and `Foo<@Anno String>` as equivalent for almost all purposes). The default
 * [SubstitutionScopeKeyFactory.Default] therefore produces the same key for both, causing the scope cache in `scopeForClassImpl` to return
 * a stale scope when a declaration is first analyzed through one dispatch receiver and then through another with different type annotations.
 * This factory extends the key with the annotation lookup tags and their positions in the type argument tree to prevent such cache hits.
 *
 * Known limitation: Annotation arguments are not included in the key because they are only resolved at the
 * [ANNOTATION_ARGUMENTS][org.jetbrains.kotlin.fir.declarations.FirResolvePhase.ANNOTATION_ARGUMENTS] phase. Scope lookups happen
 * earlier, so argument values are unavailable.
 */
@LLFirInternals
class LLSubstitutionScopeKeyFactory(private val session: LLFirSession) : SubstitutionScopeKeyFactory {
    override fun createKey(
        substitutor: ConeSubstitutor,
        dispatchReceiverLookupTag: ConeClassLikeLookupTag,
        memberOwnerLookupTag: ConeClassLikeLookupTag,
        memberOwnerClass: FirClassSymbol<*>?,
        isFromExpectClass: Boolean
    ): ConeSubstitutionScopeKey {
        return LLConeSubstitutionScopeKey(
            dispatchReceiverLookupTag,
            isFromExpectClass,
            substitutor,
            memberOwnerLookupTag,
            computePlacedAnnotations(substitutor, memberOwnerLookupTag, memberOwnerClass),
        )
    }

    private data class LLConeSubstitutionScopeKey(
        override val lookupTag: ConeClassLikeLookupTag,
        override val isFromExpectClass: Boolean,
        override val substitutor: ConeSubstitutor,
        override val derivedClassLookupTag: ConeClassLikeLookupTag?,
        val derivedTypeAnnotations: List<TypeArgumentAnnotation>,
    ) : ConeSubstitutionScopeKey()

    /**
     * Computes the annotations reachable from the substituted type arguments of [memberOwnerLookupTag], along with their positions in the
     * type argument tree. Returns an empty list quickly when no annotations are present.
     */
    private fun computePlacedAnnotations(
        substitutor: ConeSubstitutor,
        memberOwnerLookupTag: ConeClassLikeLookupTag,
        memberOwnerClass: FirClassSymbol<*>?,
    ): List<TypeArgumentAnnotation> {
        val memberOwnerClass = memberOwnerClass
            ?: memberOwnerLookupTag.toClassSymbol(session)
            ?: return emptyList()

        if (memberOwnerClass.typeParameterSymbols.isEmpty()) {
            return emptyList()
        }

        val substitutedTypes = memberOwnerClass.typeParameterSymbols
            .map { substitutor.substituteOrNull(it.toConeType()) }

        return collectPlacedAnnotations(substitutedTypes)
    }

    fun collectPlacedAnnotations(types: List<ConeKotlinType?>): List<TypeArgumentAnnotation> {
        if (types.none { it != null && isAnnotated(it) }) {
            return emptyList()
        }

        val result = ArrayList<TypeArgumentAnnotation>()
        val stack = Stack()
        for ([index, type] in types.withIndex()) {
            if (type == null) {
                continue
            }

            stack.push(index)
            try {
                recordAnnotations(type, stack, result)
            } finally {
                stack.pop(index)
            }
        }

        assert(result.isNotEmpty()) { "Result is inconsistent with 'isAnnotated()'" }
        return result
    }

    /**
     * Fast pre-check: returns `true` if [type] or any of its nested type arguments carry at least one annotation.
     * Used to avoid allocations in [collectPlacedAnnotations] when the common case of no annotations applies
     * (type annotations are very rare).
     */
    private fun isAnnotated(type: ConeKotlinType): Boolean {
        if (type.typeAnnotations.isNotEmpty()) {
            return true
        }

        type.forEachNestedType { _, nestedType ->
            if (isAnnotated(nestedType)) {
                return true
            }
        }

        return false
    }

    /**
     * Recursively walks [type] and its nested type arguments, appending a [TypeArgumentAnnotation] to [consumer] for each annotation
     * found. The [stack] encodes the current path from the top-level substituted type argument down to [type].
     *
     * As order of type traversal is stable, there is no need in sorting the [consumer] afterward.
     *
     * The upper bound of a flexible type is recorded only when its annotations differ from those of the lower bound, so equal flexible
     * types get equal keys whether they are marked trivial or not. A recorded upper bound starts with an entry without a lookup tag
     * at its position, so an upper bound without annotations differs from a skipped one.
     */
    private fun recordAnnotations(type: ConeKotlinType, stack: Stack, consumer: MutableList<TypeArgumentAnnotation>) {
        for (typeAnnotation in type.typeAnnotations) {
            val lookupTag = typeAnnotation.annotationTypeRef.coneType.classLikeLookupTagIfAny
            consumer += stack.createAnnotation(lookupTag)
        }

        type.forEachNestedType { index, nestedType ->
            val isUpperBound = index == UPPER_BOUND_INDEX
            if (isUpperBound && hasSameAnnotations(type.lowerBoundIfFlexible(), nestedType)) {
                return@forEachNestedType
            }

            stack.push(index)
            try {
                if (isUpperBound) {
                    consumer += stack.createAnnotation(lookupTag = null)
                }

                recordAnnotations(nestedType, stack, consumer)
            } finally {
                stack.pop(index)
            }
        }
    }

    /**
     * Returns `true` if [lowerBound] and [upperBound] of a flexible type carry the same annotations at the same positions, as the
     * bounds of a trivial flexible type do. Such an upper bound adds nothing to the key.
     */
    private fun hasSameAnnotations(lowerBound: ConeKotlinType, upperBound: ConeKotlinType): Boolean {
        return collectAnnotations(lowerBound) == collectAnnotations(upperBound)
    }

    private fun collectAnnotations(type: ConeKotlinType): List<TypeArgumentAnnotation> {
        return ArrayList<TypeArgumentAnnotation>().also { recordAnnotations(type, Stack(), it) }
    }

    /**
     * Calls [action] for each type nested in [this] type with its position: the type arguments, or the components of a union or
     * an intersection type, which have no type arguments of their own.
     *
     * The components of an intersection type are visited in their order, which [ConeIntersectionType] equality takes into account,
     * so equal intersection types have equal components at each position.
     *
     * The annotations and type arguments of a flexible type are those of its lower bound, so a non-trivial upper bound, which may carry
     * other annotations, is a nested type of its own at [UPPER_BOUND_INDEX].
     * The upper bound of a trivial flexible type is a nullable copy of the lower bound, so it adds nothing.
     */
    private inline fun ConeKotlinType.forEachNestedType(action: (index: Int, type: ConeKotlinType) -> Unit) {
        when (val rigidType = lowerBoundIfFlexible()) {
            is ConeUnionType -> {
                for ([index, errorType] in rigidType.components.withIndex()) {
                    action(index, errorType)
                }
            }
            is ConeIntersectionType -> {
                for ([index, intersectedType] in rigidType.intersectedTypes.withIndex()) {
                    action(index, intersectedType)
                }
            }
            is ConeErrornessDimensionType -> action(0, rigidType.original)
            else -> {
                for ([index, typeArgument] in typeArguments.withIndex()) {
                    val type = typeArgument.type ?: continue
                    action(index, type)
                }
            }
        }

        if (this is ConeFlexibleType && !isTrivial) {
            action(UPPER_BOUND_INDEX, upperBound)
        }
    }

    /**
     * Tracks the current position path (as a sequence of type-argument indices) during the recursive type tree traversal.
     * [createAnnotation] snapshots the current path into a [TypeArgumentAnnotation].
     */
    private class Stack {
        private var stack = IntArray(8)
        private var size = 0

        fun push(index: Int) {
            if (stack.size == size) {
                stack = stack.copyOf(stack.size * 2)
            }
            stack[size] = index
            size += 1
        }

        fun pop(index: Int) {
            assert(size > 0 && stack[size - 1] == index)
            stack[size - 1] = UNUSED_SLOT_INDEX
            size -= 1
        }

        fun createAnnotation(lookupTag: ConeClassLikeLookupTag?): TypeArgumentAnnotation {
            if (size <= ShallowTypeArgumentAnnotation.CAPACITY) {
                val a = if (size >= 1) stack[0] else UNUSED_SLOT_INDEX
                val b = if (size >= 2) stack[1] else UNUSED_SLOT_INDEX
                val c = if (size >= 3) stack[2] else UNUSED_SLOT_INDEX
                return ShallowTypeArgumentAnnotation(lookupTag, a, b, c)
            } else {
                val path = stack.copyOf(size)
                return DeepTypeArgumentAnnotation(lookupTag, path)
            }
        }
    }

    /**
     * An annotation found at a specific position in the substituted type argument tree.
     *
     * The position is the path of type-argument indices from the top-level substituted type argument down to the annotated type
     * (e.g., path `[1, 0]` means the first nested type argument of the second top-level type argument).
     * [UPPER_BOUND_INDEX] in the path stands for the upper bound of a flexible type.
     */
    @LLFirInternals
    interface TypeArgumentAnnotation {
        val lookupTag: ConeClassLikeLookupTag?
    }

    /**
     * An annotation at a path of depth < 4. Stores the path as three [Int] fields ([a], [b], [c]) to avoid an [IntArray] allocation.
     * Unused tail slots are set to [UNUSED_SLOT_INDEX].
     *
     * Capacity=3 is chosen for pragmatic reasons (deep generics are uncommon), and because this way the object layout will be
     * 32 bytes for all reference compression modes (12B header, 4B * 3 ints, 4B/8B for a lookup tag reference).
     */
    private data class ShallowTypeArgumentAnnotation(
        override val lookupTag: ConeClassLikeLookupTag?,
        private val a: Int,
        private val b: Int,
        private val c: Int
    ) : TypeArgumentAnnotation {
        companion object {
            const val CAPACITY = 3
        }

        override fun toString(): String {
            return "SmallStack[$a, $b, $c] for $lookupTag"
        }
    }

    /** An annotation at a path of depth >= 4. Stores the full path as an [IntArray]. */
    private class DeepTypeArgumentAnnotation(
        override val lookupTag: ConeClassLikeLookupTag?,
        private val path: IntArray,
    ) : TypeArgumentAnnotation {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DeepTypeArgumentAnnotation) return false
            return lookupTag == other.lookupTag && path.contentEquals(other.path)
        }

        private val cachedHashCode = 31 * lookupTag.hashCode() + path.contentHashCode()
        override fun hashCode(): Int = cachedHashCode

        override fun toString(): String {
            return "LargeStack" + path.contentToString() + " for $lookupTag"
        }
    }

    private companion object {
        /**
         * The value of unused path slots, in [Stack] and in [ShallowTypeArgumentAnnotation].
         * Differs from all type argument and component indices, which are non-negative.
         */
        const val UNUSED_SLOT_INDEX = -1

        /**
         * The position of the upper bound of a non-trivial flexible type among its nested types.
         * Differs from all type argument and component indices and from [UNUSED_SLOT_INDEX].
         */
        const val UPPER_BOUND_INDEX = -2
    }
}
