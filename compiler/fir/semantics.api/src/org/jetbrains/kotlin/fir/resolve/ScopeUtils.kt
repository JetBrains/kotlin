/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionAndScopeSessionHolder
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.resolve.substitution.ConeRawScopeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.scopes.*
import org.jetbrains.kotlin.fir.scopes.impl.FirScopeWithCallableCopyReturnTypeUpdater
import org.jetbrains.kotlin.fir.scopes.impl.FirTypeIntersectionScope
import org.jetbrains.kotlin.fir.scopes.impl.dynamicMembersStorage
import org.jetbrains.kotlin.fir.scopes.impl.getOrBuildScopeForIntegerConstantOperatorType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveBoundsToPhaseWithCallableMembersInSupertypes
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.ConeClassLikeTypeImpl
import org.jetbrains.kotlin.name.ClassId

context(c: SessionAndScopeSessionHolder)
fun FirSmartCastExpression.smartcastScope(
    requiredMembersPhase: FirResolvePhase? = null,
): FirTypeScope? {
    val smartcastType = smartcastTypeWithoutNullableNothing?.coneType ?: smartcastType.coneType
    val smartcastScope = smartcastType.scope(
        callableCopyTypeCalculator = CallableCopyTypeCalculator.DoNothing,
        requiredMembersPhase = requiredMembersPhase,
    )

    if (isStable) {
        return smartcastScope
    }

    val originalScope = originalExpression.resolvedType.scope(
        callableCopyTypeCalculator = CallableCopyTypeCalculator.DoNothing,
        requiredMembersPhase = requiredMembersPhase,
    ) ?: return smartcastScope

    if (smartcastScope == null) {
        return originalScope
    }
    return FirUnstableSmartcastTypeScope(smartcastScope, originalScope)
}

context(c: SessionAndScopeSessionHolder)
fun ConeClassLikeType.delegatingConstructorScope(
    derivedClass: FirClassSymbol<*>,
    outerType: ConeClassLikeType?
): FirScope? {
    val symbolForScope = toClassLikeSymbol() ?: return null

    val substitutor = when {
        outerType != null -> {
            val outerFir = outerType.lookupTag.toClassSymbol()?.fir ?: return null
            substitutorByMap(
                createSubstitutionForScope(outerFir.typeParameters, outerType, c.session),
                c.session,
            )
        }
        else -> ConeSubstitutor.Empty
    }

    return symbolForScope.fir.scopeForConstructors(substitutor, derivedClass)
}

fun ConeKotlinType.scope(
    useSiteSession: FirSession,
    scopeSession: ScopeSession,
    callableCopyTypeCalculator: CallableCopyTypeCalculator,
    requiredMembersPhase: FirResolvePhase?,
): FirTypeScope? {
    val scope = scope(useSiteSession, scopeSession, requiredMembersPhase) ?: return null
    if (callableCopyTypeCalculator == CallableCopyTypeCalculator.DoNothing) return scope
    return FirScopeWithCallableCopyReturnTypeUpdater(scope, callableCopyTypeCalculator)
}

context(c: SessionAndScopeSessionHolder)
fun ConeKotlinType.scope(
    callableCopyTypeCalculator: CallableCopyTypeCalculator,
    requiredMembersPhase: FirResolvePhase?,
): FirTypeScope? {
    return scope(c.session, c.scopeSession, callableCopyTypeCalculator, requiredMembersPhase)
}

