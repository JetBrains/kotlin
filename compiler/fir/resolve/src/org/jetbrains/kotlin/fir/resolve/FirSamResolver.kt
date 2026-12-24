/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.NullableMap
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getOrPut
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.FirTypeParameterBuilder
import org.jetbrains.kotlin.fir.declarations.builder.buildNamedFunction
import org.jetbrains.kotlin.fir.declarations.builder.buildValueParameter
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedCallableDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.utils.isAbstract
import org.jetbrains.kotlin.fir.diagnostics.ConeCannotInferTypeParameterType
import org.jetbrains.kotlin.fir.diagnostics.ConeIntermediateDiagnostic
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.resolve.calls.FirSyntheticFunctionKind
import org.jetbrains.kotlin.fir.resolve.calls.FirSyntheticFunctionSymbol
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.transformers.nonLazyPublishedApiEffectiveVisibility
import org.jetbrains.kotlin.fir.scopes.impl.DelicateConstructorApi
import org.jetbrains.kotlin.fir.scopes.impl.FirFakeOverrideGenerator
import org.jetbrains.kotlin.fir.scopes.impl.TypeAliasConstructorInfo
import org.jetbrains.kotlin.fir.scopes.impl.hasTypeOf
import org.jetbrains.kotlin.fir.scopes.impl.typeAliasConstructorInfo
import org.jetbrains.kotlin.fir.scopes.unsubstitutedScope
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment

private val SAM_PARAMETER_NAME = Name.identifier("function")

data class SAMInfo<out C : ConeKotlinType>(internal val symbol: FirNamedFunctionSymbol, val type: C)

