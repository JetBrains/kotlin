/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.types

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.resolve.isBoundedByRichError
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.resolve.calls.richErrorChain
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.utils.addIfNotNull

object ConeTypeIntersector {
    fun intersectTypes(
        context: ConeTypeContext,
        types: Collection<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType? = null,
    ): ConeKotlinType {
        return intersectTypes(context, types, upperBoundForApproximation, splitByErrornessDimensions = true)
    }

    /**
     * TODO: review
     * @param splitByErrornessDimensions `false` when [types] are already the slices of the same dimension,
     * see [intersectTypesByErrornessDimensions]
     */
    private fun intersectTypes(
        context: ConeTypeContext,
        types: Collection<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType?,
        splitByErrornessDimensions: Boolean,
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
            val lowerBound = intersectTypes(
                context, inputTypes.map { it.lowerBoundIfFlexible() }, upperBoundForApproximation, splitByErrornessDimensions,
            )
            val upperBound = intersectTypes(
                context, inputTypes.map { it.upperBoundIfFlexible() }, upperBoundForApproximation, splitByErrornessDimensions,
            )
            // Special case - if C is `Nothing?`, then the result is `Nothing!`; but if it is non-null,
            // then this code is unreachable, so it's more useful to do resolution/diagnostics
            // under the assumption that it is purely nullable.
            return if (lowerBound.isNothing) upperBound else coneFlexibleOrSimpleType(context, lowerBound, upperBound, isTrivial = false)
        }
        if (splitByErrornessDimensions && areIntersectedByErrornessDimensions(context, inputTypes)) {
            return intersectTypesByErrornessDimensions(context, inputTypes, upperBoundForApproximation)
        }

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

    /**
     * TODO: review
     * Whether the regular algorithm can't deal with the types, so that their intersection is computed separately for each dimension,
     * see [intersectTypesByErrornessDimensions]. It's so when there is:
     * - a union: `(String | E1) & (String | E2)` would remain as it is instead of `String`;
     * - `NonError` or `RichError`: `T & NonError` is `T & NonError?`;
     * - `X & NonError?` or `X & RichError`: `T & NonError? & E1` is `Nothing`;
     * - a type that is known to hold only rich errors, like `E1` or `R : RichError`: `F & G` would remain as it is instead of
     *   `Nothing` for `F : E1 | E2` and `G : E3 | E4`, the same for `T & E2` and `T : CharSequence | E1`.
     *
     * Unless all the types are classes: `E1 & E2` and `String & RichError` remain for the regular algorithm, which leaves
     * an empty intersection as it is, so that it's reported then.
     *
     * Other types might hold both non-errors and rich errors, or only non-errors as `String`, and they give nothing
     * to split by on their own: `T & U`, `T & String`.
     */
    private fun areIntersectedByErrornessDimensions(context: ConeTypeContext, inputTypes: List<ConeKotlinType>): Boolean {
        if (!context.supportsRichErrors() || inputTypes.all { it is ConeClassLikeType }) return false
        // TODO: review
        // A type variable is there when a type like `Array<out Uv>` is captured: `Uv` is intersected with the bounds of
        // the type parameter then. Where it belongs to is unknown until it's fixed, so it's left to the regular algorithm
        if (inputTypes.any { it.unwrapToSimpleTypeUsingLowerBound() is ConeTypeVariableType }) return false
        if (inputTypes.any { it is ConeUnionType || it.isErrornessDimensionClass() }) return true
        return inputTypes.any { it.originalOfErrornessDimension(context) != null || it.isBoundedByRichError(context.session) }
    }

    private fun ConeKotlinType.isErrornessDimensionClass(): Boolean {
        return this is ConeClassLikeType && (classId == StandardClassIds.NonError || classId == StandardClassIds.RichError)
    }