private fun ConeKotlinType.scope(
    useSiteSession: FirSession,
    scopeSession: ScopeSession,
    requiredMembersPhase: FirResolvePhase?,
): FirTypeScope? = when (this) {
    is ConeErrorType -> null
    is ConeClassLikeType -> {
        classScope(
            useSiteSession,
            scopeSession,
            requiredMembersPhase,
        )
    }
    is ConeTypeParameterType -> {
        val symbol = lookupTag.symbol
        scopeSession.ensureRequiredMembersPhase(
            symbol,
            TYPE_PARAMETER_REQUIRED_MEMBERS_PHASE_KEY,
            requiredMembersPhase,
            // The build requests the scopes of the bounds with the same phase
            resolveOwner = {},
            resolveHierarchy = { symbol.lazyResolveBoundsToPhaseWithCallableMembersInSupertypes(useSiteSession, it) },
        )

        scopeSession.getOrBuild(symbol, TYPE_PARAMETER_SCOPE_KEY) {
            val intersectionType = ConeTypeIntersector.intersectTypes(
                useSiteSession.typeContext,
                symbol.resolvedBounds.map { it.coneType }
            )

            intersectionType.scope(useSiteSession, scopeSession, requiredMembersPhase) ?: FirTypeScope.Empty
        }
    }
    is ConeRawType -> lowerBound.scope(useSiteSession, scopeSession, requiredMembersPhase)
    is ConeDynamicType -> useSiteSession.dynamicMembersStorage.getDynamicScopeFor(scopeSession)
    is ConeFlexibleType -> lowerBound.scope(useSiteSession, scopeSession, requiredMembersPhase)
    is ConeIntersectionType -> FirTypeIntersectionScope.prepareIntersectionScope(
        useSiteSession,
        FirIntersectionScopeOverrideChecker(useSiteSession),
        intersectedTypes.mapNotNullTo(mutableListOf()) {
            it.scope(useSiteSession, scopeSession, requiredMembersPhase)
        },
        this
    )

    is ConeDefinitelyNotNullType -> original.scope(useSiteSession, scopeSession, requiredMembersPhase)
    is ConeIntegerConstantOperatorType -> scopeSession.getOrBuildScopeForIntegerConstantOperatorType(useSiteSession, this)
    is ConeIntegerLiteralConstantType -> error("ILT should not be in receiver position")
    // See testData/diagnostics/tests/inference/builderInference/memberScopeOfCapturedTypeForPostponedCall.kt
    is ConeCapturedType -> {
        val supertypes =
            constructor.supertypes?.takeIf { it.isNotEmpty() }
                ?: listOf(StandardTypes.Any)
        useSiteSession.typeContext.intersectTypes(supertypes).scope(useSiteSession, scopeSession, requiredMembersPhase)
    }
    is ConeUnionType -> {
        val nonErrorComponent = nonErrorComponent(useSiteSession)
        if (nonErrorComponent.lowerBoundIfFlexible().isNothing) {
            // The scope of `Nothing | X` and `Nothing! | X` is the scope of `X`.
            errorComponents(useSiteSession).singleOrNull()?.let {
                return it.scope(useSiteSession, scopeSession, requiredMembersPhase)
            }
        }
        // In all other cases, it's the scope of the non-error component (possibly `Nothing`).
        nonErrorComponent.scope(useSiteSession, scopeSession, requiredMembersPhase)
    }
    is ConeErrornessDimensionType -> useSiteSession.typeContext.intersectTypes(supertypes(useSiteSession.typeContext))
        .scope(useSiteSession, scopeSession, requiredMembersPhase)
    else -> null
}

private fun ConeClassLikeType.classScope(
    useSiteSession: FirSession,
    scopeSession: ScopeSession,
    requiredMembersPhase: FirResolvePhase?,
): FirTypeScope? {
    val fullyExpandedType = fullyExpandedType(useSiteSession)
    // A type alias may expand to a union type
    if (fullyExpandedType !is ConeClassLikeType) return fullyExpandedType.scope(useSiteSession, scopeSession, requiredMembersPhase)
    val fir = fullyExpandedType.lookupTag.toClassSymbol(useSiteSession)?.fir ?: return null
    val substitutor = when {
        attributes.contains(CompilerConeAttributes.RawType) -> ConeRawScopeSubstitutor(useSiteSession)
        else -> substitutorByMap(
            createSubstitutionForScope(fir.typeParameters, fullyExpandedType, useSiteSession),
            useSiteSession,
        )
    }

    return fir.scopeForClass(
        substitutor,
        useSiteSession,
        scopeSession,
        memberOwnerClass = null,
        memberOwnerLookupTag = lookupTag,
        requiredMembersPhase,
    )
}

fun FirClassLikeSymbol<*>.defaultType(): ConeClassLikeType = fir.defaultType()

fun FirClassLikeDeclaration.defaultType(): ConeClassLikeType =
    ConeClassLikeTypeImpl(
        symbol.toLookupTag(),
        typeParameters.map {
            ConeTypeParameterType(
                it.symbol.toLookupTag(),
                isMarkedNullable = false
            )
        }.toTypedArray(),
        isMarkedNullable = false
    )

fun ClassId.defaultType(parameters: List<FirTypeParameterSymbol>): ConeClassLikeType =
    ConeClassLikeTypeImpl(
        this.toLookupTag(),
        parameters.map {
            ConeTypeParameterType(
                it.toLookupTag(),
                isMarkedNullable = false
            )
        }.toTypedArray(),
        isMarkedNullable = false,
    )

val TYPE_PARAMETER_SCOPE_KEY: ScopeSessionKey<FirTypeParameterSymbol, FirTypeScope> = scopeSessionKey()

private val TYPE_PARAMETER_REQUIRED_MEMBERS_PHASE_KEY: ScopeSessionKey<FirTypeParameterSymbol, FirRequiredMembersPhaseStamp> =
    requiredMembersPhaseStampKey()
