/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.utils

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.diagnostics.KaDiagnosticWithPsi
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.asKaDiagnostic
import org.jetbrains.kotlin.analysis.api.fir.types.KaFirType
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithSource
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.analysis.checkers.typeParameterSymbols
import org.jetbrains.kotlin.fir.analysis.diagnostics.toFirDiagnostics
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.fullyExpandedClass
import org.jetbrains.kotlin.fir.declarations.utils.superConeTypes
import org.jetbrains.kotlin.fir.diagnostics.ConeDiagnostic
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.createConeSubstitutorFromTypeArguments
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.types.TypeApproximatorConfiguration
import org.jetbrains.kotlin.types.TypeCheckerState
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.model.CaptureStatus
import org.jetbrains.kotlin.types.model.convertVariance
import org.jetbrains.kotlin.util.bfs
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance

/**
 * Returns whether [subclass] is a strict subtype of [superclass]. Resolves [subclass] to [FirResolvePhase.SUPER_TYPES].
 */
@KaImplementationDetail
fun isSubclassOf(
    subclass: FirClass,
    superclass: FirClass,
    useSiteSession: FirSession,
    allowIndirectSubtyping: Boolean = true,
): Boolean {
    subclass.lazyResolveToPhase(FirResolvePhase.SUPER_TYPES)

    if (subclass.superConeTypes.any { it.toRegularClassSymbol(useSiteSession) == superclass.symbol }) return true
    if (!allowIndirectSubtyping) return false

    subclass.superConeTypes.forEach { superType ->
        val superOfSub = superType.toRegularClassSymbol(useSiteSession) ?: return@forEach
        if (isSubclassOf(superOfSub.fir, superclass, useSiteSession, allowIndirectSubtyping = true)) return true
    }
    return false
}

/**
 * @see org.jetbrains.kotlin.analysis.api.types.KaType.abbreviation
 */
context(analysisSession: KaFirSession)
internal fun buildAbbreviatedType(coneType: ConeSimpleKotlinType): KaUsualClassType? {
    return coneType.abbreviatedType?.let { abbreviatedConeType ->
        // If the resulting type is an error type, the abbreviated type couldn't be resolved. As per the contract of
        // `KaType.abbreviatedType`, we should return `null` in such cases. The user can then fall back to the expanded type.
        abbreviatedConeType.asKaType() as? KaUsualClassType
    }
}

internal fun ProjectionKind.toVariance(): Variance = when (this) {
    ProjectionKind.OUT -> Variance.OUT_VARIANCE
    ProjectionKind.IN -> Variance.IN_VARIANCE
    ProjectionKind.INVARIANT -> Variance.INVARIANT
    ProjectionKind.STAR -> error("KtStarProjectionTypeArgument should not be directly created")
}

internal enum class ConeSupertypeCalculationMode {
    /**
     * Type arguments of supertypes will be kept as-is, e.g. `Foo<A>` in `class Bar<A> : Foo<A>` will remain the same.
     */
    NO_SUBSTITUTION,

    /**
     * The type arguments of supertypes will be substituted with the actual type arguments of the original subtype.
     */
    SUBSTITUTE,

    /**
     * In addition to [SUBSTITUTE], the resulting supertypes will also be approximated.
     */
    SUBSTITUTE_AND_APPROXIMATE;

    companion object {
        fun substitution(shouldApproximate: Boolean): ConeSupertypeCalculationMode = when {
            shouldApproximate -> SUBSTITUTE_AND_APPROXIMATE
            else -> SUBSTITUTE
        }
    }
}

/**
 * Returns the strict supertypes of this [ConeKotlinType], i.e. all its supertypes except itself.
 */
internal fun ConeKotlinType.getAllStrictSupertypes(
    session: FirSession,
    calculationMode: ConeSupertypeCalculationMode,
): Sequence<ConeKotlinType> =
    listOf(this)
        .bfs { it.getDirectSupertypes(session, calculationMode).iterator() }
        .drop(1)

internal fun ConeKotlinType.getDirectSupertypes(
    session: FirSession,
    calculationMode: ConeSupertypeCalculationMode,
): Sequence<ConeKotlinType> {
    return when (this) {
        // We also need to collect those on `upperBound` due to nullability.
        is ConeFlexibleType ->
            lowerBound.getDirectSupertypes(session, calculationMode) + upperBound.getDirectSupertypes(session, calculationMode)
        is ConeDefinitelyNotNullType -> original.getDirectSupertypes(session, calculationMode).map {
            ConeDefinitelyNotNullType.create(it, session.typeContext) ?: it
        }
        is ConeIntersectionType -> intersectedTypes.asSequence().flatMap { it.getDirectSupertypes(session, calculationMode) }
        is ConeUnionType -> sequenceOf(if (primaryType.canBeNull(session)) StandardTypes.NullableAny else StandardTypes.Any)
        is ConeCapturedType -> constructor.supertypes.orEmpty().asSequence().adjustSupertypes(this, session, calculationMode)
        is ConeErrorType -> emptySequence()
        is ConeLookupTagBasedType -> calculateSupertypes(session, calculationMode)
        else -> emptySequence()
    }.distinct()
}