    /**
     * TODO: review
     * The intersection of the types that include unions or `NonError` / `RichError` themselves is computed separately for each
     * dimension, i.e., for the slices of the types, see [errornessDimensionSlice]:
     *
     * `X1 & .. & Xn = (X1 & NonError? & .. & Xn & NonError?) | (X1 & RichError & .. & Xn & RichError)`
     *
     * - The non-error slices hold no rich errors, so they are intersected as regular types.
     * - A rich error slice is a set of rich errors, e.g., `Nothing`, `E1 | E2`, `RichError`, `T & RichError | E1`.
     *   See [intersectRichErrorSlices] for the intersection of such sets:
     *   `(E1 | E2) & (E2 | E3) = E2`, `(A | E1) & (B | E1) = A & B | E1`.
     *
     * In particular, `X & NonError` and `X & RichError` give the slices of `X`:
     * the other slice of `NonError` or `RichError` is `Nothing`.
     */
    private fun intersectTypesByErrornessDimensions(
        context: ConeTypeContext,
        inputTypes: List<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType?,
    ): ConeKotlinType {
        // TODO: review
        // The examples are for `T : CharSequence | E1`.
        // 1. The non-error slices: `(T | E2) & (String | E1)` => `T & NonError?`, `String` => `T & String`
        val nonErrorSlices = inputTypes.map { it.errornessDimensionSlice(isError = false, context) }
        val nonErrorType = intersectSlices(context, nonErrorSlices, upperBoundForApproximation)
        // TODO: review
        // 2. The rich error slices: `(T | E2) & (String | E1)` => `T & RichError | E2`, `E1` => `T & RichError`.
        // A type with no rich errors leaves none of them, whatever the others are: `String & (String | E1) = String`
        val richErrorSlices = inputTypes.map { type ->
            type.errornessDimensionSlice(isError = true, context).also { if (it.isNothing) return nonErrorType }
        }
        val richErrors = intersectRichErrorSlices(context, richErrorSlices)
        // TODO: review
        // 3. No common rich errors: `(String | E1) & (String | E2) = String`, `T & E2 = Nothing`
        if (richErrors.isEmpty()) return nonErrorType
        // TODO: review
        // 4. The union of both: `(T | E2) & (String | E1) = T & String | T & RichError`.
        // It's normalized, e.g., `(T | E2) & T` is `T` and not `T & NonError? | T & RichError`.
        return ConeTypeUnionizer.unionizeNormalized([nonErrorType] + richErrors, ConeAttributes.Empty, context)
    }

    /**
     * TODO: review
     * Intersects the slices of the same dimension as regular types.
     *
     * A slice is one of:
     * - a regular type that lies within the dimension, e.g., `String` or `E1`;
     * - the dimension itself, i.e., `NonError?` or `RichError`;
     * - `X & NonError?` or `X & RichError` for `X` that lies in both dimensions.
     *
     * When there's a slice of the first kind, the result lies within the dimension because of it, so the slices of the last kind
     * might be replaced with their `X`: `T & NonError? & String = T & String`, `T & RichError & E1 = T & E1`.
     * Otherwise, the slices are intersected as they are: `T & NonError? & NonError? = T & NonError?`.
     */
    private fun intersectSlices(
        context: ConeTypeContext,
        slices: List<ConeKotlinType>,
        upperBoundForApproximation: ConeKotlinType?,
    ): ConeKotlinType {
        val isDimensionEnsuredByRegularType = slices.any {
            !it.isErrornessDimensionClass() && it.originalOfErrornessDimension(context) == null
        }
        val types = if (isDimensionEnsuredByRegularType) slices.map { it.originalOfErrornessDimension(context) ?: it } else slices
        return intersectTypes(context, types, upperBoundForApproximation, splitByErrornessDimensions = false)
    }

    /**
     * TODO: review
     * @return the rich errors that the rich error slice consists of
     */
    private fun ConeKotlinType.richErrorsOfSlice(context: ConeTypeContext): List<ConeKotlinType> {
        return when {
            this is ConeUnionType -> errorComponents(context.session)
            isNothing -> []
            else -> [this]
        }
    }

