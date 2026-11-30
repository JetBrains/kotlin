/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.load.java.typeEnhancement

import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.load.java.AbstractAnnotationTypeQualifierResolver
import org.jetbrains.kotlin.load.java.AnnotationQualifierApplicabilityType
import org.jetbrains.kotlin.load.java.JavaDefaultQualifiers
import org.jetbrains.kotlin.load.java.JavaTypeQualifiersByElementType
import org.jetbrains.kotlin.name.FqNameUnsafe
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.types.model.TypeParameterMarker
import org.jetbrains.kotlin.types.model.TypeSystemContext
import org.jetbrains.kotlin.types.model.TypeVariance

abstract class AbstractSignatureParts<TAnnotation : Any> {
    // TODO: some of this might be better off as parameters
    abstract val annotationTypeQualifierResolver: AbstractAnnotationTypeQualifierResolver<TAnnotation>
    abstract val enableImprovementsInStrictMode: Boolean
    abstract val containerAnnotations: Iterable<TAnnotation>
    abstract val containerApplicabilityType: AnnotationQualifierApplicabilityType
    abstract val containerDefaultTypeQualifiers: JavaTypeQualifiersByElementType?
    abstract val containerIsVarargParameter: Boolean
    abstract val isCovariant: Boolean
    abstract val skipRawTypeArguments: Boolean
    abstract val typeSystem: TypeSystemContext

    /**
     * Enforces computing only the head type constructor (top-level type/main qualifier type), leaving type arguments as is.
     *
     * Currently, it is only true for a part of a second round of type parameter bounds enhancement.
     * See [org.jetbrains.kotlin.fir.java.enhancement.FirSignatureEnhancement.enhanceTypeParameterBoundsSecondRound]
     */
    open val forceOnlyHeadTypeConstructor: Boolean
        get() = false

    abstract val isK2: Boolean

    abstract fun TAnnotation.forceWarning(unenhancedType: KotlinTypeMarker?): Boolean

    abstract val KotlinTypeMarker.annotations: Iterable<TAnnotation>
    abstract val KotlinTypeMarker.enhancedForWarnings: KotlinTypeMarker?
    abstract val KotlinTypeMarker.fqNameUnsafe: FqNameUnsafe?
    abstract fun KotlinTypeMarker.isEqual(other: KotlinTypeMarker): Boolean
    abstract fun KotlinTypeMarker.isArrayOrPrimitiveArray(): Boolean

    abstract val TypeParameterMarker.isFromJava: Boolean

    open val KotlinTypeMarker.isNotNullTypeParameterCompat: Boolean
        get() = false

    open val KotlinTypeMarker.shouldPropagateBoundNullness: Boolean
        get() = true

    private val KotlinTypeMarker.nullabilityQualifier: NullabilityQualifier?
        get() = with(typeSystem) {
            when {
                lowerBoundIfFlexible().isMarkedNullable() -> NullabilityQualifier.NULLABLE
                !upperBoundIfFlexible().isMarkedNullable() -> NullabilityQualifier.NOT_NULL
                else -> null
            }
        }

    private val KotlinTypeMarker.mutabilityQualifier: MutabilityQualifier?
        get() = with(typeSystem) {
            when {
                JavaToKotlinClassMap.isReadOnly(lowerBoundIfFlexible().fqNameUnsafe) -> MutabilityQualifier.READ_ONLY
                JavaToKotlinClassMap.isMutable(upperBoundIfFlexible().fqNameUnsafe) -> MutabilityQualifier.MUTABLE
                else -> null
            }
        }

    private fun KotlinTypeMarker.extractQualifiers(): JavaTypeQualifiers {
        val nullabilityForErrors = nullabilityQualifier
        val nullabilityForErrorsOrWarnings = nullabilityForErrors ?: enhancedForWarnings?.nullabilityQualifier
        val mutabilityForErrors = mutabilityQualifier
        val mutabilityForErrorsOrWarnings = mutabilityQualifier ?: enhancedForWarnings?.mutabilityQualifier
        val isNotNullTypeParameter = with(typeSystem) { isDefinitelyNotNullType() } || isNotNullTypeParameterCompat
        return JavaTypeQualifiers(
            nullability = nullabilityForErrorsOrWarnings,
            mutability = mutabilityForErrorsOrWarnings,
            definitelyNotNull = isNotNullTypeParameter,
            isNullabilityQualifierForWarning = nullabilityForErrorsOrWarnings != nullabilityForErrors,
            isMutabilityQualifierForWarning = mutabilityForErrorsOrWarnings != mutabilityForErrors,
        )
    }

