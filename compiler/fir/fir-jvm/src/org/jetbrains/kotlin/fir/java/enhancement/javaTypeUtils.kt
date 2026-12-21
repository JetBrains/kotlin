/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.java.enhancement

import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.declarations.FirTypeParameterRef
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.resolve.toClassLikeSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.load.java.typeEnhancement.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.utils.addToStdlib.applyIf
import org.jetbrains.kotlin.utils.addToStdlib.runIf

internal fun ConeKotlinType.enhance(
    session: FirSession,
    qualifiers: IndexedJavaTypeQualifiers,
    featureForWarning: ((index: Int) -> LanguageFeature?)? = null,
): ConeKotlinType? =
    enhanceConeKotlinType(
        session, qualifiers, 0, mutableListOf<Int>().apply { computeSubtreeSizes(this) }, convertErrorsToWarnings = false,
        featureForWarning,
    )

// The index in the lambda is the position of the type component in a depth-first walk of the tree.
// Example: A<B<C, D>, E<F>> - 0<1<2, 3>, 4<5>>. For flexible types, some arguments in the lower bound
// may be replaced with star projections in the upper bound, but otherwise corresponding arguments
// have the same index: (A<B<C>, D>..E<*, F>) -> (0<1<2>, 3>..0<1, 3>). This function precomputes
// the size of each subtree so that we can quickly skip to the next type argument; e.g. result[1] will
// give 3 for B<C, D>, indicating that E<F> is at 1 + 3 = 4.
private fun ConeKotlinType.computeSubtreeSizes(result: MutableList<Int>): Int {
    val index = result.size
    result.add(0) // reserve space at index
    result[index] = 1 + typeArguments.sumOf {
        // Star projections take up one (empty) entry.
        it.type?.computeSubtreeSizes(result) ?: 1.also { result.add(1) }
    }
    return result[index]
}

private fun ConeKotlinType.enhanceConeKotlinType(
    session: FirSession,
    qualifiers: IndexedJavaTypeQualifiers,
    index: Int,
    subtreeSizes: List<Int>,
    convertErrorsToWarnings: Boolean,
    featureForWarning: ((index: Int) -> LanguageFeature?)?,
): ConeKotlinType? {
    return when (this) {
        is ConeFlexibleType -> {
            val lowerResult = lowerBound.enhanceInflexibleType(
                session, TypeComponentPosition.FLEXIBLE_LOWER, qualifiers, index, subtreeSizes,
                precomputedTypeArguments = null,
                isFromDefinitelyNotNullType = false,
                convertErrorToWarning = convertErrorsToWarnings,
                featureForWarning,
            )

            val upperResult = upperBound.enhanceInflexibleType(
                session, TypeComponentPosition.FLEXIBLE_UPPER, qualifiers, index, subtreeSizes,
                precomputedTypeArguments = runIf(isTrivial) { lowerResult?.typeArguments },
                isFromDefinitelyNotNullType = false,
                convertErrorToWarning = convertErrorsToWarnings,
                featureForWarning,
            )

            when {
                lowerResult == null && upperResult == null -> null
                this is ConeRawType -> ConeRawType.create(lowerResult ?: lowerBound, upperResult ?: upperBound)
                else -> coneFlexibleOrSimpleType(session.typeContext, lowerResult ?: lowerBound, upperResult ?: upperBound, isTrivial)
                    .withEnhancedNullabilityAttributeIfRigid()
            }
        }
        is ConeSimpleKotlinType -> enhanceInflexibleType(
            session, TypeComponentPosition.INFLEXIBLE, qualifiers, index, subtreeSizes,
            precomputedTypeArguments = null,
            isFromDefinitelyNotNullType = false,
            convertErrorToWarning = convertErrorsToWarnings,
            featureForWarning,
        )
        else -> null
    }
}

