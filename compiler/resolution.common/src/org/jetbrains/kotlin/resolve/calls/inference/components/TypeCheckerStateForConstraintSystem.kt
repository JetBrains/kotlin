/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.resolve.calls.inference.components

import org.jetbrains.kotlin.builtins.functions.AllowedToUsedOnlyInK1
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageFeature.InferenceEnhancementsIn21
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.resolve.calls.inference.model.Constraint
import org.jetbrains.kotlin.types.AbstractNullabilityChecker
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.TypeCheckerState
import org.jetbrains.kotlin.types.model.*

abstract class TypeCheckerStateForConstraintSystem(
    val extensionTypeContext: TypeSystemInferenceExtensionContext,
    baseTypeCheckerState: TypeCheckerState,
) : TypeCheckerState(
    isErrorTypeEqualsToAnything = true,
    isStubTypeEqualsToAnything = true,
    isDnnTypesEqualToFlexible = false,
    allowedTypeVariable = false,
    typeSystemContext = extensionTypeContext,
    baseTypeCheckerState.kotlinTypePreparator,
    baseTypeCheckerState.kotlinTypeRefiner,
) {
    /**
     * A part of the artificial-flexibility hack for flexible type variables.
     * This flag tracks that the constraint comes from an EQUALITY input constraint on a flexible type variable like `T! == SomeType`
     * and enforce not to set [Constraint.forceInflexibilityForUpperTypeAtDirectIncorporation] to true because we make an
     * exception for EQUALITY.
     * TODO: Remove it once KT-88593 is addressed, thus we always would reduce `T! <: SomeType` to `T <: SomeType`
     */
    private var isEqualityConstraintForFlexibleTypeVariable = false
    abstract val languageVersionSettings: LanguageVersionSettings

    abstract fun isMyTypeVariable(type: RigidTypeMarker): Boolean

    // super and sub type isSingleClassifierType
    abstract fun addUpperConstraint(
        typeVariable: TypeConstructorMarker, superType: KotlinTypeMarker,
        isNoInfer: Boolean,
        /**
         * If we're processing T! <: SomeType case, but not T! = SomeType
         * @see Constraint.forceInflexibilityForUpperTypeAtDirectIncorporation
         */
        isUpperConstraintMadeFlexibleNotEqualityPosition: Boolean = false,
    )

    abstract fun addLowerConstraint(
        typeVariable: TypeConstructorMarker,
        subType: KotlinTypeMarker,
        isFromNullabilityConstraint: Boolean = false,
        isNoInfer: Boolean,
    )

    abstract fun addEqualityConstraint(typeVariable: TypeConstructorMarker, type: KotlinTypeMarker)

    override fun getLowerCapturedTypePolicy(subType: RigidTypeMarker, superType: CapturedTypeMarker): LowerCapturedTypePolicy =
        with(extensionTypeContext) {
            return when {
                isMyTypeVariable(subType) -> {
                    val projection = superType.typeConstructorProjection()
                    val type = projection.getType()?.asRigidType()
                    if (projection.getVariance() == TypeVariance.IN && type != null && isMyTypeVariable(type)) {
                        LowerCapturedTypePolicy.CHECK_ONLY_LOWER
                    } else {
                        LowerCapturedTypePolicy.SKIP_LOWER
                    }
                }
                subType.contains { it.anyBound(::isMyTypeVariable) } -> LowerCapturedTypePolicy.CHECK_ONLY_LOWER
                else -> LowerCapturedTypePolicy.CHECK_SUBTYPE_AND_LOWER
            }
        }

    /**
     * todo: possible we should override this method, because otherwise OR in subtyping transformed to AND in constraint system
     * Now we cannot do this, because sometimes we have proper intersection type as lower type and if we first supertype,
     * then we can get wrong result.
     * override val sameConstructorPolicy get() = SeveralSupertypesWithSameConstructorPolicy.TAKE_FIRST_FOR_SUBTYPING
     */
    final override fun addSubtypeConstraint(
        subType: KotlinTypeMarker,
        superType: KotlinTypeMarker,
        isFromNullabilityConstraint: Boolean
    ): Boolean? {
        val subTypeHasNoInfer = subType.isTypeVariableWithNoInfer()
        val superTypeHasNoInfer = superType.isTypeVariableWithNoInfer()
        val isNoInfer = subTypeHasNoInfer || superTypeHasNoInfer
        if (isNoInfer && !extensionTypeContext.isK2) {
            return true
        }

        val hasExact = subType.isTypeVariableWithExact() || superType.isTypeVariableWithExact()

        // we should strip annotation's because we have incorporation operation and they should be not affected
        val mySubType =
            if (hasExact) extractTypeForProjectedType(subType, out = true)
                ?: with(extensionTypeContext) { subType.removeExactAnnotation() } else subType
        val mySuperType =
            if (hasExact) extractTypeForProjectedType(superType, out = false)
                ?: with(extensionTypeContext) { superType.removeExactAnnotation() } else superType

        val result = internalAddSubtypeConstraint(mySubType, mySuperType, isFromNullabilityConstraint, isNoInfer)
        if (!hasExact) return result

        val result2 = internalAddSubtypeConstraint(mySuperType, mySubType, isFromNullabilityConstraint, isNoInfer)

        if (result == null && result2 == null) return null
        return (result ?: true) && (result2 ?: true)
    }

    override fun runForEquality(
        a: KotlinTypeMarker,
        b: KotlinTypeMarker,
        block: () -> Boolean,
    ): Boolean {
        return try {
            isEqualityConstraintForFlexibleTypeVariable = a.isFlexibleTypeVariable() || b.isFlexibleTypeVariable()
            block()
        } finally {
            isEqualityConstraintForFlexibleTypeVariable = false
        }
    }

    private fun KotlinTypeMarker.isFlexibleTypeVariable(): Boolean = context(extensionTypeContext) {
        asFlexibleType()?.lowerBound()?.isTypeVariableType() == true
    }

    private fun extractTypeForProjectedType(type: KotlinTypeMarker, out: Boolean): KotlinTypeMarker? = with(extensionTypeContext) {
        val rigidType = type.asRigidType()
        val typeMarker = rigidType?.asCapturedTypeUnwrappingDnn() ?: return null

        val projection = typeMarker.typeConstructorProjection()

        if (projection.isStarProjection()) {
            return when (out) {
                true -> rigidType.typeConstructor().supertypes().let {
                    if (it.isEmpty())
                        nullableAnyType()
                    else
                        intersectTypes(it.toList())
                }
                false -> typeMarker.lowerType()
            }
        }

        return when (projection.getVariance()) {
            TypeVariance.IN -> if (!out) typeMarker.lowerType() ?: projection.getType() else null
            TypeVariance.OUT -> if (out) projection.getType() else null
            TypeVariance.INV -> null
        }
    }

    private fun KotlinTypeMarker.isTypeVariableWithExact() =
        with(extensionTypeContext) { hasExactAnnotation() } && anyBound(this@TypeCheckerStateForConstraintSystem::isMyTypeVariable)

    private fun KotlinTypeMarker.isTypeVariableWithNoInfer() =
        with(extensionTypeContext) { hasNoInferAnnotation() } && anyBound(this@TypeCheckerStateForConstraintSystem::isMyTypeVariable)

    private fun internalAddSubtypeConstraint(
        subType: KotlinTypeMarker,
        superType: KotlinTypeMarker,
        isFromNullabilityConstraint: Boolean,
        isNoInfer: Boolean,
    ): Boolean? {
        assertInputTypes(subType, superType)

        // TODO: review
        // Unions are fully processed at [checkSubtypingWithRichErrors] or decomposed into components by the type checker,
        // so no constraint should be added for the whole type.
        if (isUnionConstraint(subType, superType)) return null

        var answer: Boolean? = null

        if (superType.anyBound(this::isMyTypeVariable)) {
            answer = simplifyLowerConstraint(superType, subType, isNoInfer, isFromNullabilityConstraint)
        }

        if (subType.anyBound(this::isMyTypeVariable)) {
            return simplifyUpperConstraint(subType, superType, isNoInfer) && (answer ?: true)
        } else {
            extractTypeVariableForSubtype(subType, superType, isNoInfer)?.let {
                return simplifyUpperConstraint(it, superType, isNoInfer) && (answer ?: true)
            }

            return simplifyConstraintForPossibleIntersectionSubType(subType, superType, isNoInfer) ?: answer
        }
    }

    private fun isUnionConstraint(subType: KotlinTypeMarker, superType: KotlinTypeMarker): Boolean = with(extensionTypeContext) {
        subType.lowerBoundIfFlexible().typeConstructor().isUnion()
                || superType.upperBoundIfFlexible().typeConstructor().isUnion()
    }

    /**
     * TODO: review
     * `P | E1 | .. <: X` -- decomposed into components by the type checker, i.e. `Tv | E1 <: X` => `Tv <: X` && `E1 <: X`
     *
     * For `X <: P | E1 | .. | En` where `X` is not a union:
     *
     * - `Uv <: P | E1` => `Uv <: P | E1`: only the upper constraint, the components of `Uv` reach type variables in `P | E1`
     *   once `Uv` is fixed and the constraint is checked with its result type
     * - `E1 <: Tv | E1` => `Nothing <: Tv` (as `E1 \ E1 = Nothing`)
     * - `E2 <: Tv | Ev | E1` => `E2 <: Ev` && `Nothing <: Tv`
     * - `E2 <: Tv | E1` => `E2 <: Tv` if `Tv` might contain rich errors
     * - `NonError <: P | Ev | E1` => `NonError <: P` && `Nothing <: Ev`
     *
     * For other subtypes that are not classes (e.g., type parameters), see [checkNonClassSubtypingWithRichErrors].
     * Anything else is left for the default rules (`X <: P || X <: E1 || ..`).
     *
     * The `Nothing` lower constraints reflect that the other dimension (`NonError` or `RichError`) of the subtype is empty.
     */
    override fun checkSubtypingWithRichErrors(subType: RigidTypeMarker, superType: RigidTypeMarker): Boolean? = with(extensionTypeContext) {
        val superTypeConstructor = superType.typeConstructor()

        val isSubTypeVariable = isMyTypeVariable(subType)
        if (!isSubTypeVariable && !superType.contains { it.anyBound(::isMyTypeVariable) }) return null

        val primaryType = checkNotNull(superTypeConstructor.getPrimaryTypeOfUnion()) {
            "Union type without a primary component: $superType"
        }
        val [variableErrors, concreteErrors] = superTypeConstructor.getRichErrorsOfUnion().partition { it.anyBound(::isMyTypeVariable) }
        val isNoInfer = subType.isTypeVariableWithNoInfer()
                || primaryType.isTypeVariableWithNoInfer()
                || variableErrors.any { it.isTypeVariableWithNoInfer() }

        if (isSubTypeVariable) {
            // TODO: review
            // No lower constraints are added to the type variables of the supertype here: it works as long as `Uv` is fixed before them,
            // because the constraint is checked again with the result type of `Uv` then (see variableAgainstVariable.kt).
            // TODO: Propagate the components of `Uv` to the type variables of the union if they might be fixed first (KT-68296)
            return simplifyUpperConstraint(subType, superType, isNoInfer)
        }

        // TODO: review
        // A type variable of another constraint system: what it holds is unknown here
        if (subType.typeConstructor().isTypeVariable()) return null

        val dimension = subType.richErrorDimension()
        return when {
            dimension == NON_ERROR -> {
                variableErrors.forEach { addNothingLowerConstraintIfTypeVariable(it, isNoInfer) }
                isSubtypeOfByTypeChecker(subType, primaryType)
            }
            !subType.isClassType() ->
                checkNonClassSubtypingWithRichErrors(subType, superType, dimension, primaryType, variableErrors, concreteErrors, isNoInfer)
            dimension == ERROR -> when {
                concreteErrors.any { isSubtypeOfByTypeChecker(subType, it) } -> {
                    addNothingLowerConstraintIfTypeVariable(variableErrors.firstOrNull() ?: primaryType, isNoInfer)
                    true
                }
                variableErrors.isNotEmpty() -> {
                    // TODO: review
                    // Both the primary and an error component might be type variables when the former can't hold rich errors,
                    // e.g. `fun <T : NonError?, E : RichError> (T | E).ifError(..)`.
                    addNothingLowerConstraintIfTypeVariable(primaryType, isNoInfer)
                    isSubtypeOfByTypeChecker(subType, variableErrors.first())
                }
                else -> isSubtypeOfByTypeChecker(subType, primaryType)
            }
            else -> null
        }
    }

    /**
     * TODO: review
     * `X <: P | E1 | .. | En | [Ev]` where `X` might hold rich errors and is not a class, e.g., it's a type parameter.
     *
     * - `F <: Tv | E1 | E2` where `F : E1 | E2` => `Nothing <: Tv`, as `F` is a subtype of the union of the listed errors
     * - `G <: Ev | E1 | E2` where `G : E1 | E2 | E3` => `E1 | E2 | E3 <: Ev | E1 | E2` => `E3 <: Ev`:
     *   if an upper bound of `X` mentions some of the listed errors, the bound is used instead of `X`
     * - `X <: Tv | E1` => `X <: Tv` if `Tv` is the only type variable (by the default rules)
     * - `X <: Tv | Ev` => `X & NonError? <: Tv` && `X & RichError <: Ev`
     * - `X <: P | Ev` => `X <: P | RichError` && `X & RichError <: Ev`,
     *   the former being the same as `X & NonError? <: P` (see [AbstractTypeChecker])
     * - `X <: Tv | E1` where `Tv` is accompanied with an error type variable in another component
     *   => `X & NonError? <: Tv` && `X <: NonError? | E1`
     */
    private fun checkNonClassSubtypingWithRichErrors(
        subType: RigidTypeMarker,
        superType: RigidTypeMarker,
        dimension: RichErrorDimension,
        primaryType: KotlinTypeMarker,
        variableErrors: List<KotlinTypeMarker>,
        concreteErrors: List<KotlinTypeMarker>,
        isNoInfer: Boolean,
    ): Boolean? = with(extensionTypeContext) {
        if (dimension == ERROR && concreteErrors.isNotEmpty()
            && isSubtypeOfByTypeChecker(subType, createUnionType(nothingType(), concreteErrors))
        ) {
            addNothingLowerConstraintIfTypeVariable(primaryType, isNoInfer)
            variableErrors.forEach { addNothingLowerConstraintIfTypeVariable(it, isNoInfer) }
            return true
        }

        val subTypeConstructor = subType.typeConstructor()
        if (!subType.isMarkedNullable() && (subTypeConstructor.isTypeParameterTypeConstructor() || subType is CapturedTypeMarker)) {
            // TODO: Consider all the upper bounds mentioning the listed errors, not only the first one (KT-68296)
            subTypeConstructor.supertypes().firstOrNull { it.mentionsAnyOfRichErrors(concreteErrors, mutableSetOf()) }?.let {
                return isSubtypeOfByTypeChecker(it, superType)
            }
        }

        val errorVariable = variableErrors.firstOrNull()
        if (dimension == ERROR) {
            if (errorVariable == null) return isSubtypeOfByTypeChecker(subType, primaryType)
            addNothingLowerConstraintIfTypeVariable(primaryType, isNoInfer)
            return isSubtypeOfByTypeChecker(subType, errorVariable)
        }

        val isPrimaryTypeVariable = primaryType.anyBound(::isMyTypeVariable)
        if (errorVariable == null) {
            // A single type variable gets the whole subtype by the default rules
            if (isPrimaryTypeVariable) return null
            // `X <: P | RichError` can't be simplified anymore
            if (concreteErrors.any { it.typeConstructor().isRichErrorConstructor() }) return null
        }

        val isNonErrorPartCorrect = when {
            isPrimaryTypeVariable -> isSubtypeOfByTypeChecker(intersectTypes([subType, nullableNonErrorType()]), primaryType)
            else -> isSubtypeOfByTypeChecker(subType, createUnionType(primaryType, [richErrorType()]))
        }
        if (!isNonErrorPartCorrect) return false

        return when {
            errorVariable != null -> isSubtypeOfByTypeChecker(intersectTypes([subType, richErrorType()]), errorVariable)
            else -> isSubtypeOfByTypeChecker(subType, createUnionType(nullableNonErrorType(), concreteErrors))
        }
    }

    private fun KotlinTypeMarker.mentionsAnyOfRichErrors(
        richErrors: List<KotlinTypeMarker>,
        visited: MutableSet<TypeConstructorMarker>,
    ): Boolean = with(extensionTypeContext) {
        val typeConstructor = typeConstructor()
        when {
            typeConstructor.isUnion() -> typeConstructor.getRichErrorsOfUnion().any { it.mentionsAnyOfRichErrors(richErrors, visited) }
            typeConstructor.isTypeParameterTypeConstructor() ->
                visited.add(typeConstructor) && typeConstructor.supertypes().any { it.mentionsAnyOfRichErrors(richErrors, visited) }
            typeConstructor.isRichErrorClass() || typeConstructor.isRichErrorConstructor() -> richErrors.any {
                val richErrorConstructor = it.typeConstructor()
                richErrorConstructor.isRichErrorConstructor() || areEqualTypeConstructors(richErrorConstructor, typeConstructor)
            }
            else -> false
        }
    }

    private fun addNothingLowerConstraintIfTypeVariable(type: KotlinTypeMarker, isNoInfer: Boolean) = with(extensionTypeContext) {
        if (type is RigidTypeMarker && isMyTypeVariable(type) && !type.isMarkedNullable() && !type.isDefinitelyNotNullType()) {
            addLowerConstraint(type.typeConstructor(), nothingType(), isNoInfer = isNoInfer)
        }
    }

    // extract type variable only from type like Captured(out T)
    private fun extractTypeVariableForSubtype(subType: KotlinTypeMarker, superType: KotlinTypeMarker, isNoInfer: Boolean): KotlinTypeMarker? =
        with(extensionTypeContext) {

            val typeMarker = subType.asRigidType()?.asCapturedTypeUnwrappingDnn() ?: return null

            val projection = typeMarker.typeConstructorProjection()
            if (projection.isStarProjection()) return null
            if (projection.getVariance() == TypeVariance.IN) {
                val type = projection.getType()?.asRigidType() ?: return null
                if (isMyTypeVariable(type)) {
                    simplifyLowerConstraint(type, superType, isNoInfer = isNoInfer)
                    if (isMyTypeVariable(superType.asRigidType() ?: return null)) {
                        addLowerConstraint(superType.typeConstructor(), nullableAnyType(), isNoInfer = isNoInfer)
                    }
                }
                return null
            }

            return if (projection.getVariance() == TypeVariance.OUT) {
                val type = projection.getType()
                when {
                    type is RigidTypeMarker && isMyTypeVariable(type) -> type
                    type is FlexibleTypeMarker && isMyTypeVariable(type.lowerBound()) -> type.lowerBound()
                    else -> null
                }
            } else null
        }

    /**
     * Foo <: T -- leave as is
     *
     * T?
     *
     * Foo <: T? -- Foo & Any <: T
     * Foo? <: T? -- Foo? & Any <: T -- Foo & Any <: T
     * (Foo..Bar) <: T? -- (Foo..Bar) & Any <: T
     *
     * T!
     *
     * Foo <: T! --
     * assert T! == (T..T?)
     *  Foo <: T?
     *  Foo <: T (optional constraint, needs to preserve nullability)
     * =>
     *  Foo & Any <: T
     *  Foo <: T
     * =>
     *  (Foo & Any .. Foo) <: T -- (Foo!! .. Foo) <: T
     *
     * => Foo <: T! -- (Foo!! .. Foo) <: T
     *
     * Foo? <: T! -- Foo? <: T
     *
     *
     * (Foo..Bar) <: T! --
     * assert T! == (T..T?)
     *  (Foo..Bar) <: (T..T?)
     * =>
     *  Foo <: T?
     *  Bar <: T (optional constraint, needs to preserve nullability)
     * =>
     *  (Foo & Any .. Bar) <: T -- (Foo!! .. Bar) <: T
     *
     * => (Foo..Bar) <: T! -- (Foo!! .. Bar) <: T
     *
     * T & Any
     *
     * Foo? <: T & Any => ERROR (for K2 only)
     *
     * Foo..Bar? <: T & Any => Foo..Bar? <: T
     * Foo <: T & Any  => Foo <: T
     */
    private fun simplifyLowerConstraint(
        typeVariable: KotlinTypeMarker,
        subType: KotlinTypeMarker,
        isNoInfer: Boolean,
        isFromNullabilityConstraint: Boolean = false
    ): Boolean = with(extensionTypeContext) {
        val subTypeConstructor = subType.typeConstructor()
        val lowerConstraint = when (typeVariable) {
            is RigidTypeMarker ->
                when {
                    // Foo? (any type which cannot be used as dispatch receiver because of nullability) <: T & Any => ERROR (for K2 only)
                    isK2 && typeVariable.isDefinitelyNotNullType() && !subTypeConstructor.isTypeVariable() &&
                            !AbstractNullabilityChecker.isSubtypeOfAny(extensionTypeContext, subType) -> {
                        return false
                    }
                    /**
                     * Pre-2.1 logic was the following here:
                     *
                     * `Foo <: T?` (T is contained in invariant or contravariant positions of a return type) --> `Foo <: T`
                     * ```
                     * // Example
                     * fun <T> foo(x: T?): Inv<T> {}
                     * fun <K> main(z: K) { val x = foo(z) }
                     * ```
                     * `Foo <: T?` (T isn't contained there) -- `Foo!! <: T`
                     * ```
                     * // Example:
                     * fun <T> foo(x: T?) {}
                     * fun <K> main(z: K) { foo(z) }
                     * ```
                     * In 2.1 (see [org.jetbrains.kotlin.config.LanguageFeature.InferenceEnhancementsIn21])
                     * we enhanced the logic here, as a conclusion `Foo <: T?` --> `Foo <: T` might be mathematically wrong
                     * (e.g., when Foo is a type parameter with nullable upper bound, and T is a type parameter/variable with not-nullable upper bounds),
                     * thus provoking sometimes an unexpected contradiction,
                     * and it would be more correct always to conclude `Foo!! <: T` instead.
                     * However, such a conclusion would affect the inferred return type in examples like
                     * ```
                     * class Bar<T>(t: T?)
                     * fun <Foo> bar(t: Foo) = Bar(t)
                     * ```
                     *
                     * Here we can infer both `Bar<Foo>` and `Bar<Foo & Any>` without inference problems,
                     * but for us, it's better to infer `Bar<Foo>`, for user convenience and to preserve backward compatibility.
                     * It's exactly the case when we have `Foo <: T?` constraint and have to choose
                     * between `Foo!! <: T` and `Foo <: T`.
                     * While the first conclusion is mathematically correct and the second is not
                     * (it might lead to unexpected contradictions), it's better for us to consider both of them.
                     * That's why we use an inference fork here, to conclude either `Foo <: T` (default conclusion)
                     * or `Foo!! <: T` (secondary conclusion in case the default one provokes contradiction).
                     * A typical example when the default conclusion doesn't work can be found in KT-61227.
                     *
                     * We still infer `Foo!! <: T` without any forking in case
                     * "T isn't contained in invariant or contravariant positions of a return type", as pre-2.1 versions do.
                     */
                    typeVariable.isMarkedNullable() -> {
                        val typeVariableTypeConstructor = typeVariable.typeConstructor()

                        check(typeVariableTypeConstructor is TypeVariableTypeConstructorMarker) {
                            "Unexpected ${typeVariableTypeConstructor::class} class for $typeVariable/$typeVariableTypeConstructor"
                        }

                        val needToMakeDefNotNull =
                            subTypeConstructor.isTypeVariable() ||
                                    !typeVariableTypeConstructor.isContainedInInvariantOrContravariantPositions()

                        val resultType = if (needToMakeDefNotNull) {
                            subType.makeDefinitelyNotNullOrNotNull()
                        } else {
                            val notNullType = subType.withNullability(false)
                            if (addForkPointForDifferentDnnAndMarkedNotNullable(
                                    subType, notNullType, typeVariableTypeConstructor, isFromNullabilityConstraint, isNoInfer
                                )
                            ) {
                                return true
                            }
                            notNullType
                        }

                        when {
                            isK2 -> resultType
                            else ->
                                @OptIn(AllowedToUsedOnlyInK1::class)
                                resultType.withCapturedNonNullProjection()
                        }
                    }
                    // Foo <: T => Foo <: T
                    else -> subType
                }

            is FlexibleTypeMarker -> {
                assertFlexibleTypeVariable(typeVariable)

                when (subType) {
                    is RigidTypeMarker ->
                        when {
                            // Foo <: T! -- Foo! <: T
                            !subType.isMarkedNullable() -> createTrivialFlexibleTypeOrSelf(subType)
                            // Foo? <: T! -- Foo? <: T
                            else -> subType
                            // Both simplifications in this when are unprecise.
                            // It would be more precise to use the following instead
                            //     Foo <: T! -- (Foo!! .. Foo) <: T
                            //     Foo? <: T! -- (Foo!! .. Foo?) <: T
                            // Unfortunately, this attempt breaks too much, see KT-84664
                        }

                    is FlexibleTypeMarker ->
                        // (Foo..Bar) <: T! -- (Foo!! .. Bar) <: T
                        makeLowerBoundDefinitelyNotNullOrNotNull(subType)

                    else -> error("sealed")
                }
            }
            else -> error("sealed")
        }

        addLowerConstraint(typeVariable.typeConstructor(), lowerConstraint, isFromNullabilityConstraint, isNoInfer)

        return true
    }

    /**
     * This function attempts to create a fork point
     * ```
     *               --> (1) Foo <: T
     * Foo <: T? --> |
     *               --> (2) Foo!! <: T
     * ```
     *
     * This is needed for situations like below
     *
     * ```
     * // Example (1)
     * // By default we want to infer Bar<B> here (for backward compatibility & better convenience), we need B <: BT constraint
     * fun <B> goBar(t: B) = Bar(t)
     * class Bar<BT>(t: T?)
     *
     * // Example (2)
     * // But now to avoid type mismatch Bar<B & Any> should be inferred as a return type, so B!! <: BT constraint is needed
     * fun <B> goBar(t: B) = Bar<B & Any>(t)
     * class Bar<BT>(t: BT?)
     * ```
     *
     * The order (1), (2) in a fork is important as we prefer a less-conservative constraint `Foo <: T` to be used.
     *
     * @return true if a fork was created, false otherwise. Does nothing (and returns false) in pre-2.1 versions.
     */
    private fun addForkPointForDifferentDnnAndMarkedNotNullable(
        subType: KotlinTypeMarker,
        notNullSubType: KotlinTypeMarker,
        typeVariableTypeConstructor: TypeConstructorMarker,
        isFromNullabilityConstraint: Boolean,
        isNoInfer: Boolean,
    ): Boolean = with(extensionTypeContext) {
        if (!languageVersionSettings.supportsFeature(InferenceEnhancementsIn21)) return false

        val dnnSubType = subType.makeDefinitelyNotNullOrNotNull()
        if (dnnSubType == notNullSubType) return false

        runForkingPoint {
            for (variant in listOf(notNullSubType, dnnSubType)) {
                fork {
                    addLowerConstraint(typeVariableTypeConstructor, variant, isFromNullabilityConstraint, isNoInfer)
                    true
                }
            }
        }

        return true
    }

    @AllowedToUsedOnlyInK1
    private fun KotlinTypeMarker.withCapturedNonNullProjection(): KotlinTypeMarker =
        if (this is CapturedTypeMarker) {
            with(extensionTypeContext) { withNotNullProjection() }
        } else {
            this
        }

    private fun assertFlexibleTypeVariable(typeVariable: FlexibleTypeMarker) = with(typeSystemContext) {
        assert(typeVariable.lowerBound().typeConstructor() == typeVariable.upperBound().typeConstructor()) {
            "Flexible type variable ($typeVariable) should have bounds with the same type constructor, i.e. (T..T?)"
        }
    }

    /**
     * T! <: Foo <=> T <: Foo!
     * T? <: Foo <=> T <: Foo && Nothing? <: Foo
     * T  <: Foo -- leave as is
     * T & Any <: Foo <=> T <: Foo?
     */
    private fun simplifyUpperConstraint(
        typeVariable: KotlinTypeMarker,
        superType: KotlinTypeMarker,
        isNoInfer: Boolean
    ): Boolean = with(extensionTypeContext) {
        val typeVariableLowerBound = typeVariable.lowerBoundIfFlexible()

        val newUpperConstraintType = when {
            // T & Any <: Foo <=> T <: Foo?
            // T & Any .. T? <: Foo <=> T <: Foo?
            typeVariableLowerBound.isDefinitelyNotNullType() -> superType.withNullability(true)
            // T..T? <: Foo => T <: Foo!
            // Generally, this rule doesn't look correct, for example because substitution [T=Foo?] should lead
            // to CS violation as Foo?..Foo? is simplified as Foo? which is not a subtype of Foo.
            // But otherwise, it leads to some breaking changes and a matter of investigation at (KT-88593)
            typeVariable.isFlexible() -> createTrivialFlexibleTypeOrSelf(superType)
            else -> superType
        }

        val isUpperConstraintMadeFlexible = superType.isRigidType() && newUpperConstraintType.isFlexible()

        addUpperConstraint(
            typeVariableLowerBound.typeConstructor(), newUpperConstraintType, isNoInfer,
            isUpperConstraintMadeFlexibleNotEqualityPosition = isUpperConstraintMadeFlexible && !isEqualityConstraintForFlexibleTypeVariable
        )

        // T? <: Type
        if (typeVariableLowerBound.isMarkedNullable()) {
            // T? <: F (or F! or F?)
            val supertypeIsTypeVariable = newUpperConstraintType.anyBound(::isMyTypeVariable)
            // This only happens for EliminateSecondKindIncorporation because previously such nullability constraints have been
            // introduced via `insideOtherConstraint` which is turned off with this feature.
            //
            // For T? <: F! or T? <: F?, `Nothing?` constraint doesn't bring anything useful
            // But in case of flexible version, might be even harmful (see javaFunctionParamNullability.kt test)
            if (supertypeIsTypeVariable
                && languageVersionSettings.supportsFeature(LanguageFeature.EliminateSecondKindIncorporation)
                && !newUpperConstraintType.upperBoundIfFlexible().isMarkedNullable()
            ) {
                // For T? <: F => add Nothing? <: F
                simplifyLowerConstraint(
                    typeVariable = newUpperConstraintType,
                    subType = nullableNothingType(),
                    isNoInfer,
                    isFromNullabilityConstraint = true
                )
            }

            return supertypeIsTypeVariable || isSubtypeOfByTypeChecker(nullableNothingType(), newUpperConstraintType)
        }

        return true
    }

    private fun simplifyConstraintForPossibleIntersectionSubType(subType: KotlinTypeMarker, superType: KotlinTypeMarker, isNoInfer: Boolean): Boolean? =
        with(extensionTypeContext) {
            @Suppress("NAME_SHADOWING")
            val subType = subType.lowerBoundIfFlexible()

            if (!subType.typeConstructor().isIntersection()) return null

            // TODO: may be we lose flexibility here
            val subIntersectionTypes = (subType.typeConstructor().supertypes()).map { it.lowerBoundIfFlexible() }

            val typeVariables = subIntersectionTypes.filter(::isMyTypeVariable).takeIf { it.isNotEmpty() } ?: return null
            val notTypeVariables = subIntersectionTypes.filterNot(::isMyTypeVariable)

            // todo: may be we can do better then that.
            if (notTypeVariables.isNotEmpty() &&
                AbstractTypeChecker.isSubtypeOf(
                    this as TypeCheckerProviderContext,
                    intersectTypes(notTypeVariables),
                    superType
                )
            ) {
                return true
            }

//       Consider the following example:
//      fun <T> id(x: T): T = x
//      fun <S> id2(x: S?, y: S): S = y
//
//      fun checkLeftAssoc(a: Int?) : Int {
//          return id2(id(a), 3)
//      }
//
//      fun box() : String {
//          return "OK"
//      }
//
//      here we try to add constraint {Any & T} <: S from `id(a)`
//      Previously we thought that if `Any` isn't a subtype of S => T <: S, which is wrong, now we use weaker upper constraint
//      TODO: rethink, maybe we should take nullability into account somewhere else
            if (notTypeVariables.any { AbstractNullabilityChecker.isSubtypeOfAny(this as TypeCheckerProviderContext, it) }) {
                return typeVariables.all { simplifyUpperConstraint(it, superType.withNullability(true), isNoInfer) }
            }

            return typeVariables.all { simplifyUpperConstraint(it, superType, isNoInfer) }
        }

    private fun isSubtypeOfByTypeChecker(subType: KotlinTypeMarker, superType: KotlinTypeMarker) =
        AbstractTypeChecker.isSubtypeOf(this as TypeCheckerState, subType, superType)

    private fun assertInputTypes(subType: KotlinTypeMarker, superType: KotlinTypeMarker): Unit = with(typeSystemContext) {
        if (!AbstractTypeChecker.RUN_SLOW_ASSERTIONS) return
        fun correctType(type: RigidTypeMarker) =
            type.isSingleClassifierType() || type.typeConstructor().let { it.isIntersection() || it.isUnion() }||
                    isMyTypeVariable(type) || type.isError() || type.isIntegerLiteralType()

        assert(subType.bothBounds(::correctType)) {
            "Not singleClassifierType and not intersection subType: $subType"
        }
        assert(superType.bothBounds(::correctType)) {
            "Not singleClassifierType superType: $superType"
        }
    }

    private inline fun KotlinTypeMarker.bothBounds(f: (RigidTypeMarker) -> Boolean) = when (this) {
        is RigidTypeMarker -> f(this)
        is FlexibleTypeMarker -> with(typeSystemContext) { f(lowerBound()) && f(upperBound()) }
        else -> error("sealed")
    }

    private inline fun KotlinTypeMarker.anyBound(f: (RigidTypeMarker) -> Boolean) = when (this) {
        is RigidTypeMarker -> f(this)
        is FlexibleTypeMarker -> with(typeSystemContext) { f(lowerBound()) || f(upperBound()) }
        else -> error("sealed")
    }
}
