/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.expandedConeType
import org.jetbrains.kotlin.fir.declarations.utils.isRichError
import org.jetbrains.kotlin.fir.declarations.utils.superConeTypes
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.chain
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.scopes.FirScope
import org.jetbrains.kotlin.fir.scopes.FirTypeScope
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.TypeApproximatorConfiguration
import org.jetbrains.kotlin.types.TypeCheckerState
import org.jetbrains.kotlin.types.TypeCheckerState.SupertypesPolicy.None
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.model.CaptureStatus
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.types.model.RichErrorDimensionKind
import org.jetbrains.kotlin.utils.SmartList
import org.jetbrains.kotlin.utils.SmartSet
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.popLast

abstract class SupertypeSupplier {
    abstract fun forClass(firClass: FirClass, useSiteSession: FirSession): List<ConeClassLikeType>
    abstract fun expansionForTypeAlias(typeAlias: FirTypeAlias, useSiteSession: FirSession): ConeSimpleKotlinType?

    object Default : SupertypeSupplier() {
        override fun forClass(firClass: FirClass, useSiteSession: FirSession): List<ConeClassLikeType> {
            if (!firClass.isLocal) {
                // for local classes the phase may not be updated till that moment
                firClass.lazyResolveToPhase(FirResolvePhase.SUPER_TYPES)
            }
            return firClass.superConeTypes
        }

        override fun expansionForTypeAlias(typeAlias: FirTypeAlias, useSiteSession: FirSession): ConeSimpleKotlinType? {
            typeAlias.lazyResolveToPhase(FirResolvePhase.SUPER_TYPES)
            return typeAlias.expandedConeType
        }
    }
}

fun collectSymbolsForType(type: ConeKotlinType, useSiteSession: FirSession): List<FirClassSymbol<*>> {
    val lookupTags = SmartSet.create<ConeClassLikeLookupTag>()

    fun ConeKotlinType.collectClassIds() {
        when (val unwrappedType = unwrapToSimpleTypeUsingLowerBound().fullyExpandedType(useSiteSession)) {
            is ConeClassLikeType -> lookupTags.addIfNotNull(unwrappedType.lookupTag)
            is ConeIntersectionType -> unwrappedType.intersectedTypes.forEach { it.collectClassIds() }
            is ConeUnionType -> unwrappedType.components.forEach { it.collectClassIds() }

            is ConeErrornessDimensionType -> unwrappedType.supertypes(useSiteSession.typeContext).forEach { it.collectClassIds() }
            is ConeCapturedType -> unwrappedType.constructor.supertypes?.forEach { it.collectClassIds() }
            is ConeIntegerLiteralType -> {}
            is ConeTypeParameterType -> unwrappedType.toTypeParameterSymbol(useSiteSession)?.resolvedBounds?.forEach { it.coneType.collectClassIds() }
            is ConeStubType -> {}
            is ConeTypeVariableType -> {}
        }
    }

    type.collectClassIds()
    return lookupTags.mapNotNull { it.toClassSymbol(useSiteSession) }
}

fun lookupSuperTypes(
    symbols: List<FirClassSymbol<*>>,
    lookupInterfaces: Boolean,
    deep: Boolean,
    useSiteSession: FirSession,
    substituteTypes: Boolean,
    supertypeSupplier: SupertypeSupplier = SupertypeSupplier.Default,
    visitedSymbols: MutableSet<FirClassifierSymbol<*>> = SmartSet.create(),
): List<ConeClassLikeType> {
    return SmartList<ConeClassLikeType>().also {
        for (symbol in symbols) {
            symbol.collectSuperTypes(it, visitedSymbols, deep, lookupInterfaces, substituteTypes, useSiteSession, supertypeSupplier)
        }
    }
}

fun lookupSuperTypes(
    klass: FirClass,
    lookupInterfaces: Boolean,
    deep: Boolean,
    useSiteSession: FirSession,
    substituteTypes: Boolean,
    supertypeSupplier: SupertypeSupplier = SupertypeSupplier.Default,
): List<ConeClassLikeType> {
    return SmartList<ConeClassLikeType>().also {
        klass.symbol.collectSuperTypes(it, SmartSet.create(), deep, lookupInterfaces, substituteTypes, useSiteSession, supertypeSupplier)
    }
}