class FirSamResolver(
    override val session: FirSession,
    override val scopeSession: ScopeSession,
    private val outerClassManager: FirOuterClassManager? = null,
) : SessionAndScopeSessionHolder {
    private val resolvedFunctionType: NullableMap<FirRegularClass, SAMInfo<ConeLookupTagBasedType>?> = NullableMap()
    private val samConstructorsCache = session.samConstructorStorage.samConstructors
    private val samConversionTransformers = session.extensionService.samConversionTransformers

    @Suppress("SuspiciousWhenOverConeKotlinType")
    fun isSamType(type: ConeKotlinType): Boolean = when (val expandedType = type.fullyExpandedType()) {
        is ConeClassLikeType -> {
            val symbol = expandedType.lookupTag.toSymbol()
            symbol is FirRegularClassSymbol && resolveFunctionTypeIfSamInterface(symbol.fir) != null
        }

        is ConeFlexibleType -> isSamType(expandedType.lowerBound) && isSamType(expandedType.upperBound)
        is ConeUnionType -> isSamType(expandedType.components.first())
        else -> false
    }

    /**
     * fun interface Foo {
     *     fun bar(x: Int): String
     * }
     *
     * [functionalType] is `(Int) -> String`
     * [samType] is `Foo`
     */
    data class SamConversionInfo(val functionalType: ConeKotlinType, val samType: ConeKotlinType)

    fun getSamInfoForPossibleSamType(type: ConeKotlinType): SamConversionInfo? {
        return when (val expandedType = type.fullyExpandedType()) {
            is ConeClassLikeType -> {
                SamConversionInfo(
                    functionalType = getFunctionTypeForPossibleSamType(expandedType) ?: return null,
                    samType = type
                )
            }
            is ConeFlexibleType -> {
                val lowerType = getSamInfoForPossibleSamType(expandedType.lowerBound)?.functionalType ?: return null

                if (expandedType.isTrivial) {
                    SamConversionInfo(
                        functionalType = lowerType.lowerBoundIfFlexible().toTrivialFlexibleType(session.typeContext),
                        samType = type
                    )
                } else {
                    val upperType = getSamInfoForPossibleSamType(expandedType.upperBound)?.functionalType ?: return null
                    SamConversionInfo(
                        functionalType = ConeFlexibleType(
                            lowerType.lowerBoundIfFlexible(),
                            upperType.upperBoundIfFlexible(),
                            isTrivial = false,
                        ),
                        samType = type
                    )
                }
            }

            is ConeStubType, is ConeTypeParameterType, is ConeTypeVariableType,
            is ConeDefinitelyNotNullType, is ConeIntersectionType, is ConeIntegerLiteralType,
                -> null

            is ConeCapturedType -> expandedType.constructor.lowerType?.let { getSamInfoForPossibleSamType(it) }

            is ConeUnionType -> getSamInfoForPossibleSamType(expandedType.components.first())
        }
    }

    private fun getFunctionTypeForPossibleSamType(type: ConeClassLikeType): ConeLookupTagBasedType? {
        val firRegularClass = type.lookupTag.toRegularClassSymbol()?.fir ?: return null

        (val _ = symbol, val unsubstitutedFunctionType = type) = resolveFunctionTypeIfSamInterface(firRegularClass) ?: return null

        val functionType = firRegularClass.buildSubstitutorWithUpperBounds(type).substituteOrNull(unsubstitutedFunctionType)
            ?: unsubstitutedFunctionType

        require(functionType is ConeLookupTagBasedType) {
            "Function type should always be ConeLookupTagBasedType, but ${functionType::class} was found"
        }
        return functionType.withNullabilityOf(type, session.typeContext)
    }

    fun getSamConstructor(firClassOrTypeAlias: FirClassLikeDeclaration): FirNamedFunction? {
        if (firClassOrTypeAlias is FirTypeAlias) {
            // Precompute the constructor for the base type to avoid deadlocks in the IDE.
            firClassOrTypeAlias.symbol.resolvedExpandedTypeRef.coneTypeSafe<ConeClassLikeType>()
                ?.fullyExpandedType()?.classLikeLookupTagIfAny?.toSymbol()
                ?.let { samConstructorsCache.getValue(it, this) }
        }

        return samConstructorsCache.getValue(firClassOrTypeAlias.symbol, this)?.fir
    }

    /**
     * Returns the single abstract function of a functional interface, or `null` if [firClassOrTypeAlias]
     * is not a functional interface.
     *
     * **Note**: this function is used only from the Analysis API, not from the compiler itself.
     */
    fun getSamFunction(firClassOrTypeAlias: FirClassLikeDeclaration): FirNamedFunctionSymbol? {
        val firRegularClass = when (firClassOrTypeAlias) {
            is FirRegularClass -> firClassOrTypeAlias
            is FirTypeAlias -> firClassOrTypeAlias.symbol.resolvedExpandedTypeRef.coneTypeSafe<ConeClassLikeType>()
                ?.fullyExpandedType()?.toRegularClassSymbol()?.fir
            else -> null
        } ?: return null

        return resolveFunctionTypeIfSamInterface(firRegularClass)?.symbol
    }

    fun buildSamConstructorForRegularClass(classSymbol: FirRegularClassSymbol): FirNamedFunctionSymbol? {
        val firRegularClass = classSymbol.fir
        (val functionSymbol = symbol, val functionType = type) = resolveFunctionTypeIfSamInterface(firRegularClass) ?: return null

        val syntheticFunctionSymbol = classSymbol.createSyntheticConstructorSymbol()

        val newTypeParameters = firRegularClass.typeParameters.map { typeParameter ->
            val declaredTypeParameter = typeParameter.symbol.fir
            FirTypeParameterBuilder().apply {
                source = declaredTypeParameter.source?.fakeElement(KtFakeSourceElementKind.SamConstructor)
                moduleData = session.moduleData
                origin = FirDeclarationOrigin.SamConstructor
                resolvePhase = FirResolvePhase.DECLARATIONS
                name = declaredTypeParameter.name
                this.symbol = FirTypeParameterSymbol()
                variance = Variance.INVARIANT
                isReified = false
                annotations += declaredTypeParameter.annotations
                containingDeclarationSymbol = syntheticFunctionSymbol
            }
        }

        val newTypeParameterTypes =
            newTypeParameters
                .map { ConeTypeParameterType(it.symbol.toLookupTag(), isMarkedNullable = false) }

        val substitutor = substitutorByMap(
            firRegularClass.typeParameters
                .map { it.symbol }
                .zip(newTypeParameterTypes).toMap(),
            session
        )

        for ([newTypeParameter, oldTypeParameter] in newTypeParameters.zip(firRegularClass.typeParameters)) {
            val declared = oldTypeParameter.symbol.fir
            newTypeParameter.bounds += declared.symbol.resolvedBounds.map { typeRef ->
                buildResolvedTypeRef {
                    source = typeRef.source?.fakeElement(KtFakeSourceElementKind.SamConstructor)
                    coneType = substitutor.substituteOrSelf(typeRef.coneType)
                }
            }
        }

        val fakeSource = firRegularClass.source?.fakeElement(KtFakeSourceElementKind.SamConstructor)

        return buildNamedFunction {
            moduleData = session.moduleData
            source = fakeSource
            name = syntheticFunctionSymbol.name
            origin = FirDeclarationOrigin.SamConstructor
            status = classSymbol.resolvedStatus.let {
                FirResolvedCallableDeclarationStatusImpl(it.visibility, Modality.FINAL, it.effectiveVisibility).apply {
                    isExpect = it.isExpect
                    isActual = it.isActual
                    isExternal = it.isExternal
                    isFromSealedClass = it.isFromSealedClass
                    isFromEnumClass = it.isFromEnumClass
                }
            }
            isLocal = firRegularClass.isLocal
            this.symbol = syntheticFunctionSymbol
            typeParameters += newTypeParameters.map { it.build() }

            val substitutedFunctionType = substitutor.substituteOrSelf(functionType)
            val substitutedReturnType =
                ConeClassLikeTypeImpl(
                    firRegularClass.symbol.toLookupTag(), newTypeParameterTypes.toTypedArray(), isMarkedNullable = false,
                )

            returnTypeRef = buildResolvedTypeRef {
                source = fakeSource
                coneType = substitutedReturnType
            }

            valueParameters += buildValueParameter {
                moduleData = session.moduleData
                containingDeclarationSymbol = syntheticFunctionSymbol
                origin = FirDeclarationOrigin.SamConstructor
                returnTypeRef = buildResolvedTypeRef {
                    source = fakeSource
                    coneType = substitutedFunctionType
                }
                name = SAM_PARAMETER_NAME
                this.symbol = FirValueParameterSymbol()
                isCrossinline = false
                isNoinline = false
                isVararg = false
                resolvePhase = FirResolvePhase.DECLARATIONS
            }

            // The annotations are shared with the SAM function, which might be not fully resolved yet in Low Level FIR.
            // So we play safe with the same phase as fake overrides have, see `FirFakeOverrideGenerator.resolvePhaseForCopy`
            annotations += functionSymbol.annotations

            resolvePhase = FirResolvePhase.DECLARATIONS
        }.apply {
            containingClassForStaticMemberAttr = outerClassManager?.outerClass(firRegularClass.symbol)?.toLookupTag()
            nonLazyPublishedApiEffectiveVisibility = firRegularClass.nonLazyPublishedApiEffectiveVisibility
        }.symbol
    }

    /**
     * ```
     * class MyClass<T1, ...Tn>
     * typealias MyClassAlias<K1, ...Km> = MyClass<F1(K1, ...Km), ...Fn(K1, ...Km)>
     *
     * fun interface Sam<S1, ...Sx> { ... }
     * typealias SamAlias<P1, ...Pz> = Sam<G1(P1, ...Pz), ...Gx(P1, ...Pz)>
     *
     * fun useSite() {
     *     MyClassAlias<...>()
     *     SamAlias { ... }
     * }
     * ```
     * Unlike `MyClass`, `Sam` does not really have a constructor: it's an interface, and it only has
     * one member which is its only function.
     *
     * Use sites of a normal `constructor(): MyClass<T1, ...Tn>` call look like `MyClass<T1, ...Tn>()`,
     * so a typealiased call `TA<K1, ...Km>()` needs to know how the map `F` to call the constructor.
     *
     * Use sites of typealiased SAM interfaces are modeled in FIR using synthetic constructor-like functions
     * which are supposed to accept the exact same parameters `P1, ...Pz` as the typealias itself and roughly
     * look like: `fun <P1, ...Pz> samConstructor(): Sam<G1(P1, ...Pz), ...Gx(P1, ...Pz)>`.
     * Calling them does not require knowing the substitution, which is why the [typeAliasConstructorInfo]
     * has `substitutor = null`.
     */
    fun buildSamConstructorForTypeAlias(typeAliasSymbol: FirTypeAliasSymbol): FirNamedFunctionSymbol? {
        val type = typeAliasSymbol.resolvedExpandedTypeRef.coneTypeSafe<ConeClassLikeType>()?.fullyExpandedClassLikeType()
            ?: return null
        val expansionRegularClass = type.lookupTag.toRegularClassSymbol()?.fir ?: return null
        val samConstructorForClass = getSamConstructor(expansionRegularClass) ?: return null

        // The constructor is something like `fun <T, ...> C(...): C<T, ...>`, meaning the type parameters
        // we need to replace are owned by it, not by the class (see the substitutor in `buildSamConstructor`
        // for `FirRegularClass` above).
        val substitutor = samConstructorForClass.buildSubstitutorWithUpperBounds(type)
        val newParameterTypes = samConstructorForClass.valueParameters.map {
            substitutor.substituteOrSelf(it.returnTypeRef.coneType)
        }
        val newContextParameterTypes = samConstructorForClass.contextParameters.map {
            substitutor.substituteOrSelf(it.returnTypeRef.coneType)
        }

        return FirFakeOverrideGenerator.createCopyForFirFunction(
            typeAliasSymbol.createSyntheticConstructorSymbol(), samConstructorForClass,
            derivedClassLookupTag = null,
            session, FirDeclarationOrigin.SamConstructor,
            newDispatchReceiverType = null,
            newReceiverType = null,
            newContextParameterTypes = newContextParameterTypes,
            newReturnType = type.withAbbreviation(AbbreviatedTypeAttribute(typeAliasSymbol.defaultType())),
            newParameterTypes = newParameterTypes,
            newTypeParameters = typeAliasSymbol.fir.typeParameters,
            markAsOverride = true
        ).also {
            @OptIn(DelicateConstructorApi::class)
            it.typeAliasConstructorInfo = TypeAliasConstructorInfo(
                samConstructorForClass,
                typeAliasSymbol,
                substitutor = null,
            )
            // Typealias cannot be published itself, so we should take the attribute from the expansion class
            it.nonLazyPublishedApiEffectiveVisibility = expansionRegularClass.nonLazyPublishedApiEffectiveVisibility
        }.symbol
    }

    private fun FirClassLikeSymbol<*>.createSyntheticConstructorSymbol(): FirSyntheticFunctionSymbol =
        FirSyntheticFunctionSymbol(
            CallableId(
                classId.packageFqName,
                classId.relativeClassName.parent().takeIf { !it.isRoot },
                classId.shortClassName,
            ),
            FirSyntheticFunctionKind.SAM_CONSTRUCTOR,
        )

    private fun resolveFunctionTypeIfSamInterface(firRegularClass: FirRegularClass): SAMInfo<ConeLookupTagBasedType>? {
        return resolvedFunctionType.getOrPut(firRegularClass) {
            if (!firRegularClass.status.isFun) return@getOrPut null
            val abstractMethod = firRegularClass.getSingleAbstractMethodOrNull() ?: return@getOrPut null

            val typeFromExtension = samConversionTransformers.firstNotNullOfOrNull {
                it.getCustomFunctionTypeForSamConversion(abstractMethod)
            }

            SAMInfo(abstractMethod.symbol, typeFromExtension ?: abstractMethod.getFunctionTypeForAbstractMethod(session))
        }
    }

}