private fun ConeLookupTagBasedType.calculateSupertypes(
    session: FirSession,
    calculationMode: ConeSupertypeCalculationMode,
): Sequence<ConeKotlinType> {
    val symbol = lookupTag.toSymbol(session) ?: return emptySequence()
    val superTypes = symbol.getUnsubstitutedSupertypes(session)

    if (superTypes.isEmpty()) {
        return emptySequence()
    }

    if (calculationMode == ConeSupertypeCalculationMode.NO_SUBSTITUTION) {
        return superTypes.asSequence().adjustSupertypes(this, session, calculationMode)
    }

    return substituteSuperTypes(symbol, superTypes, session, calculationMode)
}

private fun FirClassifierSymbol<*>.getUnsubstitutedSupertypes(session: FirSession): List<ConeKotlinType> {
    return when (this) {
        is FirAnonymousObjectSymbol -> resolvedSuperTypes
        is FirRegularClassSymbol -> resolvedSuperTypes
        is FirTypeAliasSymbol -> fullyExpandedClass(session)?.resolvedSuperTypes ?: emptyList()
        is FirTypeParameterSymbol -> resolvedBounds.map { it.coneType }
    }
}

private fun ConeLookupTagBasedType.substituteSuperTypes(
    symbol: FirClassifierSymbol<*>,
    superTypes: List<ConeKotlinType>,
    session: FirSession,
    calculationMode: ConeSupertypeCalculationMode,
): Sequence<ConeKotlinType> {
    val typeParameterSymbols = symbol.typeParameterSymbols
        ?: return superTypes.asSequence().adjustSupertypes(this, session, calculationMode)
    val argumentTypes = (session.typeContext.captureArguments(this, CaptureStatus.FROM_EXPRESSION)?.toList()
        ?: this.typeArguments.mapNotNull { it.type })

    if (typeParameterSymbols.size != argumentTypes.size) {
        // Should not happen in valid code
        return emptySequence()
    }

    val substitutor = substitutorByMap(typeParameterSymbols.zip(argumentTypes).toMap(), session)
    return superTypes.asSequence().map { substitutor.substituteOrSelf(it) }
        .adjustSupertypes(this, session, calculationMode)
}

/**
 * Adjust supertypes of the given [baseType].
 *
 * The refinement consists of two steps:
 * - Supertype approximation to denotable types. Only performed when [calculationMode] is [ConeSupertypeCalculationMode.SUBSTITUTE_AND_APPROXIMATE].
 * - Supertype nullability adjustment. Performed using [adjustSupertypeNullability] regardless of [calculationMode].
 */
private fun Sequence<ConeKotlinType>.adjustSupertypes(
    baseType: ConeKotlinType,
    session: FirSession,
    calculationMode: ConeSupertypeCalculationMode,
): Sequence<ConeKotlinType> {
    return map { type ->
        if (calculationMode == ConeSupertypeCalculationMode.SUBSTITUTE_AND_APPROXIMATE) {
            session.typeApproximator.approximateToSuperType(
                type,
                TypeApproximatorConfiguration.FinalApproximationAfterResolutionAndInference
            ) ?: type
        } else {
            type
        }.adjustSupertypeNullability(baseType, session.typeContext)
    }
}

/**
 * Adjusts nullability of supertype [this] based on [subType] nullability.
 * Updates the nullability of [this] to nullable if [subType] is nullable.
 * Otherwise, when [subType] is not nullable, the nullability of [this] is not affected.
 *
 * It's necessary for various cases.
 * If [subType] is a regular class type, then all of its supertypes are non-nullable as they are taken from the class symbol,
 * and it's prohibited to inherit from a nullable class:
 * ```kotlin
 * class MyClass: MyInterface // MyInterface? is not allowed
 *
 * fun main(nullableType: MyClass?) {}
 * ```
 * But some concrete type instance could be marked as nullable. Then, the supertype needs to be marked nullable as well.
 * This way, we can avoid inconsistencies such as `MyClass? <: MyInterface`.
 *
 * The same goes for type parameters. If some type parameter already has a nullable upperbound, then nothing needs to be done.
 * However, if some type parameter doesn't have a nullable upperbound and is marked as nullable on the use-site instead,
 * the upperbound needs to be marked nullable as well:
 * ```kotlin
 * class Foo<T : Number>(nullableType: T?) {}
 * ```
 *
 * Note that we cannot just always use the nullability of the subtype while completely ignoring the supertype nullability.
 * That would break the cases for type parameters with nullable upperbounds:
 * ```kotlin
 * class Foo<T : Number?>(nullableType: T) {}
 * ```
 * In this case, `T: Number?` would be turned into `T: Number` (as `T` is not marked as nullable), which is incorrect.
 */