    /**
     * TODO: review
     * The rich errors of the intersection of the rich error slices.
     *
     * A rich error of a slice is either a rich error class, or a head: a type which rich errors depend on a type argument, e.g.,
     * `T & RichError` or `R : RichError`, or `RichError` itself. So a slice is `H | E1 | .. | En`, and it has no more than one head,
     * as a union type does, see `MULTIPLE_TYPE_PARAMETERS_CAN_HOLD_ERROR`. The same is kept for the result,
     * see the steps below. `A`, `B`, `C`, `R` and `Q` there are type parameters bounded by `RichError`.
     */
    private fun intersectRichErrorSlices(context: ConeTypeContext, slices: List<ConeKotlinType>): List<ConeKotlinType> {
        // TODO: review
        // 1. A slice might be an intersection that was kept at the step 5 of another call, when it's the only rich error of
        // a union: the slices of `String | R & (E1 | E2)` and `String | Q & (E2 | E3)` are `R & (E1 | E2)` and `Q & (E2 | E3)`.
        // Its components are slices too, and they go along with the others: `R`, `E1 | E2`, `Q`, `E2 | E3`,
        // which gives `R & Q & E2` in the end. `R & (E1 | E2) & Q & (E2 | E3)` would remain otherwise.
        val flattenedSlices = slices.flatMap { if (it is ConeIntersectionType) it.intersectedTypes else [it] }

        // TODO: review
        // 2. A slice that is a supertype of another one adds nothing: `E1 | E2`, `E1` => `E1`,
        // `T & RichError`, `E1 | E2` => `T & RichError` for `T : CharSequence | E1 | E2`
        val minimalSlices = dropSupertypesOfOthers(context, flattenedSlices)

        // TODO: review
        // 3. If it's the only slice left, the intersection is that slice
        minimalSlices.singleOrNull()?.let { return it.richErrorsOfSlice(context) }

        // TODO: review
        // 4. The intersection is split by rich error classes:
        // `A | E1`, `B | E1` => `A & B`, `E1`
        // `R`, `E1 | E2` => `R & E1`, `R & E2`
        // `A | E1`, `B | E1`, `C | E2` => `A & B & C`, `C & E1`, `A & B & E2`
        val richErrors = intersectRichErrorsOfSlices(context, minimalSlices.map { it.richErrorsOfSlice(context) })

        // TODO: review
        // 5. A rich error of the split is a head unless it's a rich error class: `A & B` and `C & E1` are heads, and `E1` is not.
        // The split is taken only when it has no more than one head: `A & B`, `E1` => `(A | E1) & (B | E1) = A & B | E1`.
        // Otherwise, the split is dropped, and the intersection of the slices is kept as the only head:
        // `R & E1`, `R & E2` are two heads => `R & (E1 | E2)` and not `R & E1 | R & E2`
        // `A & B & C`, `C & E1`, `A & B & E2` are three heads => `(A | E1) & (B | E1) & (C | E2)`
        // and not `A & B & C | C & E1 | A & B & E2`
        val hasSeveralHeads = richErrors == null || richErrors.count { it.richErrorClassLookupTag() == null } > 1
        if (hasSeveralHeads) {
            return intersectSlices(context, minimalSlices, upperBoundForApproximation = null).richErrorsOfSlice(context)
        }
        return richErrors
    }

    /**
     * TODO: review
     * The supertypes of others are dropped before the types are intersected as regular ones,
     * as `T & RichError` might be replaced with `T` there, see [intersectSlices].
     */
    private fun dropSupertypesOfOthers(context: ConeTypeContext, types: List<ConeKotlinType>): List<ConeKotlinType> {
        val result = mutableListOf<ConeKotlinType>()
        for (type in types) {
            if (result.any { AbstractTypeChecker.isSubtypeOf(context, it, type) }) continue
            result.removeAll { AbstractTypeChecker.isSubtypeOf(context, type, it) }
            result += type
        }
        return result
    }