fun FirClassSymbol<*>.isSubclassOf(
    ownerLookupTag: ConeClassLikeLookupTag,
    session: FirSession,
    isStrict: Boolean,
    lookupInterfaces: Boolean
): Boolean {
    lazyResolveToPhase(FirResolvePhase.SUPER_TYPES)
    return fir.isSubclassOf(ownerLookupTag, session, isStrict, SupertypeSupplier.Default, lookupInterfaces)
}

fun FirClass.isSubclassOf(
    ownerLookupTag: ConeClassLikeLookupTag,
    session: FirSession,
    isStrict: Boolean,
    supertypeSupplier: SupertypeSupplier = SupertypeSupplier.Default,
    lookupInterfaces: Boolean = true,
): Boolean {
    if (symbol.toLookupTag() == ownerLookupTag) {
        return !isStrict
    }

    return lookupSuperTypes(
        this,
        lookupInterfaces = lookupInterfaces,
        deep = true,
        session,
        substituteTypes = false,
        supertypeSupplier
    ).any { superType ->
        // Note: We just check lookupTag here, so type substitution isn't needed
        superType.lookupTag == ownerLookupTag
    }
}

fun lookupSuperTypes(
    symbol: FirClassLikeSymbol<*>,
    lookupInterfaces: Boolean,
    deep: Boolean,
    useSiteSession: FirSession
): List<ConeClassLikeType> {
    return SmartList<ConeClassLikeType>().also {
        symbol.collectSuperTypes(it, SmartSet.create(), deep, lookupInterfaces, false, useSiteSession, SupertypeSupplier.Default)
    }
}

inline fun <reified ID : Any, reified FS : FirScope> scopeSessionKey(): ScopeSessionKey<ID, FS> {
    return object : ScopeSessionKey<ID, FS>() {}
}

val USE_SITE: ScopeSessionKey<Pair<FirSession, FirClassSymbol<*>>, FirTypeScope> = scopeSessionKey()

/* TODO REMOVE */
fun createSubstitutionForScope(
    typeParameters: List<FirTypeParameterRef>, // TODO: or really declared?
    type: ConeClassLikeType,
    session: FirSession
): Map<FirTypeParameterSymbol, ConeKotlinType> {
    val capturedOrType = session.typeContext.captureFromArguments(type, CaptureStatus.FROM_EXPRESSION) ?: type
    val capturedTypeArguments = capturedOrType.typeArguments

    return typeParameters.withIndex().mapNotNull { [index, typeParameter] ->
        val capturedTypeArgument = capturedTypeArguments.getOrNull(index) ?: return@mapNotNull null
        require(capturedTypeArgument is ConeKotlinType) {
            "There should left no projections after capture conversion, but $capturedTypeArgument found at $index"
        }
        val originalTypeArgument = type.typeArguments.getOrNull(index) ?: return@mapNotNull null

        val typeParameterSymbol = typeParameter.symbol
        val resultingArgument =
            computeNonTrivialTypeArgumentForScopeSubstitutor(typeParameterSymbol, originalTypeArgument, session, capturedTypeArgument)
                ?: capturedTypeArgument

        typeParameterSymbol to resultingArgument
    }.toMap()
}

/**
 * Returns null if `capturedTypeArgument` should be used
 */
private fun computeNonTrivialTypeArgumentForScopeSubstitutor(
    typeParameterSymbol: FirTypeParameterSymbol,
    originalTypeArgument: ConeTypeProjection,
    session: FirSession,
    capturedTypeArgument: ConeKotlinType
): ConeKotlinType? {
    // We don't do anything for contravariant parameters (IN), because their UnsafeVariance usages are mostly return type.
    // And if we continue using captured types for them, they will just be approximated (as return types) as they've been before.
    if (typeParameterSymbol.variance != Variance.OUT_VARIANCE) return null

    return when (originalTypeArgument.kind) {
        // Out<out T> is the same as Out<T>
        ProjectionKind.OUT -> originalTypeArgument.type!!
        // Out<*> is the same as Out<SubstitutedUpperBounds> (i.e. Out<Supertype(CapturedType(*))>)
        ProjectionKind.STAR -> session.typeApproximator.approximateToSuperType(
            capturedTypeArgument, TypeApproximatorConfiguration.FinalApproximationAfterResolutionAndInference
        )
        else -> null
    }
}