private fun ConeKotlinType.withEnhancedNullabilityAttributeIfRigid(): ConeKotlinType {
    return applyIf(this !is ConeFlexibleType) {
        this.withAttributes(this.attributes.add(CompilerConeAttributes.EnhancedNullability))
    }
}

internal fun ClassId.readOnlyToMutable(): ClassId? {
    return JavaToKotlinClassMap.readOnlyToMutable(this)
}

private fun ClassId.mutableToReadOnly(): ClassId? {
    return JavaToKotlinClassMap.mutableToReadOnly(this)
}

private fun ConeRigidType.enhanceInflexibleType(
    session: FirSession,
    position: TypeComponentPosition,
    qualifiers: IndexedJavaTypeQualifiers,
    index: Int,
    subtreeSizes: List<Int>,
    precomputedTypeArguments: Array<out ConeTypeProjection>?,
    isFromDefinitelyNotNullType: Boolean,
    convertErrorToWarning: Boolean,
    featureForWarning: ((index: Int) -> LanguageFeature?)?,
): ConeRigidType? {
    if (this is ConeDefinitelyNotNullType) {
        return original.enhanceInflexibleType(
            session, position, qualifiers, index, subtreeSizes,
            precomputedTypeArguments, isFromDefinitelyNotNullType = true, convertErrorToWarning, featureForWarning,
        )
    }

    val shouldEnhance = position.shouldEnhance()
    if ((!shouldEnhance && typeArguments.isEmpty()) || this !is ConeLookupTagBasedType) {
        return null
    }

    val effectiveQualifiers = qualifiers(index)
    val enhancedTag = lookupTag.enhanceMutability(effectiveQualifiers, position)

    val nullabilityFromQualifiers = effectiveQualifiers.nullability.takeIf { shouldEnhance }

    val enhanced = enhanceInflexibleType(
        session,
        qualifiers,
        index,
        subtreeSizes,
        isFromDefinitelyNotNullType,
        effectiveQualifiers.definitelyNotNull,
        nullabilityFromQualifiers,
        enhancedTag,
        convertNestedErrorsToWarnings = convertErrorToWarning ||
                effectiveQualifiers.isNullabilityQualifierForWarning &&
                !session.languageVersionSettings.supportsFeature(LanguageFeature.SupportJavaErrorEnhancementOfArgumentsOfWarningLevelEnhanced),
        precomputedTypeArguments,
        featureForWarning,
    )

    return if (enhanced != null &&
        (effectiveQualifiers.isNullabilityQualifierForWarning
                || (effectiveQualifiers.isMutabilityQualifierForWarning && enhancedTag != lookupTag)
                || convertErrorToWarning)
    ) {
        val newAttributes = attributes.add(
            EnhancedTypeForWarningAttribute(
                enhanced.enhancedTypeForWarningOrSelf,
                migrationFeature = when {
                    convertErrorToWarning && effectiveQualifiers.enhancesSomethingForError() ->
                        LanguageFeature.SupportJavaErrorEnhancementOfArgumentsOfWarningLevelEnhanced
                    effectiveQualifiers.isNullabilityQualifierForWarning -> featureForWarning?.invoke(index)
                    else -> null
                },
            )
        )

        if (enhancedTag != lookupTag && !effectiveQualifiers.isMutabilityQualifierForWarning) {
            // Handle case when mutability was enhanced for error and nullability was enhanced for warning.
            enhancedTag.constructType(enhanced.typeArguments, isMarkedNullable, newAttributes)
        } else if (enhancedTag != lookupTag && !effectiveQualifiers.isNullabilityQualifierForWarning) {
            // Handle case when mutability was enhanced for warning and nullability was enhanced for error.
            lookupTag.constructType(enhanced.typeArguments, enhanced.isMarkedNullable, newAttributes)
        } else {
            this.withAttributes(newAttributes).withArguments(enhanced.typeArguments)
        }.applyIf(isFromDefinitelyNotNullType) {
            // If the original type was DNN, we need to wrap the result in a DNN type because `this` is the non-DNN part of the original.
            // In the non-warning case, this happens in the nested call and so `enhanced` is already DNN.
            ConeDefinitelyNotNullType.create(this, session.typeContext)
        }
    } else {
        // It's possible for enhanced (for warning) types to be enhanced again, one instance is when in
        // `JavaClassUseSiteMemberScope.processOverridesForFunctionsWithErasedValueParameter`,
        // `relevantFunctionFromSupertypes` is a substitution override.
        // In this case, the non-enhanced Java method gets a value parameter with an enhanced type.
        // In a situation where this previously enhanced for warning type gets enhanced for error (because of an override, e.g., from a
        // `@PurelyImplements` supertype), we need to remove the enhanced for warning attribute, otherwise we end up with a contradicting,
        // non-flexible(!) type like `EFW(String?) String`.
        enhanced?.withAttributes(enhanced.attributes.remove(EnhancedTypeForWarningAttribute::class))
    }
}