    private fun TypeAndDefaultQualifiers.extractQualifiersFromAnnotations(defaultTypeQualifier: JavaDefaultQualifiers?): JavaTypeQualifiers {
        if (type == null && with(typeSystem) { typeParameterForArgument?.getVariance() } == TypeVariance.IN) {
            // Star projections can only be enhanced in one way: `?` -> `? extends <something>`. Given a Kotlin type `C<in T>
            // (declaration-site variance), this is not a valid enhancement due to conflicting variances.
            return JavaTypeQualifiers.NONE
        }

        val isHeadTypeConstructor = typeParameterForArgument == null
        val typeAnnotations = type?.annotations ?: emptyList()
        val typeParameterUse = with(typeSystem) { type?.typeConstructor()?.getTypeParameterClassifier() }
        val typeParameterBounds = containerApplicabilityType == AnnotationQualifierApplicabilityType.TYPE_PARAMETER_BOUNDS
        val composedAnnotation = when {
            !isHeadTypeConstructor -> typeAnnotations
            !typeParameterBounds && enableImprovementsInStrictMode && type?.isArrayOrPrimitiveArray() == true ->
                // We don't apply container type use annotations to avoid double applying them like with arrays:
                //      @NotNull Integer [] f15();
                // Otherwise, in the example above we would apply `@NotNull` to `Integer` (i.e. array element; as TYPE_USE annotation)
                // and to entire array (as METHOD annotation).
                // In other words, we prefer TYPE_USE target of an annotation, and apply the annotation only according to it, if it's present.
                // See KT-24392 for more details.
                containerAnnotations.filter { !annotationTypeQualifierResolver.isTypeUseAnnotation(it) } + typeAnnotations
            else -> containerAnnotations + typeAnnotations
        }

        val annotationsMutability = annotationTypeQualifierResolver.extractMutability(composedAnnotation) { forceWarning(type) }
        val annotationsNullability = annotationTypeQualifierResolver.extractNullability(composedAnnotation) { forceWarning(type) }
        if (annotationsNullability != null) {
            return JavaTypeQualifiers(
                nullability = annotationsNullability.qualifier,
                mutability = annotationsMutability?.qualifier,
                definitelyNotNull = annotationsNullability.qualifier == NullabilityQualifier.NOT_NULL && typeParameterUse != null,
                isNullabilityQualifierForWarning = annotationsNullability.isForWarningOnly,
                isMutabilityQualifierForWarning = annotationsMutability?.isForWarningOnly == true,
            )
        }

        val referencedParameterBoundsNullability = typeParameterUse?.boundsNullability
        // For type parameter uses, we have *three* options:
        //   T!! - NOT_NULL, isNotNullTypeParameter = true
        //         happens if T is bounded by @NotNull (technically !! is redundant) or context says unannotated
        //         type parameters are non-null;
        //   T   - NOT_NULL, isNotNullTypeParameter = false
        //         happens if T is bounded by @Nullable (should it? see *) or context says unannotated types in general are non-null;
        //   T?  - NULLABLE, isNotNullTypeParameter = false
        //         happens if context says unannotated types in general are nullable.
        //   (*)   in this questionable case K1 counts parameter use-sites as not null, and K2 as flexible if has no other context
        //         see getDefaultNullability implementations
        // For other types, this is more straightforward (just take nullability from the context).
        // TODO: clean up the representation of those cases in JavaTypeQualifiers
        val defaultNullability = getDefaultNullability(referencedParameterBoundsNullability, defaultTypeQualifier)
        val definitelyNotNull =
            referencedParameterBoundsNullability?.qualifier == NullabilityQualifier.NOT_NULL ||
                    (typeParameterUse != null && defaultTypeQualifier?.definitelyNotNull == true)

        // We should also enhance this type to satisfy the bound of the type parameter it is instantiating:
        // for C<T extends @NotNull V>, C<X!> becomes C<X!!> regardless of the above.
        val substitutedParameterBoundsNullability = typeParameterForArgument?.boundsNullability
            ?.let { if (it.qualifier == NullabilityQualifier.NULLABLE) it.copy(qualifier = NullabilityQualifier.FORCE_FLEXIBILITY) else it }
        val result = mostSpecific(substitutedParameterBoundsNullability, defaultNullability)
        return JavaTypeQualifiers(
            nullability = result?.qualifier,
            mutability = annotationsMutability?.qualifier,
            definitelyNotNull = definitelyNotNull,
            isNullabilityQualifierForWarning = result?.isForWarningOnly == true,
            isMutabilityQualifierForWarning = annotationsMutability?.isForWarningOnly == true,
        )
    }