fun ConeClassLikeType.computePartialExpansion(
    useSiteSession: FirSession,
    supertypeSupplier: SupertypeSupplier
): ConeClassLikeType? =
    fullyExpandedType(useSiteSession) { supertypeSupplier.expansionForTypeAlias(it, useSiteSession) } as? ConeClassLikeType

private fun FirClassLikeSymbol<*>.collectSuperTypes(
    list: MutableList<ConeClassLikeType>,
    visitedSymbols: MutableSet<FirClassifierSymbol<*>>,
    deep: Boolean,
    lookupInterfaces: Boolean,
    substituteSuperTypes: Boolean,
    useSiteSession: FirSession,
    supertypeSupplier: SupertypeSupplier
): Unit = forEachSupertype(
    visitedSymbols, deep, lookupInterfaces, substituteSuperTypes,
    useSiteSession, supertypeSupplier,
    onType = { list += it },
)

private inline fun FirClassLikeSymbol<*>.forEachSupertype(
    visitedSymbols: MutableSet<FirClassifierSymbol<*>>,
    deep: Boolean,
    lookupInterfaces: Boolean,
    substituteSuperTypes: Boolean,
    useSiteSession: FirSession,
    supertypeSupplier: SupertypeSupplier,
    onType: (ConeClassLikeType) -> Unit,
): Unit = forEachSupertypeWithInheritor(
    deep, lookupInterfaces, substituteSuperTypes,
    useSiteSession, supertypeSupplier,
    visitedSymbols = visitedSymbols,
    onSupertypeAndInheritor = { it, _ -> onType(it) },
)

inline fun FirClassLikeSymbol<*>.forEachSupertypeWithInheritor(
    deep: Boolean,
    lookupInterfaces: Boolean,
    substituteSuperTypes: Boolean,
    useSiteSession: FirSession,
    supertypeSupplier: SupertypeSupplier,
    visitedSymbols: MutableSet<FirClassifierSymbol<*>> = mutableSetOf(),
    onSupertypeAndInheritor: (ConeClassLikeType, FirClassLikeSymbol<*>) -> Unit,
) {
    val substitutor: ConeSubstitutor = ConeSubstitutor.Empty

    (this to substitutor).traverseDepthFirstWithoutDuplicates(
        getSubsequent = act@{ [next, substitutor] ->
            return@act when (next) {
                is FirClassSymbol<*> -> {
                    val superClassTypes =
                        supertypeSupplier.forClass(next.fir, useSiteSession).mapNotNull {
                            it.computePartialExpansion(useSiteSession, supertypeSupplier)
                                ?.takeIf { type -> lookupInterfaces || type.isClassBasedType(useSiteSession) }
                        }
                    superClassTypes.forEach {
                        onSupertypeAndInheritor(substitutor.substituteOrSelf(it) as ConeClassLikeType, next)
                    }
                    when {
                        deep -> superClassTypes.mapNotNull {
                            if (it is ConeErrorType) return@mapNotNull null
                            it to when {
                                substituteSuperTypes -> createSubstitutionForSupertype(it, useSiteSession).chain(substitutor)
                                else -> substitutor
                            }
                        }
                        else -> emptyList()
                    }
                }
                is FirTypeAliasSymbol -> {
                    // A type alias to a union type has no supertypes to traverse
                    val expansion = (supertypeSupplier.expansionForTypeAlias(next.fir, useSiteSession) as? ConeClassLikeType)
                        ?.computePartialExpansion(useSiteSession, supertypeSupplier)
                        ?: return@act emptyList()
                    listOf(expansion to substitutor)
                }
            }
        },
        toStackElement = { _, [it, substitutor] -> it.lookupTag.toSymbol(useSiteSession)?.to(substitutor) },
        visit = { [symbol, _] -> visitedSymbols.add(symbol) },
    )
}