/**
 * This function creates a substitutor for SAM class/SAM constructor based on the expected SAM type.
 * If there is a typeless projection in some argument of the expected type then the upper bound of the corresponding type parameters is used
 *
 * If type 'samType' contains no projection, then it's non-projection parametrization is 'samType' itself
 * Else each projection type argument 'out/in A_i' (but star projections) is replaced with it's bound 'A_i'
 * Star projections are treated specially:
 * - If first upper bound of corresponding type parameter does not contain any type parameter of 'samType' class,
 *   then use this upper bound instead of star projection
 * - Otherwise no non-projection parametrization exists for such 'samType'
 *
 * See Non-wildcard parametrization in JLS 8 p.9.9 for clarification
 */
context(c: SessionHolder)
private fun FirTypeParameterRefsOwner.buildSubstitutorWithUpperBounds(type: ConeClassLikeType): ConeSubstitutor {
    if (typeParameters.isEmpty()) return ConeSubstitutor.Empty

    val substitutionMap = typeParameters.zip(type.typeArguments).associate { [parameter, projection] ->
        val typeArgument =
            projection.type
            // TODO: Consider using `parameterSymbol.fir.bounds.first().coneType` once sure that it won't fail with exception
                ?: parameter.symbol.fir.bounds.firstOrNull()?.coneTypeOrNull
                    ?.let { bound ->
                        if (!bound.containsReferenceToOtherTypeParameter(this)) {
                            bound
                        } else {
                            val diagnostic = ConeCannotInferTypeParameterType(
                                parameter.symbol,
                                reason = "Parameter ${parameter.symbol.name} has a cycle in its upper bounds",
                            )
                            ConeErrorType(diagnostic)
                        }
                    }
                ?: StandardTypes.NullableAny
        Pair(parameter.symbol, typeArgument)
    }

    return substitutorByMap(substitutionMap, c.session)
}