    /**
     * TODO: review
     * Splits the intersection of the slices `H1 | E11 | ..`, .., `Hn | En1 | ..` by rich error classes, each slice is given
     * by its rich errors.
     *
     * Rich error classes are final and have no type arguments, so two different ones have no common rich errors.
     * Thus, a rich error of the intersection either belongs to none of the classes of the slices, and then it's in every head,
     * or it's an instance of some class `E` of the slices, and then it's in the heads of the slices that don't have `E` itself.
     *
     * It's up to the caller whether the result is what the intersection is replaced with: it's not when the result has several
     * heads, see [intersectRichErrorSlices]. `A`, `B` and `C` below are type parameters bounded by `RichError`.
     *
     * @return `null` if some slice has several heads
     */
    private fun intersectRichErrorsOfSlices(context: ConeTypeContext, slices: List<List<ConeKotlinType>>): List<ConeKotlinType>? {
        // TODO: review
        // 1. The head of each slice, if any: `A | E1`, `B | E1`, `E2 | E3` => `A`, `B`, none.
        // A slice with several heads is not expected, so such an intersection is not split.
        val headsOfSlices = slices.map { slice ->
            val headsOfSlice = slice.filter { it.richErrorClassLookupTag() == null }
            if (headsOfSlice.size > 1) return null
            headsOfSlice.singleOrNull()
        }

        // TODO: review
        // The rich errors of the result. Each of them is a term of the split, i.e., the intersection of one rich error
        // taken from every slice: `(A | E1) & (B | E1)` consists of `A & B`, `A & E1`, `E1 & B` and `E1 & E1`.
        // Only the terms that matter are built at the steps 2 and 3: `A & B` and `E1` here, as the other two are parts of `E1`.
        // A term is skipped when it's known to be empty, i.e., when [intersectRichErrors] returns `null` for it.
        val terms = mutableListOf<ConeKotlinType>()

        // TODO: review
        // 2. The rich errors that belong to none of the classes might be only in the heads, so every slice should have one:
        // `A | E1`, `B | E1` => `A & B`
        // `A | E1`, `E1 | E2` => nothing, the second slice has no head
        // `F`, `G` => nothing for `F : E1 | E2` and `G : E3 | E4`, as they have no common rich errors, see [intersectRichErrors]
        if (headsOfSlices.all { it != null }) {
            terms.addIfNotNull(intersectRichErrors(context, headsOfSlices.filterNotNull()))
        }

        // TODO: review
        // 3. The rich errors of a class `E` belong to a slice either because the slice has `E`, or because its head might hold `E`.
        // So `E` is intersected with the heads of the slices that don't have `E`:
        // `A | E1`, `B | E1` => `E1`, both slices have it
        // `A | E1`, `B | E2` => `B & E1`, `A & E2`
        // `A | E1`, `E2 | E3` => `A & E2`, `A & E3`, and nothing for `E1`, as the second slice has neither `E1` nor a head
        // `T & RichError`, `E1 | E2` => `T & RichError` for `E1` and nothing for `E2` when `T : CharSequence | E1`:
        // `T & RichError` is a subtype of `E1`, and `E2` doesn't fit the bound of `T`, see [intersectRichErrors]
        for (richErrorClass in slices.flatten().distinctBy { it.richErrorClassLookupTag() }) {
            val lookupTag = richErrorClass.richErrorClassLookupTag() ?: continue
            val headsOfOtherSlices = slices.indices
                .filter { index -> slices[index].none { it.richErrorClassLookupTag() == lookupTag } }
                .map { headsOfSlices[it] }
            if (headsOfOtherSlices.any { it == null }) continue
            terms.addIfNotNull(intersectRichErrors(context, headsOfOtherSlices.filterNotNull() + richErrorClass))
        }

        // TODO: review
        // 4. A term is either a rich error class, like `E1`, or a head of the result, like `A & B` or `B & E1`.
        // A head that is a subtype of a class of the result adds nothing. It might be so for the unions that are not normalized:
        // `A | E1`, `B | E1` => `E1` for `A : E1`, as `A & B` is a subtype of `E1`
        val [richErrorClasses, heads] = terms.partition { it.richErrorClassLookupTag() != null }
        return heads.filterNot { head -> richErrorClasses.any { AbstractTypeChecker.isSubtypeOf(context, head, it) } } + richErrorClasses
    }