inline fun <T, K> T.traverseDepthFirstWithoutDuplicates(
    getSubsequent: (T) -> List<K>,
    toStackElement: (T, K) -> T?,
    visit: (T) -> Boolean,
) {
    val stack = mutableListOf(this)

    while (stack.isNotEmpty()) {
        val current = stack.popLast()

        if (visit(current)) {
            getSubsequent(current).forEach { next ->
                toStackElement(current, next)?.let(stack::add)
            }
        }
    }
}

fun ConeClassLikeType?.isClassBasedType(
    useSiteSession: FirSession
): Boolean {
    if (this is ConeErrorType) return false
    val symbol = this?.lookupTag?.toClassSymbol(useSiteSession) ?: return false
    return when (symbol) {
        is FirAnonymousObjectSymbol -> true
        is FirRegularClassSymbol -> symbol.fir.classKind == ClassKind.CLASS
    }
}

fun createSubstitutionForSupertype(superType: ConeLookupTagBasedType, session: FirSession): ConeSubstitutor {
    val klass = superType.lookupTag.toRegularClassSymbol(session)?.fir ?: return ConeSubstitutor.Empty
    val arguments = superType.typeArguments.map {
        it as? ConeKotlinType ?: ConeErrorType(ConeSimpleDiagnostic("illegal projection usage", DiagnosticKind.IllegalProjectionUsage))
    }
    val mapping = klass.typeParameters.map { it.symbol }.zip(arguments).toMap()
    return substitutorByMap(mapping, session)
}

/**
 * @return `null` only if symbol for `kotlin.Any` is not found (in no-runtime environments)
 */
fun FirClassSymbol<*>.getSuperClassSymbolOrAny(session: FirSession): FirRegularClassSymbol? {
    for (superType in resolvedSuperTypes) {
        val symbol = superType.fullyExpandedType(session).toRegularClassSymbol(session) ?: continue
        if (symbol.classKind == ClassKind.CLASS) return symbol
    }
    return StandardTypes.Any.toRegularClassSymbol(session)
}

fun FirClassLikeSymbol<*>.getSuperTypes(
    useSiteSession: FirSession,
    recursive: Boolean = true,
    lookupInterfaces: Boolean = true,
    substituteSuperTypes: Boolean = true,
    supertypeSupplier: SupertypeSupplier = SupertypeSupplier.Default,
): List<ConeClassLikeType> {
    return SmartList<ConeClassLikeType>().also {
        collectSuperTypes(it, SmartSet.create(), recursive, lookupInterfaces, substituteSuperTypes, useSiteSession, supertypeSupplier)
    }
}

fun ConeKotlinType.isBoundedByRichError(session: FirSession): Boolean {
    return richErrorDimensionKind(session) == ERROR
}

/**
 * TODO: review
 * Whether the type holds only rich errors, i.e., it's a subtype of `RichError`, only non-errors, i.e., it's a subtype of `NonError?`,
 * or it might hold both, e.g., `Any`, `String | E1`, `T : Any?`.
 *
 * Unlike a rich error, `null` is a non-error, so a nullable type never holds only rich errors.
 * But a definitely not-null type does when `null` is its only non-error: `F & Any` for `F : E1?`.
 *
 * A type parameter, a captured type, and an intersection type are within a dimension when some of their supertypes is.
 * If the supertypes are within different dimensions, e.g., `String & RichError`, the type is empty,
 * so it's within both of them, and the first one found is as good as the other.
 */
fun ConeKotlinType.richErrorDimensionKind(session: FirSession): RichErrorDimensionKind {
    val type = fullyExpandedType(session).lowerBoundIfFlexible()
    // TODO: review
    // The most of the types, e.g., classes, need neither their supertypes nor a type checker state
    type.richErrorDimensionKindUnlessDefinedBySupertypes(session)?.let { return it }

    session.typeContext.newTypeCheckerState(errorTypesEqualToAnything = false, stubTypesEqualToAnything = false).anySupertype(
        type,
        predicate = {
            // TODO: review
            // A supertype holding both tells nothing, e.g., `Any`: another supertype might be still within a dimension
            when (val kind = (it as ConeRigidType).richErrorDimensionKindUnlessDefinedBySupertypes(session)) {
                ERROR, NON_ERROR -> return kind
                MIXED, null -> false
            }
        },
        supertypesPolicy = {
            when ((it as ConeRigidType).unwrapToSimpleTypeUsingLowerBound()) {
                is ConeTypeParameterType, is ConeCapturedType, is ConeIntersectionType -> SupertypesWithNullabilityOfSubtype(it, session)
                is ConeClassLikeType, is ConeUnionType, is ConeErrornessDimensionType, is ConeIntegerLiteralType, is ConeStubType,
                is ConeTypeVariableType,
                    -> None
            }
        },
    )
    return MIXED
}