    private fun TypeAndDefaultQualifiers.extractDefaultQualifier(): JavaDefaultQualifiers? {
        val isHeadTypeConstructor = typeParameterForArgument == null
        val typeParameterBounds = containerApplicabilityType == AnnotationQualifierApplicabilityType.TYPE_PARAMETER_BOUNDS
        val applicabilityType = when {
            isHeadTypeConstructor || typeParameterBounds -> containerApplicabilityType
            else -> AnnotationQualifierApplicabilityType.TYPE_USE
        }
        return defaultQualifiers?.get(applicabilityType)
    }

    protected open fun getDefaultNullability(
        referencedParameterBoundsNullability: NullabilityQualifierWithMigrationStatus?,
        defaultTypeQualifiers: JavaDefaultQualifiers?
    ): NullabilityQualifierWithMigrationStatus? {
        val defaultNullability = defaultTypeQualifiers?.nullabilityQualifier
        return defaultNullability?.takeIf { defaultTypeQualifiers.preferQualifierOverBound }
            ?: referencedParameterBoundsNullability?.takeIf { it.qualifier == NullabilityQualifier.NOT_NULL }
            ?: defaultNullability
    }

    private fun mostSpecific(
        a: NullabilityQualifierWithMigrationStatus?,
        b: NullabilityQualifierWithMigrationStatus?
    ): NullabilityQualifierWithMigrationStatus? {
        if (a == null) return b // null < not null
        if (b == null) return a
        if (a.isForWarningOnly && !b.isForWarningOnly) return b // warnings < errors
        if (!a.isForWarningOnly && b.isForWarningOnly) return a
        if (a.qualifier < b.qualifier) return b // T! < T? < T
        if (a.qualifier > b.qualifier) return a
        return b // they are equal
    }

    private val TypeParameterMarker.boundsNullability: NullabilityQualifierWithMigrationStatus?
        get() = with(typeSystem) {
            if (!isFromJava) return null
            val bounds = getUpperBounds()
            if (bounds.all { it.isError() }) return null

            val haveNullabilityQualifier = bounds.filter { it.nullabilityQualifier != null }
            val haveEnhancedForWarnings by lazy(LazyThreadSafetyMode.NONE) { bounds.mapNotNull { it.enhancedForWarnings } }

            val enhancedBounds = when {
                // TODO: what if e.g. one bound is nullable and another is not null for warnings?
                haveNullabilityQualifier.isNotEmpty() -> {
                    if (haveNullabilityQualifier.none { it.shouldPropagateBoundNullness }) {
                        // Bounds contain only annotations which should not propagate nullability.
                        // Currently, this is only true for JSpecify annotations.
                        // However, use-site type arguments should be made flexible in case they are not covered by another qualifier.
                        // See KT-65594 as an example.
                        return NullabilityQualifierWithMigrationStatus(NullabilityQualifier.FORCE_FLEXIBILITY, isForWarningOnly = false)
                    }

                    bounds
                }
                haveEnhancedForWarnings.isNotEmpty() -> {
                    if (haveEnhancedForWarnings.none { it.shouldPropagateBoundNullness }) {
                        // Bounds contain only annotations which should not propagate nullability.
                        // Currently, this is only true for JSpecify annotations.
                        // However, use-site type arguments should be made flexible in case they are not covered by another qualifier.
                        // See KT-65594 as an example.
                        return NullabilityQualifierWithMigrationStatus(NullabilityQualifier.FORCE_FLEXIBILITY, isForWarningOnly = true)
                    }

                    haveEnhancedForWarnings
                }
                else -> return null
            }
            val qualifier = if (enhancedBounds.all { it.isNullableType() }) NullabilityQualifier.NULLABLE else NullabilityQualifier.NOT_NULL
            return NullabilityQualifierWithMigrationStatus(qualifier, isForWarningOnly = enhancedBounds !== bounds)
        }