    private fun ConeKotlinType.richErrorClassLookupTag(): ConeClassLikeLookupTag? {
        if (this !is ConeClassLikeType || this is ConeErrorType || classId == StandardClassIds.RichError) return null
        return lookupTag
    }

    /**
     * TODO: review
     * The intersection of the heads of the slices, probably with a rich error class.
     *
     * @return `null` if there's no rich error that belongs to all the [richErrors]
     */
    private fun intersectRichErrors(context: ConeTypeContext, richErrors: List<ConeKotlinType>): ConeKotlinType? {
        // TODO: review
        // 1. A supertype of another one adds nothing: `T & RichError`, `E1` => `T & RichError` for `T : CharSequence | E1`,
        // `RichError`, `E1` => `E1`
        val minimalRichErrors = dropSupertypesOfOthers(context, richErrors)
        minimalRichErrors.singleOrNull()?.let { return it }

        // TODO: review
        // 2. No rich error class fits the bounds of all of them, so there are no common rich errors:
        // `T & RichError`, `E2` for `T : CharSequence | E1`
        // `F`, `G` for `F : E1 | E2` and `G : E3 | E4`
        if (commonRichErrorClassesOfBounds(context, minimalRichErrors)?.isEmpty() == true) return null

        // TODO: review
        // 3. Otherwise, it's the intersection of regular types: `R`, `E1` => `R & E1` for `R : RichError`,
        // `T & RichError`, `E1` => `T & E1` for `T : CharSequence | E1 | E2`
        return intersectSlices(context, minimalRichErrors, upperBoundForApproximation = null)
    }

    /**
     * TODO: review
     * Rich error classes are final and have no type arguments, so every rich error is an instance of exactly one of them.
     * Thus, the types have no common rich errors when no rich error class fits the bounds of all of them:
     * - `T & RichError` and `E3` for `T : CharSequence | E1 | E2`;
     * - `F` and `G` for `F : E1 | E2` and `G : E3 | E4`.
     *
     * The subtyping tells nothing here: for that `T`, `E1 <: T` is `false`, as `T` might be `String`, and `T & RichError <: E1`
     * is `false` too, as `T` might be `E2`. But `T & E1` is non-empty, as `T` might be `E1`, and `T & E3` is empty.
     * It's only when the bound has the only rich error class that the type is its subtype: `T & RichError <: E1`
     * for `T : CharSequence | E1`.
     *
     * @return the rich error classes that fit the bounds of all the [types], or `null` if any rich error class does
     */
    private fun commonRichErrorClassesOfBounds(context: ConeTypeContext, types: List<ConeKotlinType>): Set<ConeClassLikeLookupTag>? {
        return types.mapNotNull { it.richErrorClassesOfBound(context) }
            .reduceOrNull { classes, otherClasses -> classes intersect otherClasses }
    }

    /**
     * TODO: review
     * @return the rich error classes that the type is bounded with, or `null` if it might hold any rich error:
     * `[E1]` for `E1`, `[E1, E2]` for `T : CharSequence | E1 | E2`, and `null` for `R : RichError`
     */
    private fun ConeKotlinType.richErrorClassesOfBound(context: ConeTypeContext): Set<ConeClassLikeLookupTag>? {
        return when (val type = lowerBoundIfFlexible()) {
            is ConeClassLikeType -> type.richErrorClassLookupTag()?.let { setOf(it) }
            // TODO: review
            // The head of an inferred type might be an intersection, e.g., `R & (E1 | E2)`.
            // It holds the rich errors that fit all its components, and a union holds the ones that fit any of them.
            is ConeIntersectionType -> commonRichErrorClassesOfBounds(context, type.intersectedTypes.toList())
            is ConeUnionType -> type.components.flatMapTo(mutableSetOf()) { it.richErrorClassesOfBound(context) ?: return null }
            // TODO: review
            // The rich errors that fit the bounds of a type are the ones gathered through its whole chain
            else -> {
                val richErrorsOfBound = richErrorChain(type, c = context.session.typeContext).richErrors
                richErrorsOfBound.flatMapTo(mutableSetOf()) { (it as ConeKotlinType).richErrorClassesOfBound(context) ?: return null }
            }
        }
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