/**
 * TODO: review
 * @return `null` for a type which kind is the one of its supertypes: a type parameter, a captured type, or an intersection type
 */
private fun ConeRigidType.richErrorDimensionKindUnlessDefinedBySupertypes(session: FirSession): RichErrorDimensionKind? {
    val kind: RichErrorDimensionKind = when (val simpleType = unwrapToSimpleTypeUsingLowerBound()) {
        // TODO: review
        // `X & RichError` holds only rich errors, and `X & NonError?` holds none of them
        is ConeErrornessDimensionType -> if (simpleType.isError) ERROR else NON_ERROR
        // TODO: review
        // A union holds only rich errors when it has no non-error component. Otherwise, it holds both, as it has error components.
        is ConeUnionType -> {
            val first = simpleType.components[0]
            // TODO: review
            // `Nothing` is not a rich error itself, but it adds no non-errors: `Nothing | E1` holds only rich errors
            if (first.isNothing || first.richErrorDimensionKind(session) == ERROR) ERROR else MIXED
        }
        // TODO: review
        // An unresolved class is taken for a regular one
        is ConeClassLikeType -> simpleType.toSymbol(session)?.richErrorDimensionKind(session) ?: NON_ERROR
        // TODO: review
        // Where a type variable belongs to is unknown until it's fixed, so the callers are to deal with type variables on their own
        is ConeTypeVariableType -> error("Rich error dimension of a type variable is not defined until it's fixed: $simpleType")
        is ConeTypeParameterType, is ConeCapturedType, is ConeIntersectionType -> return null
        is ConeIntegerLiteralType -> NON_ERROR
        is ConeStubType -> MIXED
    }
    return if (kind == ERROR && isMarkedNullable) MIXED else kind
}

/**
 * TODO: review
 * The supertypes of `T?` hold `null` whatever the bounds of `T` are, and the supertypes of `T & Any` never do:
 * `null` is the only non-error that a type like `F : E1?` holds, so `F & Any` holds only rich errors.
 */
private class SupertypesWithNullabilityOfSubtype(
    private val subType: ConeRigidType,
    private val session: FirSession,
) : TypeCheckerState.SupertypesPolicy.DoCustomTransform() {
    override fun transformType(state: TypeCheckerState, type: KotlinTypeMarker): ConeRigidType {
        val supertype = (type as ConeKotlinType).fullyExpandedType(session).lowerBoundIfFlexible()
        return when {
            subType is ConeDefinitelyNotNullType ->
                supertype.makeConeTypeDefinitelyNotNullOrNotNull(session.typeContext, avoidComprehensiveCheck = true)
            subType.isMarkedNullable -> supertype.withNullability(nullable = true, session.typeContext)
            else -> supertype
        }
    }
}

private fun FirClassLikeSymbol<*>.richErrorDimensionKind(session: FirSession): RichErrorDimensionKind {
    return when (this) {
        is FirRegularClassSymbol -> when {
            isRichError || classId == StandardClassIds.RichError -> ERROR
            // TODO: review
            // `Any` is the only class that holds both non-errors and rich errors
            classId == StandardClassIds.Any -> MIXED
            else -> NON_ERROR
        }
        // Type aliases are expanded above, but the expansion might be unavailable, e.g., in case of an unresolved type alias.
        is FirTypeAliasSymbol -> fullyExpandedClass(session)?.richErrorDimensionKind(session) ?: MIXED
        is FirAnonymousObjectSymbol -> NON_ERROR
    }
}