private fun ConeKotlinType.containsReferenceToOtherTypeParameter(owner: FirTypeParameterRefsOwner): Boolean {
    return contains { type ->
        type is ConeTypeParameterType && owner.typeParameters.any { it.symbol == type.lookupTag.typeParameterSymbol }
    }
}

context(c: SessionAndScopeSessionHolder)
private fun FirRegularClass.getSingleAbstractMethodOrNull(): FirNamedFunction? {
    if (classKind != ClassKind.INTERFACE || hasMoreThenOneAbstractFunctionOrHasAbstractProperty()) return null

    var resultMethod: FirNamedFunction? = null
    var metIncorrectMember = false

    val classUseSiteMemberScope = this.unsubstitutedScope(
        withForcedTypeCalculator = false,
        memberRequiredPhase = FirResolvePhase.STATUS,
    )

    for (candidateName in classUseSiteMemberScope.getCallableNames()) {
        if (metIncorrectMember) break

        classUseSiteMemberScope.processPropertiesByName(candidateName) {
            if (it is FirPropertySymbol && it.isAbstract) {
                metIncorrectMember = true
            }
        }

        if (metIncorrectMember) break

        classUseSiteMemberScope.processFunctionsByName(candidateName) { functionSymbol ->
            val firFunction = functionSymbol.fir
            if (!firFunction.resolvedIsAbstract ||
                firFunction.isPublicInObject(checkOnlyName = false)
            ) return@processFunctionsByName

            if (resultMethod != null) {
                metIncorrectMember = true
            } else {
                resultMethod = firFunction
            }
        }
    }

    if (metIncorrectMember || resultMethod == null || resultMethod.typeParameters.isNotEmpty()) return null

    return resultMethod
}