private fun JavaTypeQualifiers.enhancesSomethingForError(): Boolean {
    return !isNullabilityQualifierForWarning && (nullability != null || mutability != null || definitelyNotNull)
}

private fun ConeLookupTagBasedType.enhanceInflexibleType(
    session: FirSession,
    qualifiers: IndexedJavaTypeQualifiers,
    index: Int,
    subtreeSizes: List<Int>,
    isFromDefinitelyNotNullType: Boolean,
    isDefinitelyNotNull: Boolean,
    nullabilityFromQualifiers: NullabilityQualifier?,
    enhancedTag: ConeClassifierLookupTag,
    convertNestedErrorsToWarnings: Boolean,
    precomputedTypeArguments: Array<out ConeTypeProjection>?,
    featureForWarning: ((index: Int) -> LanguageFeature?)?,
): ConeRigidType? {
    val enhancedIsNullable = when (nullabilityFromQualifiers) {
        NullabilityQualifier.NULLABLE -> true
        NullabilityQualifier.NOT_NULL -> false
        else -> isMarkedNullable
    }

    var globalArgIndex = index + 1
    val mergedArguments = precomputedTypeArguments ?: Array(typeArguments.size) { currentArgLocalIndex ->
        val arg = typeArguments[currentArgLocalIndex]
        val currentArgGlobalIndex = globalArgIndex.also { globalArgIndex += subtreeSizes[it] }
        if (arg.type == null && qualifiers(currentArgGlobalIndex).nullability == NullabilityQualifier.FORCE_FLEXIBILITY) {
            // Given `C<T extends @Nullable V>`, unannotated `C<?>` is `C<out (V..V?)>`.
            val typeParameters = this.lookupTag.toClassLikeSymbol(session)?.fir?.typeParameters
            if (typeParameters != null) {
                return@Array createForcedFlexibleOutProjectionInsteadOfStar(session, typeParameters, currentArgLocalIndex)
            }
        }
        arg.type?.enhanceConeKotlinType(
            session,
            qualifiers,
            currentArgGlobalIndex,
            subtreeSizes,
            convertErrorsToWarnings = convertNestedErrorsToWarnings,
            featureForWarning,
        )?.let {
            when (arg.kind) {
                ProjectionKind.IN -> ConeKotlinTypeProjectionIn(it)
                ProjectionKind.OUT -> ConeKotlinTypeProjectionOut(it)
                ProjectionKind.STAR -> ConeStarProjection
                ProjectionKind.INVARIANT -> it
            }
        } ?: typeArguments[currentArgLocalIndex]
    }

    val shouldAddAttribute = nullabilityFromQualifiers == NullabilityQualifier.NOT_NULL && !hasEnhancedNullability
    if (lookupTag == enhancedTag &&
        enhancedIsNullable == isMarkedNullable &&
        !shouldAddAttribute &&
        contentIdentityEqual(mergedArguments, typeArguments)
    ) {
        return null // absolutely no changes
    }

    val mergedAttributes = if (shouldAddAttribute) attributes.add(CompilerConeAttributes.EnhancedNullability) else attributes
    val enhancedType = enhancedTag.constructType(mergedArguments, enhancedIsNullable, mergedAttributes)
    return if (isDefinitelyNotNull || (isFromDefinitelyNotNullType && nullabilityFromQualifiers == null))
        ConeDefinitelyNotNullType.create(enhancedType, session.typeContext) ?: enhancedType
    else
        enhancedType
}