    fun KotlinTypeMarker.computeIndexedQualifiers(
        overrides: Iterable<KotlinTypeMarker>,
        predefined: TypeEnhancementInfo?,
        ignoreDeclarationNullabilityAnnotations: Boolean = false
    ): IndexedJavaTypeQualifiers {
        val indexedThisType = toIndexed()
        val indexedFromSupertypes = overrides.map { it.toIndexed() }

        val isCovariantlyOverriddenWithDifferentTypeConstructor =
            isCovariant && overrides.any { !this@computeIndexedQualifiers.isEqual(it) }

        val computedResult = Array(if (forceOnlyHeadTypeConstructor) 1 else indexedThisType.size) { index ->
            val defaultQualifier by lazy(mode = LazyThreadSafetyMode.NONE) { indexedThisType[index].extractDefaultQualifier() }

            if (index > 0 && isCovariantlyOverriddenWithDifferentTypeConstructor) {
                return@Array when {
                    isK2 && defaultQualifier?.preferQualifierOverSupertype == true ->
                        // Specifically, for JSpecify, when the return type is covariant, declaration-site qualifiers are used to determine
                        // nullity, so we just ignore the overridden's types.
                        // This is true in general for JSpecify, but that is not working yet (KT-71441).
                        //
                        // Generally, it's controversial because the argument might contradict to overridden type
                        // (see the comment at the else branch below) but it's been requested by the JSpecify team at KT-78541.
                        // TODO: Let's reconsider this behavior at some point (KT-83384)
                        indexedThisType[index].extractQualifiersFromAnnotations(defaultQualifier)
                    else ->
                        // The covariant case may be hard, e.g., in the superclass the return may be Super<T>,
                        // but in the subclass it may be Derived, which is declared to extend Super<T>, and propagating
                        // data here is highly non-trivial. So we only look at the head type constructor
                        // (outermost type), unless the type in the subclass is interchangeable with all the types in superclasses:
                        // e.g., we have (Mutable)List<String!>! in the subclass and { List<String!>, (Mutable)List<String>! },
                        // from superclasses.
                        JavaTypeQualifiers.NONE
                }
            }

            val qualifiers = indexedThisType[index].extractQualifiersFromAnnotations(defaultQualifier)
            val superQualifiers = indexedFromSupertypes.mapNotNull { it.getOrNull(index)?.type?.extractQualifiers() }
            qualifiers.computeQualifiersForOverride(
                superQualifiers,
                index == 0 && isCovariant,
                index == 0 && containerIsVarargParameter,
                ignoreDeclarationNullabilityAnnotations
            )
        }
        return { index -> predefined?.map?.get(index) ?: computedResult.getOrElse(index) { JavaTypeQualifiers.NONE } }
    }

    private fun <T> T.flattenTree(result: MutableList<T>, children: (T) -> Iterable<T>?) {
        result.add(this)
        children(this)?.forEach { it.flattenTree(result, children) }
    }

    private fun <T> T.flattenTree(children: (T) -> Iterable<T>?): List<T> =
        ArrayList<T>(1).also { flattenTree(it, children) }

    private fun KotlinTypeMarker.extractAndMergeDefaultQualifiers(oldQualifiers: JavaTypeQualifiersByElementType?) =
        annotationTypeQualifierResolver.extractAndMergeDefaultQualifiers(oldQualifiers, annotations)

    private fun KotlinTypeMarker.toIndexed(): List<TypeAndDefaultQualifiers> = with(typeSystem) {
        TypeAndDefaultQualifiers(this@toIndexed, extractAndMergeDefaultQualifiers(containerDefaultTypeQualifiers), null).flattenTree {
            // Enhancement of raw type arguments may enter a loop in FE1.0.
            if (skipRawTypeArguments && it.type?.isRawType() == true) return@flattenTree null
            val typeConstructor = it.type?.typeConstructor() ?: return@flattenTree null
            List(typeConstructor.parametersCount()) { index ->
                val parameter = typeConstructor.getParameter(index)
                val arg = it.type.getArgument(index)
                val type = arg.getType()
                if (type == null) {
                    TypeAndDefaultQualifiers(null, it.defaultQualifiers, parameter)
                } else {
                    TypeAndDefaultQualifiers(type, type.extractAndMergeDefaultQualifiers(it.defaultQualifiers), parameter)
                }
            }
        }
    }

    private class TypeAndDefaultQualifiers(
        val type: KotlinTypeMarker?,
        val defaultQualifiers: JavaTypeQualifiersByElementType?,
        val typeParameterForArgument: TypeParameterMarker?
    )
}

typealias IndexedJavaTypeQualifiers = (Int) -> JavaTypeQualifiers