private fun FirRegularClass.hasMoreThenOneAbstractFunctionOrHasAbstractProperty(): Boolean {
    var wasAbstractFunction = false
    for (declaration in declarations) {
        if (declaration is FirProperty && declaration.resolvedIsAbstract) return true
        if (declaration is FirNamedFunction && declaration.resolvedIsAbstract &&
            !declaration.isPublicInObject(checkOnlyName = true)
        ) {
            if (wasAbstractFunction) return true
            wasAbstractFunction = true
        }
    }

    return false
}

/**
 * Checks if declaration is indeed abstract, ensuring that its status has been completely resolved
 * beforehand.
 */
private val FirCallableDeclaration.resolvedIsAbstract: Boolean
    get() = symbol.isAbstract

/**
 * From the definition of function interfaces in the Java specification (pt. 9.8):
 * "methods that are members of I that do not have the same signature as any public instance method of the class Object"
 * It means that if an interface declares `int hashCode()` then the method won't be taken into account when
 * checking if the interface is SAM.
 *
 * For K1 compatibility, this only applies to members declared in Java, see KT-67283.
 */
private fun FirNamedFunction.isPublicInObject(checkOnlyName: Boolean): Boolean {
    if (!isJavaOrEnhancement) return false
    if (name.asString() !in PUBLIC_METHOD_NAMES_IN_OBJECT) return false
    if (checkOnlyName) return true
    if (receiverParameter != null || contextParameters.isNotEmpty()) return false

    return when (name.asString()) {
        "hashCode", "getClass", "notify", "notifyAll", "toString" -> valueParameters.isEmpty()
        "equals" -> valueParameters.singleOrNull()?.hasTypeOf(StandardClassIds.Any, allowNullable = true) == true
        "wait" -> when (valueParameters.size) {
            0 -> true
            1 -> valueParameters[0].hasTypeOf(StandardClassIds.Long, allowNullable = false)
            2 -> valueParameters[0].hasTypeOf(StandardClassIds.Long, allowNullable = false) &&
                    valueParameters[1].hasTypeOf(StandardClassIds.Int, allowNullable = false)
            else -> false
        }
        else -> errorWithAttachment("Unexpected method name") {
            withEntry("methodName", name.asString())
        }
    }
}