/**
 * Returns a replacement of `?` which would signal that the captured type behind the projection should be flexible.
 *
 * Let this `?` would be a part of some `C<.., ?, ..>` type:
 *
 * @param typeParameters of that C class
 * @param argIndex of the type argument for the considered wildcard
 *
 * For non-recursive type parameters it's just `out <FirstBound>!`
 * For recursive ones, it's `out Any!`
 */
private fun createForcedFlexibleOutProjectionInsteadOfStar(
    session: FirSession,
    typeParameters: List<FirTypeParameterRef>,
    argIndex: Int,
): ConeKotlinTypeProjectionOut {
    val lookupTagsForTypeParameters = typeParameters.mapTo(mutableSetOf()) { it.symbol.toLookupTag() }
    val bounds = typeParameters[argIndex].symbol.fir.bounds

    // If some bounds refer to other type parameters of `C`, return `out Any!`
    // Otherwise, we would return `out SomeBound<.., Y, ..>!` which is totally incorrect as it refers to a type parameter which is not
    // even in the scope of the considered `C<.., ?, ..>` type.
    //
    // From the Java point-of-view `? extends Object` is well-formed for any position, though it's not 100% true for kotlin and `out Any!`.
    // For out-projections in Kotlin source code we require the type to be a subtype of all the bounds, just to avoid suspicious types.
    // But for most cases, they should work well, so e.g., when capturing such a projection, we would make an intersection with all the bounds.
    //
    // Potentially, we might even unconditionally return `out Any!`, but probably it's better to play safe here and only apply it
    // for types which are already in some sense broken.
    if (bounds.any { bound -> bound.coneType.contains { (it as? ConeTypeParameterType)?.lookupTag in lookupTagsForTypeParameters } }) {
        return ConeKotlinTypeProjectionOut(
            ConeFlexibleType(
                StandardTypes.Any,
                StandardTypes.NullableAny,
                isTrivial = true,
            )
        )
    }

    val firstBound = bounds.first().coneType
    return ConeKotlinTypeProjectionOut(
        ConeFlexibleType(
            firstBound.lowerBoundIfFlexible().withNullability(nullable = false, session.typeContext),
            firstBound.upperBoundIfFlexible().withNullability(nullable = true, session.typeContext),
            isTrivial = true,
        )
    )
}

private fun contentIdentityEqual(a: Array<out ConeTypeProjection>, b: Array<out ConeTypeProjection>): Boolean {
    var i = 0
    return a === b || a.size == b.size && a.all { it === b[i++] }
}

private fun ConeClassifierLookupTag.enhanceMutability(
    qualifiers: JavaTypeQualifiers,
    position: TypeComponentPosition
): ConeClassifierLookupTag {
    if (!position.shouldEnhance()) return this
    if (this !is ConeClassLikeLookupTag) return this // mutability is not applicable for type parameters

    when (qualifiers.mutability) {
        MutabilityQualifier.READ_ONLY -> {
            val readOnlyId = classId.mutableToReadOnly()
            if (position == TypeComponentPosition.FLEXIBLE_LOWER && readOnlyId != null) {
                return readOnlyId.toLookupTag()
            }
        }
        MutabilityQualifier.MUTABLE -> {
            val mutableId = classId.readOnlyToMutable()
            if (position == TypeComponentPosition.FLEXIBLE_UPPER && mutableId != null) {
                return mutableId.toLookupTag()
            }
        }
        null -> {}
    }

    return this
}