private fun <T : ConeKotlinType> T.adjustSupertypeNullability(
    subType: ConeKotlinType,
    typeContext: ConeTypeContext
): T {
    if (hasFlexibleMarkedNullability && subType.hasFlexibleMarkedNullability) return this

    return withNullability(isMarkedNullable || subType.isMarkedNullable, typeContext)
}

context(analysisSession: KaFirSession)
internal fun <C : ConeKotlinType, T : KaType> createTypePointer(
    coneType: C,
    typeFactory: (C, KaFirSession) -> T?,
): KaTypePointer<T> {
    val coneTypePointer = coneType.createPointer(ConeTypeRecursionGuard())
    return KaGenericTypePointer(coneTypePointer, typeFactory)
}

private class KaGenericTypePointer<C : ConeKotlinType, T : KaType>(
    private val coneTypePointer: ConeTypePointer<C>,
    private val typeFactory: (C, KaFirSession) -> T?,
) : KaTypePointer<T> {
    override fun restore(session: KaSession): T? {
        requireIsInstance<KaFirSession>(session)

        val coneType = coneTypePointer.restore(analysisSession = session, guard = ConeTypeRecursionGuard()) ?: return null
        return typeFactory(coneType, session)
    }
}

context(analysisSession: KaFirSession)
internal fun FirQualifiedAccessExpression.createSubstitutorFromTypeArguments(
    discardErrorTypes: Boolean = false,
): KaSubstitutor? =
    createConeSubstitutorFromTypeArguments(analysisSession.firSession, discardErrorTypes)?.toKaSubstitutor()

context(analysisSession: KaFirSession)
internal fun ConeSubstitutor.toKaSubstitutor(): KaSubstitutor =
    analysisSession.firSymbolBuilder.typeBuilder.buildSubstitutor(this)

context(analysisSession: KaFirSession)
internal fun ConeKotlinType.asKaType(): KaType = analysisSession.firSymbolBuilder.typeBuilder.buildKtType(this)

context(analysisSession: KaFirSession)
internal fun ConeDiagnostic.asKaDiagnostic(source: KtSourceElement): KaDiagnosticWithPsi<*>? {
    val firDiagnostic = toFirDiagnostics(analysisSession.firSession, source, callOrAssignmentSource = null).firstOrNull() ?: return null
    check(firDiagnostic is KtDiagnosticWithSource)
    return firDiagnostic.asKaDiagnostic()
}

internal val KaType.coneType: ConeKotlinType
    get() {
        require(this is KaFirType)
        return coneType
    }

context(analysisSession: KaFirSession)
internal val KaTypeProjection.coneTypeProjection: ConeTypeProjection
    get() = when (this) {
        is KaStarTypeProjection -> ConeStarProjection
        is KaTypeArgumentWithVariance -> {
            analysisSession.firSession.typeContext.createTypeArgument(type.coneType, variance.convertVariance()) as ConeTypeProjection
        }
    }

context(analysisSession: KaFirSession)
internal fun createTypeCheckerContext(errorTypePolicy: KaSubtypingErrorTypePolicy): TypeCheckerState {
    // TODO use correct session here,
    return analysisSession.resolutionFacade.useSiteFirSession.typeContext.newTypeCheckerState(
        errorTypesEqualToAnything = errorTypePolicy == KaSubtypingErrorTypePolicy.LENIENT,
        stubTypesEqualToAnything = true,
    )
}

/**
 * Whether [KaSymbolByFirBuilder.TypeBuilder.buildKtType][org.jetbrains.kotlin.analysis.api.fir.KaSymbolByFirBuilder.TypeBuilder.buildKtType]
 * builds this type as a [KaFunctionType] rather than a [KaUsualClassType]. Type pointers check it as well, so that restoring a type
 * agrees with building it.
 *
 * Type aliases are not expanded. Otherwise, a type alias pointing to a function type would be treated as a function type itself, and
 * it would be built as a [KaFunctionType] instead of a [KaUsualClassType].
 */
context(analysisSession: KaFirSession)
internal fun ConeClassLikeType.hasFunctionalClassId(): Boolean =
    functionTypeKind(analysisSession.firSession, expandTypeAliases = false) != null