private val PUBLIC_METHOD_NAMES_IN_OBJECT = setOf("equals", "hashCode", "getClass", "wait", "notify", "notifyAll", "toString")

private fun FirNamedFunction.getFunctionTypeForAbstractMethod(session: FirSession): ConeLookupTagBasedType {
    val parameterTypes = valueParameters.map {
        it.returnTypeRef.coneTypeSafe<ConeKotlinType>() ?: ConeErrorType(ConeIntermediateDiagnostic("No type for parameter $it"))
    }
    val contextParameterTypes = contextParameters.map {
        it.returnTypeRef.coneTypeSafe<ConeKotlinType>() ?: ConeErrorType(ConeIntermediateDiagnostic("No type for context receiver $it"))
    }
    val kind = session.functionTypeService.extractSingleSpecialKindForFunction(symbol) ?: FunctionTypeKind.Function
    return createFunctionType(
        kind,
        parameterTypes,
        receiverType = receiverParameter?.typeRef?.coneType,
        rawReturnType = returnTypeRef.coneType,
        contextParameters = contextParameterTypes
    )
}

class FirSamConstructorStorage(session: FirSession) : FirSessionComponent {
    val samConstructors: FirCache<FirClassLikeSymbol<*>, FirNamedFunctionSymbol?, FirSamResolver> =
        session.firCachesFactory.createCache { classSymbol, samResolver ->
            when (classSymbol) {
                is FirRegularClassSymbol -> samResolver.buildSamConstructorForRegularClass(classSymbol)
                is FirTypeAliasSymbol -> samResolver.buildSamConstructorForTypeAlias(classSymbol)
                is FirAnonymousObjectSymbol -> null
            }
        }
}

private val FirSession.samConstructorStorage: FirSamConstructorStorage by FirSession.sessionComponentAccessor()
