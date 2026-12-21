/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.java.enhancement

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.builtins.StandardNames.DEFAULT_VALUE_PARAMETER
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.FirCachesFactory
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.*
import org.jetbrains.kotlin.fir.declarations.impl.FirCallableDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.declarations.synthetic.buildSyntheticProperty
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.extensions.DeclarationGenerationContext
import org.jetbrains.kotlin.fir.extensions.declarationGenerators
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.java.FirJavaTypeConversionMode
import org.jetbrains.kotlin.fir.java.JavaTypeParameterStack
import org.jetbrains.kotlin.fir.java.declarations.*
import org.jetbrains.kotlin.fir.java.symbols.FirJavaOverriddenSyntheticPropertySymbol
import org.jetbrains.kotlin.fir.java.toConeKotlinTypeProbablyFlexible
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.resolve.getSuperTypes
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.symbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.scopes.CallableCopyTypeCalculator
import org.jetbrains.kotlin.fir.scopes.DeferredCallableCopyReturnType
import org.jetbrains.kotlin.fir.scopes.deferredCallableCopyReturnType
import org.jetbrains.kotlin.fir.scopes.jvm.computeJvmDescriptor
import org.jetbrains.kotlin.fir.symbols.asCone
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.fir.types.impl.FirImplicitTypeRefImplWithoutSource
import org.jetbrains.kotlin.fir.types.jvm.FirJavaTypeRef
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.load.java.AnnotationQualifierApplicabilityType
import org.jetbrains.kotlin.load.java.AnnotationQualifierApplicabilityType.VALUE_PARAMETER
import org.jetbrains.kotlin.load.java.FakePureImplementationsProvider
import org.jetbrains.kotlin.load.java.JavaTypeQualifiersByElementType
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.load.java.structure.impl.JavaClassifierTypeImpl
import org.jetbrains.kotlin.load.java.typeEnhancement.AbstractSignatureParts
import org.jetbrains.kotlin.load.java.typeEnhancement.PREDEFINED_FUNCTION_ENHANCEMENT_INFO_BY_SIGNATURE
import org.jetbrains.kotlin.load.java.typeEnhancement.PredefinedFunctionEnhancementInfo
import org.jetbrains.kotlin.load.java.typeEnhancement.TypeEnhancementInfo
import org.jetbrains.kotlin.load.kotlin.SignatureBuildingComponents
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.model.KotlinTypeMarker
import org.jetbrains.kotlin.types.model.TypeParameterMarker
import org.jetbrains.kotlin.types.model.TypeSystemContext
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.SmartList
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.exceptions.checkWithAttachment
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import java.util.*

class FirSignatureEnhancement(
    private val owner: FirJavaClass,
    private val session: FirSession,
    /**
     * If **true** only type parameters from [owner] will be used for enhancement.
     *
     * @see FirJavaClass.classJavaTypeParameterStack
     * @see FirJavaClass.javaTypeParameterStack
     */
    private val enhanceClassHeaderOnly: Boolean = false,
    private val overridden: FirCallableDeclaration.() -> List<FirCallableDeclaration>,
) {
    /*
     * FirSignatureEnhancement may be created with library session which doesn't have single module data,
     *   so owner is a only place where module data can be obtained. However it's guaranteed that `owner`
     *   was created for same session as one passed to constructor, so it's safe to use owners module data
     */
    private val moduleData get() = owner.moduleData

    private val javaTypeParameterStack: JavaTypeParameterStack
        get() = when {
            enhanceClassHeaderOnly -> owner.classJavaTypeParameterStack
            else -> owner.javaTypeParameterStack
        }

    private val typeQualifierResolver = session.javaAnnotationTypeQualifierResolver

    // This property is assumed to be initialized only after annotations for the class are initialized
    // While in one of the cases FirSignatureEnhancement is created just one step before annotations resolution
    private val contextQualifiers: JavaTypeQualifiersByElementType? by lazy(LazyThreadSafetyMode.NONE) {
        typeQualifierResolver.extractDefaultQualifiers(owner)
    }

    private val privateKtSuperClass: ConeKotlinType? by lazy {
        owner.symbol.getSuperTypes(session, substituteSuperTypes = false).firstOrNull {
            val fir = it.toSymbol(session)?.fir
            fir != null && fir.origin !is FirDeclarationOrigin.Java && fir.effectiveVisibility.privateApi
        }
    }

    private val enhancementsCache = session.enhancedSymbolStorage.cacheByOwner.getValue(owner.symbol, null)

    fun enhancedFunction(
        function: FirNamedFunctionSymbol,
        name: Name,
        precomputedOverridden: List<FirCallableDeclaration>? = null,
    ): FirNamedFunctionSymbol {
        return enhancedFunctionImpl(function, name, precomputedOverridden) as FirNamedFunctionSymbol
    }

    fun enhancedConstructor(constructor: FirConstructorSymbol): FirConstructorSymbol {
        return enhancedFunctionImpl(constructor, name = null, precomputedOverridden = null) as FirConstructorSymbol
    }

    private fun enhancedFunctionImpl(
        function: FirFunctionSymbol<*>,
        name: Name?,
        precomputedOverridden: List<FirCallableDeclaration>? = null,
    ): FirFunctionSymbol<*> {
        return enhancementsCache.enhancedFunctions.getValue(
            function,
            FirEnhancedSymbolsStorage.FunctionEnhancementContext(this, name, precomputedOverridden)
        )
    }

    fun enhancedProperty(property: FirVariableSymbol<*>, name: Name): FirVariableSymbol<*> {
        return enhancementsCache.enhancedVariables.getValue(property, this to name)
    }

    // The annotations of implicit accessors of Java source records were ignored before this feature, so until then, they are warnings.
    private fun FirCallableDeclaration.featureForWarning(): LanguageFeature? =
        LanguageFeature.ReportMissingDiagnosticsOnJavaDeclarations.takeIf {
            symbol.isImplicitJavaRecordComponentAccessor && !session.languageVersionSettings.supportsFeature(it)
        }

    private fun FirCallableDeclaration.computeDefaultQualifiers(
        isForWarningOnly: Boolean = featureForWarning() != null,
    ): JavaTypeQualifiersByElementType? {
        if (isSubstitutionOrIntersectionOverride) return null // Enhancement of fake overrides should not use dispatcher's qualifiers.
        return typeQualifierResolver.extractAndMergeDefaultQualifiers(contextQualifiers, annotations, isForWarningOnly)
    }

    @PrivateForInline
    internal fun enhance(
        original: FirVariableSymbol<*>,
        name: Name,
    ): FirVariableSymbol<*> {
        when (val firElement = original.fir) {
            is FirEnumEntry -> {
                // See org.jetbrains.kotlin.fir.java.FirJavaFacadeKt.convertJavaFieldToFir
                check(firElement.returnTypeRef is FirResolvedTypeRef) {
                    "For Java enum entries we expect its type to be resolved, but got ${firElement.returnTypeRef::class.simpleName}"
                }
                return original
            }
            is FirField -> {
                if (firElement.returnTypeRef !is FirJavaTypeRef) return original
                val newReturnTypeRef = enhanceReturnType(
                    firElement, firElement.computeDefaultQualifiers(),
                    predefinedEnhancementInfo = null
                ).let {
                    val coneTypeOrNull = it.coneType
                    val lowerBound = coneTypeOrNull.lowerBoundIfFlexible()
                    if (lowerBound.isString && firElement.isStatic && firElement.hasConstantInitializer) {
                        it.withReplacedConeType(coneTypeOrNull.withNullability(nullable = false, session.typeContext))
                    } else {
                        it
                    }
                }

                val symbol = FirFieldSymbol(original.callableId!!)
                buildJavaField {
                    this.containingClassSymbol = owner.symbol
                    source = firElement.source
                    moduleData = this@FirSignatureEnhancement.moduleData
                    this.symbol = symbol
                    this.name = name
                    returnTypeRef = newReturnTypeRef
                    javaOrigin = javaOrigin(original.origin.fromSource)
                    isVar = firElement.isVar
                    annotationList = FirDelegatedJavaAnnotationList(firElement)
                    status = firElement.status
                    if (firElement is FirJavaField) {
                        lazyInitializer = firElement.lazyInitializer
                        lazyHasConstantInitializer = firElement.lazyHasConstantInitializer
                        lazyHasInitializer = firElement.lazyHasInitializer
                    } else {
                        initializer = firElement.initializer
                        lazyHasInitializer = lazy { firElement.initializer != null }
                    }

                    dispatchReceiverType = firElement.dispatchReceiverType
                    attributes = firElement.attributes.copy()
                }
                return symbol
            }
            is FirSyntheticProperty -> {
                val propertySymbol = firElement.symbol as FirJavaOverriddenSyntheticPropertySymbol
                val getterDelegate = firElement.getter.delegate
                val overridden = firElement.overridden()
                val enhancedGetterSymbol = getterDelegate.enhanceAccessorOrNull(overridden)
                val setterDelegate = firElement.setter?.delegate
                val enhancedSetterSymbol = setterDelegate?.enhanceAccessorOrNull(overridden)
                if (enhancedGetterSymbol == null && enhancedSetterSymbol == null) {
                    return original
                }
                return buildSyntheticProperty {
                    moduleData = this@FirSignatureEnhancement.moduleData
                    this.name = name
                    symbol = FirJavaOverriddenSyntheticPropertySymbol(propertySymbol.callableId, propertySymbol.getterId)
                    delegateGetter = enhancedGetterSymbol?.fir as FirNamedFunction? ?: getterDelegate
                    delegateSetter = enhancedSetterSymbol?.fir as FirNamedFunction? ?: setterDelegate
                    customStatus = enhanceStatus(firElement.status, firElement, predefinedEnhancementInfo = null, overriddenMembers = overridden)
                    deprecationsProvider = getDeprecationsProviderFromAccessors(session, delegateGetter, delegateSetter)
                    dispatchReceiverType = firElement.dispatchReceiverType
                }.symbol
            }
            else -> {
                if (original is FirPropertySymbol) return original
                errorWithAttachment("Can't make enhancement for ${original::class.java}") {
                    withFirEntry("firElement", firElement)
                }
            }
        }
    }

    private fun FirNamedFunction.enhanceAccessorOrNull(overriddenProperties: List<FirCallableDeclaration>): FirFunctionSymbol<*>? {
        if (!symbol.isEnhanceable()) return null
        return enhancedFunction(symbol, name, overriddenProperties)
    }

    @PrivateForInline
    internal fun enhance(
        original: FirFunctionSymbol<*>,
        name: Name?,
        precomputedOverridden: List<FirCallableDeclaration>?,
    ): FirFunctionSymbol<*> {
        if (!original.isEnhanceable()) {
            return original
        }

        val firMethod = original.fir
        when (firMethod) {
            is FirJavaMethod -> enhanceTypeParameterBounds(firMethod, firMethod::withTypeParameterBoundsResolveLock)
            is FirJavaConstructor -> enhanceTypeParameterBounds(firMethod, firMethod::withTypeParameterBoundsResolveLock)
            else -> {}
        }

        return enhanceMethod(
            firMethod,
            original.callableId,
            name,
            original is FirIntersectionOverrideFunctionSymbol,
            precomputedOverridden
        ).also {
            it.fir.inheritedKtPrivateCls = privateKtSuperClass
        }
    }

    private fun FirCallableSymbol<*>.isEnhanceable(): Boolean {
        return origin is FirDeclarationOrigin.Java || isEnhanceableIntersection() || privateKtSuperClass != null
    }

    /**
     * Intersection overrides with Java and Kotlin overridden symbols need to be enhanced so that we get non-flexible types
     * in the signature.
     * This is required for @PurelyImplements to work properly.
     *
     * We only enhance intersection overrides if their dispatch receiver is equal to [owner], i.e. we don't enhance inherited
     * intersection overrides.
     *
     * See compiler/testData/codegen/box/fakeOverride/javaInheritsKotlinIntersectionOverride.kt.
     */
    private fun FirCallableSymbol<*>.isEnhanceableIntersection(): Boolean {
        return this is FirIntersectionCallableSymbol &&
                dispatchReceiverClassLookupTagOrNull() == owner.symbol.toLookupTag() &&
                unwrapFakeOverrides<FirCallableSymbol<*>>().origin is FirDeclarationOrigin.Enhancement
    }

    private val overriddenComparator: Comparator<FirCallableDeclaration> =
        compareByDescending<FirCallableDeclaration> { it.contextParameters.size }
            .thenByDescending { it.receiverParameter != null }

    private fun enhanceMethod(
        firMethod: FirFunction,
        methodId: CallableId,
        name: Name?,
        isIntersectionOverride: Boolean,
        precomputedOverridden: List<FirCallableDeclaration>?,
    ): FirFunctionSymbol<*> {
        val fakeSource = firMethod.source?.fakeElement(KtFakeSourceElementKind.Enhancement)
        val predefinedEnhancementInfo =
            SignatureBuildingComponents.signature(
                owner.symbol.classId,
                firMethod.computeJvmDescriptor { it.toConeKotlinTypeProbablyFlexible(session, javaTypeParameterStack, fakeSource) }
            ).let { signature ->
                PREDEFINED_FUNCTION_ENHANCEMENT_INFO_BY_SIGNATURE[signature]?.useWarningsIfErrorModeIsNotEnabledYet()
            }

        predefinedEnhancementInfo?.let {
            assert(it.parametersInfo.size == firMethod.valueParameters.size) {
                "Predefined enhancement info for $this has ${it.parametersInfo.size}, but ${firMethod.valueParameters.size} expected"
            }
        }

        val defaultQualifiers = firMethod.computeDefaultQualifiers()
        val overriddenMembers = precomputedOverridden ?: (firMethod as? FirNamedFunction)?.overridden().orEmpty()

        val [newReturnTypeRef, deferredCalc] = if (firMethod is FirNamedFunction) {
            enhanceReturnType(firMethod, overriddenMembers, defaultQualifiers, predefinedEnhancementInfo)
        } else {
            firMethod.returnTypeRef to null
        }

        // Overridden declarations can have different shapes (number of context parameters, receivers and value parameters)
        // (but we assume that the number of context parameters + receiver + value parameters is invariant).
        // We pick the shape of the declaration with the most context parameters, followed by one with receiver.
        // In any case, we mustn't pick the number of context parameters and receivers from different declarations because it could violate
        // the invariant context parameters + receiver + value parameters.
        val representative = overriddenMembers.minWithOrNull(overriddenComparator)
        val contextParameterCount = representative?.contextParameters?.size ?: 0
        val hasReceiver = representative?.receiverParameter != null

        var newReceiverTypeRef: FirResolvedTypeRef? = null
        val enhancedContextParameterTypes = mutableListOf<FirResolvedTypeRef>()
        val enhancedValueParameterTypes = mutableListOf<FirResolvedTypeRef>()

        for ([index, valueParameter] in firMethod.valueParameters.withIndex()) {
            val enhancedType = enhanceValueParameterType(
                ownerFunction = firMethod,
                overriddenMembers = overriddenMembers,
                defaultQualifiers = defaultQualifiers,
                predefinedEnhancementInfo = predefinedEnhancementInfo,
                ownerParameter = valueParameter,
                index = index
            )

            if (index < contextParameterCount) {
                enhancedContextParameterTypes += enhancedType
            } else if (hasReceiver && index == contextParameterCount) {
                newReceiverTypeRef = enhancedType
            } else {
                enhancedValueParameterTypes += enhancedType
            }
        }

        val functionSymbol: FirFunctionSymbol<*>
        var isJavaRecordComponent = false

        var typeParameterSubstitutor: ConeSubstitutor? = null
        val declarationOrigin =
            if (isIntersectionOverride) FirDeclarationOrigin.IntersectionOverride else FirDeclarationOrigin.Enhancement(firMethod.origin)

        val function = when (firMethod) {
            is FirConstructor -> {
                val symbol = FirConstructorSymbol(methodId).also { functionSymbol = it }
                val builder: FirAbstractConstructorBuilder = if (firMethod.isPrimary) {
                    FirPrimaryConstructorBuilder().apply {
                        val resolvedStatus = firMethod.status as? FirResolvedCallableDeclarationStatus
                        val baseStatus = resolvedStatus ?: FirCallableDeclarationStatusImpl(firMethod.visibility, FINAL).apply {
                            // Java annotation class constructors have stable names, copy flag.
                            hasStableParameterNames = firMethod.hasStableParameterNames
                        }
                        status = enhanceStatus(baseStatus, firMethod, predefinedEnhancementInfo, overriddenMembers)
                        this.symbol = symbol
                        dispatchReceiverType = firMethod.dispatchReceiverType
                        attributes = firMethod.attributes.copy()
                    }
                } else {
                    FirConstructorBuilder().apply {
                        status = enhanceStatus(firMethod.status, firMethod, predefinedEnhancementInfo, overriddenMembers)
                        this.symbol = symbol
                        dispatchReceiverType = firMethod.dispatchReceiverType
                        attributes = firMethod.attributes.copy()
                    }
                }
                builder.apply {
                    isLocal = false
                    source = firMethod.source
                    moduleData = this@FirSignatureEnhancement.moduleData
                    resolvePhase = FirResolvePhase.ANALYZED_DEPENDENCIES
                    origin = declarationOrigin
                    typeParameterSubstitutor =
                        this.typeParameters.copyTypeParametersWithNewContainingDeclaration(firMethod, declarationOrigin, functionSymbol)
                    returnTypeRef = if (typeParameterSubstitutor != null && newReturnTypeRef is FirResolvedTypeRef) {
                        newReturnTypeRef.withReplacedConeType(
                            typeParameterSubstitutor.substituteOrNull(newReturnTypeRef.coneType)
                        )
                    } else {
                        newReturnTypeRef!! // Constructors don't have overriddens, newReturnTypeRef is never null
                    }
                    typeParameters.replaceTypeParameterBounds(typeParameterSubstitutor)
                    // Constructors has no extension receiver, and deferredCalc is always null for them
                }
            }
            is FirNamedFunction -> {
                isJavaRecordComponent = firMethod.isJavaRecordComponent == true
                FirNamedFunctionBuilder().apply {
                    source = firMethod.source
                    moduleData = this@FirSignatureEnhancement.moduleData
                    origin = declarationOrigin

                    this.name = name!!
                    status = enhanceStatus(firMethod.status, firMethod, predefinedEnhancementInfo, overriddenMembers)
                    isLocal = false
                    symbol = if (isIntersectionOverride) {
                        FirIntersectionOverrideFunctionSymbol(
                            methodId, overriddenMembers.map { it.symbol },
                            containsMultipleNonSubsumed = (firMethod.symbol as? FirIntersectionCallableSymbol)?.containsMultipleNonSubsumed == true,
                        )
                    } else {
                        FirNamedFunctionSymbol(methodId)
                    }.also { functionSymbol = it }

                    resolvePhase = if (deferredCalc == null) {
                        FirResolvePhase.ANALYZED_DEPENDENCIES
                    } else {
                        FirResolvePhase.IMPLICIT_TYPES_BODY_RESOLVE.previous
                    }

                    typeParameterSubstitutor =
                        this.typeParameters.copyTypeParametersWithNewContainingDeclaration(firMethod, declarationOrigin, functionSymbol)

                    returnTypeRef = if (typeParameterSubstitutor != null && newReturnTypeRef is FirResolvedTypeRef) {
                        newReturnTypeRef.withReplacedConeType(
                            typeParameterSubstitutor?.substituteOrNull(newReturnTypeRef.coneType)
                        )
                    } else {
                        newReturnTypeRef ?: FirImplicitTypeRefImplWithoutSource
                    }
                    val substitutedReceiverTypeRef = newReceiverTypeRef?.withReplacedConeType(
                        typeParameterSubstitutor?.substituteOrNull(newReceiverTypeRef.coneType)
                    )
                    receiverParameter = substitutedReceiverTypeRef?.let { receiverType ->
                        buildReceiverParameter {
                            typeRef = receiverType
                            annotations += firMethod.valueParameters.first().annotations
                            source = receiverType.source?.fakeElement(KtFakeSourceElementKind.ReceiverFromType)
                            symbol = FirReceiverParameterSymbol()
                            moduleData = this@FirSignatureEnhancement.moduleData
                            origin = declarationOrigin
                            containingDeclarationSymbol = this@apply.symbol
                        }
                    }
                    typeParameters.replaceTypeParameterBounds(typeParameterSubstitutor)

                    dispatchReceiverType = firMethod.dispatchReceiverType
                    attributes = firMethod.attributes.copy().apply {
                        if (deferredCalc != null) {
                            deferredCallableCopyReturnType = if (typeParameterSubstitutor != null) {
                                DelegatingDeferredReturnTypeWithSubstitution(deferredCalc, typeParameterSubstitutor!!)
                            } else {
                                deferredCalc
                            }
                        }
                    }
                }
            }
            else -> errorWithAttachment("Unknown Java method to enhance: ${firMethod::class.java}") {
                withFirEntry("firMethod", firMethod)
            }
        }.apply {
            if (contextParameterCount > 0) {
                contextParameters += firMethod.valueParameters
                    .take(contextParameterCount)
                    .zip(enhancedContextParameterTypes) { valueParameter, enhancedReturnType ->
                        buildEnhancedValueParameter(
                            valueParameter,
                            enhancedReturnType,
                            functionSymbol,
                            declarationOrigin,
                            typeParameterSubstitutor,
                            FirValueParameterKind.ContextParameter,
                        )
                    }
            }
            valueParameters += firMethod.valueParameters
                .drop(contextParameterCount + (if (hasReceiver) 1 else 0))
                .zip(enhancedValueParameterTypes) { valueParameter, enhancedReturnType ->
                    buildEnhancedValueParameter(
                        valueParameter,
                        enhancedReturnType,
                        functionSymbol,
                        declarationOrigin,
                        typeParameterSubstitutor,
                        FirValueParameterKind.Regular,
                    )
                }
            annotations += firMethod.annotations
            deprecationsProvider = annotations.getDeprecationsProviderFromAnnotations(session, fromJava = true)
        }.build().apply {
            if (isJavaRecordComponent) {
                this.isJavaRecordComponent = true
            }
            (this as? FirNamedFunction)?.setEqualityBoundTypeFromOverridden(overriddenMembers, session)
            updateIsOperatorFlagIfNeeded(this)
        }

        return function.symbol
    }

    private fun enhanceStatus(
        original: FirCallableDeclarationStatus,
        declaration: FirCallableDeclaration,
        predefinedEnhancementInfo: PredefinedFunctionEnhancementInfo?,
        overriddenMembers: List<FirCallableDeclaration>,
    ): FirCallableDeclarationStatus {
        if (original.returnValueStatus != ReturnValueStatus.Unspecified) return original
        predefinedEnhancementInfo?.returnValueStatus?.takeIf { it != ReturnValueStatus.Unspecified }?.let { newRvStatus ->
            return original.copy(returnValueStatus = newRvStatus)
        }
        val computed = session.mustUseReturnValueStatusComponent.computeMustUseReturnValueForJavaCallable(
            session,
            declaration.symbol,
            owner.symbol,
            owner.javaPackage?.annotations?.mapNotNull { it.classId }
        )
        if (computed != ReturnValueStatus.Unspecified) {
            return original.copy(returnValueStatus = computed)
        }
        overriddenMembers.firstNotNullOfOrNull { overridden ->
            overridden.status.returnValueStatus.takeIf { it != ReturnValueStatus.Unspecified }
        }?.let { newRvStatus ->
            return original.copy(returnValueStatus = newRvStatus)
        }
        return original
    }

    private fun buildEnhancedValueParameter(
        valueParameter: FirValueParameter,
        enhancedReturnType: FirResolvedTypeRef,
        functionSymbol: FirFunctionSymbol<*>,
        declarationOrigin: FirDeclarationOrigin,
        typeParameterSubstitutor: ConeSubstitutor?,
        valueParameterKind: FirValueParameterKind,
    ): FirValueParameter {
        // Java annotation default values with binary expressions like `1.0 / 0.0`
        // are not properly supported and produce error expressions, see IDEA-207252.
        // Updating the type of an error expression causes an exception.
        if (valueParameter.defaultValue !is FirErrorExpression) {
            valueParameter.defaultValue?.replaceConeTypeOrNull(enhancedReturnType.coneType)
        }

        return buildValueParameter {
            source = valueParameter.source
            containingDeclarationSymbol = functionSymbol
            moduleData = this@FirSignatureEnhancement.moduleData
            origin = declarationOrigin
            returnTypeRef = enhancedReturnType.withReplacedConeType(
                typeParameterSubstitutor?.substituteOrNull(enhancedReturnType.coneType)
            )
            this.name = valueParameter.name
            symbol = FirValueParameterSymbol()
            defaultValue = valueParameter.defaultValue
            isCrossinline = valueParameter.isCrossinline
            isNoinline = valueParameter.isNoinline
            isVararg = valueParameter.isVararg
            resolvePhase = FirResolvePhase.ANALYZED_DEPENDENCIES
            annotations += valueParameter.annotations
            this.valueParameterKind = valueParameterKind
        }
    }

    private fun <T : FirTypeParameterRef> MutableList<T>.copyTypeParametersWithNewContainingDeclaration(
        firMethod: FirFunction,
        declarationOrigin: FirDeclarationOrigin,
        functionSymbol: FirFunctionSymbol<*>,
    ): ConeSubstitutor? {
        val typeParameterSubstitutionMap = mutableMapOf<FirTypeParameterSymbol, ConeKotlinType>()
        this += firMethod.typeParameters.map { typeParameter ->
            val newTypeParameter = if (typeParameter is FirTypeParameter) buildTypeParameterCopy(typeParameter) {
                origin = declarationOrigin
                this.symbol = FirTypeParameterSymbol()
                containingDeclarationSymbol = functionSymbol
            } else typeParameter
            if (typeParameter is FirTypeParameter) {
                typeParameterSubstitutionMap[typeParameter.symbol] = ConeTypeParameterType(
                    newTypeParameter.symbol.toLookupTag(), isMarkedNullable = false
                )
            }
            @Suppress("UNCHECKED_CAST")
            newTypeParameter as T
        }

        if (typeParameterSubstitutionMap.isNotEmpty()) {
            return substitutorByMap(typeParameterSubstitutionMap, session)
        }
        return null
    }

    private fun List<FirTypeParameterRef>.replaceTypeParameterBounds(typeParameterSubstitutor: ConeSubstitutor?) {
        forEach { typeParameter ->
            if (typeParameter is FirTypeParameter) {
                typeParameter.replaceBounds(
                    typeParameter.bounds.map { boundTypeRef ->
                        boundTypeRef.withReplacedConeType(typeParameterSubstitutor?.substituteOrNull(boundTypeRef.coneType))
                    }
                )
            }
        }
    }

    private fun PredefinedFunctionEnhancementInfo.useWarningsIfErrorModeIsNotEnabledYet(): PredefinedFunctionEnhancementInfo {
        val stringVersionRepresentation = errorsSinceLanguageVersion ?: return this
        val fromVersionString =
            LanguageVersion.fromVersionString(stringVersionRepresentation) ?: error("Unexpected LV: $stringVersionRepresentation")

        if (session.languageVersionSettings.languageVersion >= fromVersionString) return this

        return warningModeClone ?: error("For not null LV $errorsSinceLanguageVersion, `warningModeClone` should not be null")
    }

    private fun updateIsOperatorFlagIfNeeded(function: FirFunction) {
        if (function !is FirNamedFunction) return
        val isOperator = OperatorFunctionChecks.isOperator(function, session, scopeSession = null).isSuccess
        if (!isOperator) return
        val newStatus = function.status.copy(isOperator = true)
        function.replaceStatus(newStatus)
    }

    private fun enhanceTypeParameterBounds(owner: FirTypeParameterRefsOwner, lock: (() -> Unit) -> Unit) {
        enhanceTypeParameterBounds(owner, owner.typeParameters, lock)
    }

    fun enhanceTypeParameterBounds(
        owner: FirTypeParameterRefsOwner,
        typeParameters: List<FirTypeParameterRef>,
        lock: (() -> Unit) -> Unit,
    ) {
        if (typeParameters.isEmpty()) return
        if (owner in ownersInSecondRoundOfBoundsEnhancement) {
            // The second round on this thread reads the first-round bounds of the same type parameters
            return
        }

        // A reentrant call during the first round runs both rounds itself, and this call finds them published
        val fakeSource = owner.source?.fakeElement(KtFakeSourceElementKind.Enhancement)
        enhanceTypeParameterBoundsFirstRound(typeParameters, fakeSource, lock)

        ownersInSecondRoundOfBoundsEnhancement.withOwner(owner) {
            enhanceTypeParameterBoundsSecondRound(typeParameters, fakeSource, lock)
        }
    }

    /**
     * Computes the [round] outside the [lock] and publishes it under the [lock], unless another thread has published it.
     *
     * A thread that finds the round already published still takes the [lock],
     * so it doesn't continue while the other thread has published only a part of the type parameters.
     */
    private inline fun enhanceTypeParameterBounds(
        typeParameters: List<FirTypeParameterRef>,
        source: KtSourceElement?,
        round: List<FirTypeParameterRef>.(KtSourceElement?) -> List<MutableList<FirResolvedTypeRef>>?,
        crossinline updater: FirJavaTypeParameter.(List<FirResolvedTypeRef>) -> Boolean,
        lock: (() -> Unit) -> Unit,
    ) {
        val enhancedBounds = typeParameters.round(source)
        lock {
            if (enhancedBounds != null) {
                typeParameters.iterateJavaTypeParameters { typeParameter, currentIndex ->
                    typeParameter.updater(enhancedBounds[currentIndex])
                }
            }
        }
    }

    private inline fun List<FirTypeParameterRef>.iterateJavaTypeParameters(
        action: (typeParameter: FirJavaTypeParameter, currentIndex: Int) -> Boolean,
    ): Boolean {
        var currentIndex = 0

        for (typeParameter in this) {
            if (typeParameter is FirJavaTypeParameter) {
                if (!action(typeParameter, currentIndex)) {
                    return false
                }

                currentIndex++
            }
        }

        return true
    }

    private fun performRoundOfBoundsResolution(
        typeParameters: List<FirTypeParameterRef>,
        source: KtSourceElement?,
        round: FirJavaTypeParameter.(JavaTypeParameterStack, KtSourceElement?) -> MutableList<FirResolvedTypeRef>?,
    ): List<MutableList<FirResolvedTypeRef>>? {
        val result = ArrayList<MutableList<FirResolvedTypeRef>>(typeParameters.size)
        val succeed = typeParameters.iterateJavaTypeParameters { typeParameter, _ ->
            val enhancedBounds = typeParameter.round(javaTypeParameterStack, source)
            if (enhancedBounds != null) {
                result += enhancedBounds
                true
            } else {
                false
            }
        }

        return result.takeIf { succeed }
    }


    /**
     * There are four rounds of bounds resolution for Java type parameters
     * 1. Plain conversion of Java types without any enhancement (with approximated raw types)
     * 2. The same conversion, but raw types are now computed precisely
     * 3. Enhancement for top-level types (no enhancement for arguments)
     * 4. Enhancement for the whole types (with arguments)
     *
     * This method requires type parameters that have already been run through the first round
     */
    private fun enhanceTypeParameterBoundsSecondRound(
        typeParameters: List<FirTypeParameterRef>,
        source: KtSourceElement?,
        lock: (() -> Unit) -> Unit,
    ) {
        enhanceTypeParameterBounds(
            typeParameters,
            source,
            lambda@{
                val secondRoundBounds = performRoundOfBoundsResolution(
                    typeParameters,
                    source,
                    FirJavaTypeParameter::performSecondRoundOfBoundsResolution,
                )

                if (secondRoundBounds == null) {
                    // null means here that everything is already enhanced to the last round
                    return@lambda null
                }

                // Type parameters can have interdependencies between them. Assuming that there are no top-level cycles
                // (`A : B, B : A` - invalid), the cycles can still appear when type parameters use each other in argument
                // position (`A : C<B>, B : D<A>` - valid). In this case the precise enhancement of each bound depends on
                // the others' nullability, for which we need to enhance at least its head type constructor.
                typeParameters.replaceEnhancedBounds(secondRoundBounds) { typeParameter, bound ->
                    enhanceTypeParameterBound(typeParameter, bound, forceOnlyHeadTypeConstructor = true)
                }

                typeParameters.replaceEnhancedBounds(secondRoundBounds) { typeParameter, bound ->
                    enhanceTypeParameterBound(typeParameter, bound, forceOnlyHeadTypeConstructor = false)
                }

                secondRoundBounds
            },
            FirJavaTypeParameter::storeBoundsAfterSecondRound,
            lock,
        )
    }

    /**
     * Perform first time initialization of bounds with [FirResolvedTypeRef] instances.
     * But after that, bounds are still not enhanced and moreover might have not totally corrected raw types bounds
     * (see the next step in the method [enhanceTypeParameterBoundsSecondRound])
     *
     * In case of A<T extends A>, or similar cases, the bound is converted to the flexible version A<*>..A<*>?,
     * while in the end it's assumed to be A<A<*>>..A<*>?
     *
     * That's necessary because at this stage it's not quite easy to come just to the final version since for that
     * we would need upper bounds of all the type parameters that might not yet be initialized at the moment.
     *
     * See the usages of [FirJavaTypeConversionMode.TYPE_PARAMETER_BOUND_FIRST_ROUND]
     */
    private fun enhanceTypeParameterBoundsFirstRound(
        typeParameters: List<FirTypeParameterRef>,
        source: KtSourceElement?,
        lock: (() -> Unit) -> Unit,
    ) {
        enhanceTypeParameterBounds(
            typeParameters,
            source,
            { source: KtSourceElement? ->
                performRoundOfBoundsResolution(this, source, FirJavaTypeParameter::performFirstRoundOfBoundsResolution)
            },
            FirJavaTypeParameter::storeBoundsAfterFirstRound,
            lock,
        )
    }

    private inline fun List<FirTypeParameterRef>.replaceEnhancedBounds(
        secondRoundBounds: List<MutableList<FirResolvedTypeRef>>,
        crossinline block: (FirTypeParameter, FirResolvedTypeRef) -> FirResolvedTypeRef,
    ) {
        iterateJavaTypeParameters { typeParameter, currentIndex ->
            secondRoundBounds[currentIndex].replaceAll { block(typeParameter, it) }
            true
        }
    }

    private fun enhanceTypeParameterBound(
        typeParameter: FirTypeParameter,
        bound: FirResolvedTypeRef,
        forceOnlyHeadTypeConstructor: Boolean,
    ): FirResolvedTypeRef = EnhancementSignatureParts(
        session, typeQualifierResolver, typeParameter, isCovariant = false, forceOnlyHeadTypeConstructor,
        AnnotationQualifierApplicabilityType.TYPE_PARAMETER_BOUNDS, contextQualifiers
    ).enhance(bound, emptyList(), FirJavaTypeConversionMode.TYPE_PARAMETER_BOUND_AFTER_FIRST_ROUND)


    fun enhanceSuperTypes(nonEnhancedSuperTypes: List<FirTypeRef>): List<FirTypeRef> {
        val purelyImplementedSupertypeWithEnhancement = getPurelyImplementedSupertypesWithEnhancement(moduleData.session)
        val purelyImplementedSupertypeClassIds = purelyImplementedSupertypeWithEnhancement.types.map { it.classId }
        val purelyImplementedSupertypeClassIdForWarning = purelyImplementedSupertypeWithEnhancement.enhancedTypeForWarning?.classId
        return buildList {
            nonEnhancedSuperTypes.mapNotNullTo(this) { superType ->
                enhanceSuperType(superType).takeUnless {
                    it.coneType.classId in purelyImplementedSupertypeClassIds ||
                            it.coneType.classId == purelyImplementedSupertypeClassIdForWarning
                }
            }
            purelyImplementedSupertypeWithEnhancement.types.forEach {
                add(buildResolvedTypeRef { coneType = it })
            }
            purelyImplementedSupertypeWithEnhancement.enhancedTypeForWarning?.let {
                add(buildResolvedTypeRef { coneType = it })
            }
        }
    }

    private data class TypesWithEnhancement(val types: List<ConeKotlinType>, val enhancedTypeForWarning: ConeKotlinType?)

    private fun getPurelyImplementedSupertypesWithEnhancement(session: FirSession): TypesWithEnhancement {
        val purelyImplementedClassIdFromAnnotation = owner.annotations
            .firstOrNull { it.unexpandedClassId?.asSingleFqName() == JvmAnnotationNames.PURELY_IMPLEMENTS_ANNOTATION }
            ?.let { (it.argumentMapping.mapping.values.firstOrNull() as? FirLiteralExpression) }
            ?.let { it.value as? String }
            ?.takeIf { it.isNotBlank() && isValidJavaFqName(it) }
            ?.let { ClassId.topLevel(FqName(it)) }
        val purelyImplementedClassIds = listOfNotNull(
            purelyImplementedClassIdFromAnnotation,
            FakePureImplementationsProviderWithUpdates.getPurelyImplementedInterface(
                owner.symbol.classId,
                languageVersionSettings = session.languageVersionSettings
            ),
            FakePureImplementationsProvider.getPurelyImplementedInterface(owner.symbol.classId),
        )
        val purelyImplementedClassIdForWarnings =
            FakePureImplementationsProviderWithUpdates.getPurelyImplementedInterfaceForWarnings(
                owner.symbol.classId,
                languageVersionSettings = session.languageVersionSettings
            )
        return TypesWithEnhancement(
            types = purelyImplementedClassIds.mapNotNull {
                it.buildPurelyImplementedSupertypeWithEnhancement(session, purelyImplementedClassIdFromAnnotation)
            },
            enhancedTypeForWarning = purelyImplementedClassIdForWarnings?.buildPurelyImplementedSupertypeWithEnhancement(
                session,
                purelyImplementedClassIdFromAnnotation,
                relevantFeatureForAttributeIfNeeded = LanguageFeature.ConcurrentMapPurelyImplemented
            )
        )
    }

    private fun ClassId.buildPurelyImplementedSupertypeWithEnhancement(
        session: FirSession,
        purelyImplementedClassIdFromAnnotation: ClassId?,
        relevantFeatureForAttributeIfNeeded: LanguageFeature? = null,
    ): ConeKotlinType? {
        val superTypeSymbol = session.symbolProvider.getClassLikeSymbolByClassId(this) ?: return null
        val superTypeParameterSymbols = superTypeSymbol.typeParameterSymbols
        val typeParameters = owner.typeParameters
        val supertypeParameterCount = superTypeParameterSymbols.size
        val typeParameterCount = typeParameters.size
        val parametersAsTypeProjections = when {
            typeParameterCount == supertypeParameterCount ->
                typeParameters.map { ConeTypeParameterType(ConeTypeParameterLookupTag(it.symbol), isMarkedNullable = false) }
            typeParameterCount == 1 && supertypeParameterCount > 1 && purelyImplementedClassIdFromAnnotation == null -> {
                val projection =
                    ConeTypeParameterType(ConeTypeParameterLookupTag(typeParameters.first().symbol), isMarkedNullable = false)
                (1..supertypeParameterCount).map { projection }
            }
            else -> return null
        }
        return ConeClassLikeTypeImpl(
            toLookupTag(),
            if (relevantFeatureForAttributeIfNeeded == null) {
                parametersAsTypeProjections.toTypedArray()
            } else {
                parametersAsTypeProjections.map { type ->
                    ConeFlexibleType(
                        lowerBound = type.withAttributes(
                            type.attributes.add(
                                ExplicitTypeArgumentIfMadeFlexibleSyntheticallyTypeAttribute(
                                    coneType = type,
                                    relevantFeature = relevantFeatureForAttributeIfNeeded
                                )
                            )
                        ),
                        upperBound = ConeTypeParameterType(type.lookupTag, isMarkedNullable = true),
                        isTrivial = true,
                    )
                }.toTypedArray()
            },
            isMarkedNullable = false
        )
    }

    object FakePureImplementationsProviderWithUpdates {
        fun getPurelyImplementedInterface(classFqName: ClassId, languageVersionSettings: LanguageVersionSettings): ClassId? {
            for ([feature, map] in pureImplementationsClassIds.entries) {
                if (!languageVersionSettings.supportsFeature(feature)) continue
                map[classFqName]?.let { return it }
            }
            return null
        }

        fun getPurelyImplementedInterfaceForWarnings(classFqName: ClassId, languageVersionSettings: LanguageVersionSettings): ClassId? {
            for ([feature, map] in pureImplementationsClassIds.entries) {
                if (languageVersionSettings.supportsFeature(feature)) continue
                map[classFqName]?.let { return it }
            }
            return null
        }

        private val pureImplementationsClassIds: EnumMap<LanguageFeature, MutableMap<ClassId, ClassId>> =
            EnumMap(LanguageFeature::class.java)

        context(feature: LanguageFeature)
        private infix fun ClassId.implementedWith(implementations: List<ClassId>) {
            val destination = pureImplementationsClassIds[feature]!!
            implementations.forEach {
                require(it !in destination)
                destination[it] = this
            }
        }

        @Suppress("SameParameterValue")
        private fun withFeature(feature: LanguageFeature, action: context(LanguageFeature) () -> Unit) {
            if (pureImplementationsClassIds[feature] == null) {
                pureImplementationsClassIds[feature] = mutableMapOf()
            }
            context(feature) { action() }
        }

        init {
            withFeature(LanguageFeature.ConcurrentMapPurelyImplemented) {
                // See KT-8761
                ClassId.topLevel(FqName("java.util.concurrent.ConcurrentMap")) implementedWith fqNameListOf(
                    "java.util.concurrent.ConcurrentHashMap", "java.util.concurrent.ConcurrentSkipListMap",
                )
            }
        }

        @Suppress("SameParameterValue")
        private fun fqNameListOf(vararg names: String): List<ClassId> = names.map { ClassId.topLevel(FqName(it)) }
    }


    private fun enhanceSuperType(type: FirTypeRef): FirTypeRef =
        EnhancementSignatureParts(
            session, typeQualifierResolver, null, isCovariant = false, forceOnlyHeadTypeConstructor = false,
            AnnotationQualifierApplicabilityType.TYPE_USE, contextQualifiers
        ).enhance(type, emptyList(), FirJavaTypeConversionMode.SUPERTYPE)

    // ================================================================================================

    private fun enhanceValueParameterType(
        ownerFunction: FirFunction,
        overriddenMembers: List<FirCallableDeclaration>,
        defaultQualifiers: JavaTypeQualifiersByElementType?,
        predefinedEnhancementInfo: PredefinedFunctionEnhancementInfo?,
        ownerParameter: FirValueParameter,
        index: Int,
    ): FirResolvedTypeRef {
        return ownerFunction.enhanceValueParameter(
            overriddenMembers,
            ownerParameter,
            defaultQualifiers,
            TypeInSignature.ValueParameter(index),
            predefinedEnhancementInfo?.parametersInfo?.getOrNull(index),
            forAnnotationMember = owner.classKind == ClassKind.ANNOTATION_CLASS
        )
    }

    private fun enhanceReturnType(
        owner: FirCallableDeclaration,
        defaultQualifiers: JavaTypeQualifiersByElementType?,
        predefinedEnhancementInfo: PredefinedFunctionEnhancementInfo?,
    ): FirResolvedTypeRef {
        return enhanceReturnType(owner, emptyList(), defaultQualifiers, predefinedEnhancementInfo).first!!
    }

    /**
     * Either returns a not-null [FirResolvedTypeRef] or a not-null [DeferredCallableCopyReturnType], never both.
     *
     * [DeferredCallableCopyReturnType] can only (but doesn't need to) be not-null when [overriddenMembers] is non-empty.
     */
    private fun enhanceReturnType(
        owner: FirCallableDeclaration,
        overriddenMembers: List<FirCallableDeclaration>,
        defaultQualifiers: JavaTypeQualifiersByElementType?,
        predefinedEnhancementInfo: PredefinedFunctionEnhancementInfo?,
    ): Pair<FirResolvedTypeRef?, DeferredCallableCopyReturnType?> {
        val containerApplicabilityType = if (owner is FirJavaField) {
            AnnotationQualifierApplicabilityType.FIELD
        } else {
            AnnotationQualifierApplicabilityType.METHOD_RETURN_TYPE
        }
        val forAnnotationMember = if (owner is FirJavaField) {
            // Fields in annotation interfaces are constant declarations that can have any Java type.
            // For example: public @interface MyApi { Integer field = -1; }
            // Therefore, for such annotation interface fields, we use default Java type enhancement.
            false
        } else {
            this.owner.classKind == ClassKind.ANNOTATION_CLASS
        }

        // If any overridden member has an implicit return type, we need to defer the return type computation.
        // If we're saving a private Kotlin supertype,
        // the owner could also be a non-intersected Kotlin declaration with an implicit return type.
        if (overriddenMembers.any { it.returnTypeRef is FirImplicitTypeRef } || privateKtSuperClass != null && owner.returnTypeRef is FirImplicitTypeRef) {
            val deferredReturnTypeCalculation = object : DeferredCallableCopyReturnType() {
                override fun computeReturnType(calc: CallableCopyTypeCalculator): ConeKotlinType {
                    return owner.enhance(
                        overriddenMembers,
                        owner,
                        isCovariant = true,
                        defaultQualifiers,
                        containerApplicabilityType,
                        typeInSignature = TypeInSignature.ReturnPossiblyDeferred(calc),
                        predefinedEnhancementInfo?.returnTypeInfo,
                        forAnnotationMember = forAnnotationMember
                    ).coneType
                }

                override fun toString(): String = "Deferred for Enhancement (Overriddens with Implicit Types)"
            }
            return null to deferredReturnTypeCalculation
        }

        return owner.enhance(
            overriddenMembers,
            owner,
            isCovariant = true,
            defaultQualifiers,
            containerApplicabilityType,
            TypeInSignature.Return,
            predefinedEnhancementInfo?.returnTypeInfo,
            forAnnotationMember = forAnnotationMember
        ) to null
    }

    private abstract class TypeInSignature {
        abstract fun getTypeRef(member: FirCallableDeclaration): FirTypeRef

        object Return : TypeInSignature() {
            override fun getTypeRef(member: FirCallableDeclaration): FirTypeRef = member.returnTypeRef
        }

        class ReturnPossiblyDeferred(private val calc: CallableCopyTypeCalculator) : TypeInSignature() {
            override fun getTypeRef(member: FirCallableDeclaration): FirTypeRef {
                return if (member.isJava) {
                    member.returnTypeRef
                } else {
                    calc.computeReturnType(member) ?: buildErrorTypeRef {
                        diagnostic = ConeSimpleDiagnostic("Could not resolve returnType for $member")
                    }
                }
            }
        }

        class ValueParameter(val index: Int) : TypeInSignature() {
            override fun getTypeRef(member: FirCallableDeclaration): FirTypeRef {
                // The index refers to the unenhanced Java declaration.
                // If `member` is a Kotlin or enhanced Java declaration, it could have context parameters and/or a receiver.
                // Therefore, we need to index into [...context parameters, receiver, ...value parameters].
                val contextParameters = member.contextParameters
                val receiver = member.receiverParameter

                if (index < contextParameters.size) {
                    return contextParameters[index].returnTypeRef
                }

                if (receiver != null && index == contextParameters.size) {
                    return receiver.typeRef
                }

                if (member is FirProperty) {
                    // When we enhance a setter override, the overridden property's return type corresponds to the setter's value parameter
                    return member.returnTypeRef
                }

                checkWithAttachment(member is FirFunction, { "Declaration is not a function" }) {
                    withFirEntry("member", member)
                }

                return member.valueParameters[index - contextParameters.size - (if (receiver != null) 1 else 0)].returnTypeRef
            }
        }
    }

    private fun FirFunction.enhanceValueParameter(
        overriddenMembers: List<FirCallableDeclaration>,
        parameterContainer: FirAnnotationContainer?,
        defaultQualifiers: JavaTypeQualifiersByElementType?,
        typeInSignature: TypeInSignature,
        predefined: TypeEnhancementInfo?,
        forAnnotationMember: Boolean,
    ): FirResolvedTypeRef = enhance(
        overriddenMembers,
        parameterContainer ?: this,
        isCovariant = false,
        parameterContainer?.let {
            typeQualifierResolver.extractAndMergeDefaultQualifiers(defaultQualifiers, it.annotations)
        } ?: defaultQualifiers,
        VALUE_PARAMETER,
        typeInSignature,
        predefined,
        forAnnotationMember
    )

    private fun FirCallableDeclaration.enhance(
        overriddenMembers: List<FirCallableDeclaration>,
        typeContainer: FirAnnotationContainer?,
        isCovariant: Boolean,
        containerQualifiers: JavaTypeQualifiersByElementType?,
        containerApplicabilityType: AnnotationQualifierApplicabilityType,
        typeInSignature: TypeInSignature,
        predefined: TypeEnhancementInfo?,
        forAnnotationMember: Boolean,
    ): FirResolvedTypeRef {
        val typeRef = typeInSignature.getTypeRef(this)
        val typeRefsFromOverridden = overriddenMembers.map { typeInSignature.getTypeRef(it) }
        val mode = when {
            !forAnnotationMember ->
                FirJavaTypeConversionMode.DEFAULT
            containerApplicabilityType == VALUE_PARAMETER && (typeContainer as? FirValueParameter)?.name == DEFAULT_VALUE_PARAMETER ->
                FirJavaTypeConversionMode.ANNOTATION_CONSTRUCTOR_PARAMETER
            else ->
                FirJavaTypeConversionMode.ANNOTATION_MEMBER
        }

        fun parts(qualifiers: JavaTypeQualifiersByElementType?, forceWarnings: Boolean) = EnhancementSignatureParts(
            session, typeQualifierResolver, typeContainer, isCovariant, forceOnlyHeadTypeConstructor = false,
            containerApplicabilityType, qualifiers, forceWarnings
        )

        val featureForWarning = (typeContainer as? FirCallableDeclaration)?.featureForWarning()
        // Only return types of implicit record accessors have forced warnings, so the container is the accessor.
        val partsWithoutForcedWarnings = featureForWarning?.let {
            parts(typeContainer.computeDefaultQualifiers(isForWarningOnly = false), forceWarnings = false)
        }
        return parts(containerQualifiers, forceWarnings = featureForWarning != null)
            .enhance(typeRef, typeRefsFromOverridden, mode, predefined, featureForWarning, partsWithoutForcedWarnings)
    }

    private fun EnhancementSignatureParts.enhance(
        typeRef: FirTypeRef, typeRefsFromOverridden: List<FirTypeRef>,
        mode: FirJavaTypeConversionMode, predefined: TypeEnhancementInfo? = null,
        featureForWarning: LanguageFeature? = null, partsWithoutForcedWarnings: EnhancementSignatureParts? = null,
    ): FirResolvedTypeRef {
        val typeWithoutEnhancement = typeRef.toConeKotlinType(mode, typeRef.source)
        val typesFromOverridden = typeRefsFromOverridden.map { it.toConeKotlinType(mode, typeRef.source) }
        val qualifiers = typeWithoutEnhancement.computeIndexedQualifiers(typesFromOverridden, predefined)
        // The feature only applies to the warnings that it turns into errors.
        val qualifiersForError = partsWithoutForcedWarnings?.run {
            typeWithoutEnhancement.computeIndexedQualifiers(typesFromOverridden, predefined)
        }
        val featureForWarningAt = qualifiersForError?.let {
            { index: Int -> featureForWarning.takeIf { !qualifiersForError(index).isNullabilityQualifierForWarning } }
        }
        return buildResolvedTypeRef {
            coneType = typeWithoutEnhancement.enhance(session, qualifiers, featureForWarningAt) ?: typeWithoutEnhancement
            annotations += typeRef.annotations
            source = typeRef.source
        }
    }

    private fun FirTypeRef.toConeKotlinType(mode: FirJavaTypeConversionMode, source: KtSourceElement?): ConeKotlinType {
        val coneType = toConeKotlinTypeProbablyFlexible(session, javaTypeParameterStack, source, mode)
        return runIf(this is FirJavaTypeRef && type is JavaClassifierTypeImpl && type.classifier == null) {
            // TODO: drop this branch together with old Java facade (KT-70023)
            val classLikeSymbol = getClassLikeSymbolFromExtensionService() ?: return@runIf null
            val typeArguments = coneType.typeArguments.takeIf { it.size == classLikeSymbol.typeParameterSymbols.size }
            // Note: we have to return ConeClassLikeType in SUPERTYPE mode
            if (typeArguments != null) {
                val classLikeType = classLikeSymbol.constructType(typeArguments)
                if (mode == FirJavaTypeConversionMode.SUPERTYPE) classLikeType else classLikeType.toTrivialFlexibleType(session.typeContext)
            } else {
                val rawType = ConeRawType.create(
                    lowerBound = classLikeSymbol.constructType(
                        typeArguments = classLikeSymbol.typeParameterSymbols.getProjectionsForRawType(session, nullabilities = null)
                    ),
                    upperBound = classLikeSymbol.constructStarProjectedType()
                )
                if (mode == FirJavaTypeConversionMode.SUPERTYPE) rawType.lowerBound else rawType
            }
        } ?: coneType
    }

    /**
     * This function is an introduced quirk for temporary support of Java type resolve for generated classes
     *
     * @return generated class symbol that matches the given Java type reference, null otherwise
     */
    private fun FirJavaTypeRef.getClassLikeSymbolFromExtensionService(): FirClassLikeSymbol<*>? {
        val classifierQualifiedName = (type as? JavaClassifierTypeImpl)?.classifierQualifiedName?.let { FqName(it) }
            ?: return null
        val context = DeclarationGenerationContext.Nested(owner.symbol, declaredScope = null, typeResolver = null)
        val shortName = classifierQualifiedName.shortName()
        val parent = classifierQualifiedName.parent()
        var parentSymbol: FirClassSymbol<*>? = owner.symbol
        if (!parent.isRoot) {
            val packageFqName = owner.classId.packageFqName
            val relativeClassName = if (classifierQualifiedName.startsWith(packageFqName)) {
                // my.package.Owner.Builder
                FqName(classifierQualifiedName.asString().substring(packageFqName.asString().length + 1))
            } else {
                // Assume it's a qualified class name from the same package, like Owner.Builder
                // We don't consider accesses from other packages here (as then full-pledged resolve is required)
                classifierQualifiedName
            }
            return session.symbolProvider.getClassLikeSymbolByClassId(ClassId(packageFqName, relativeClassName, isLocal = false))
        }
        // If we know just a short name (like Builder), go bottom-up the owner class hierarchy to find a class
        // that may contain such a generated nested class
        while (parentSymbol != null) {
            if (session.extensionService.declarationGenerators.any {
                    shortName in it.getNestedClassifiersNames(parentSymbol, context)
                }
            ) {
                return session.symbolProvider.getClassLikeSymbolByClassId(parentSymbol.classId.createNestedClassId(shortName))
            }
            parentSymbol = parentSymbol.getContainingClassSymbol() as? FirClassSymbol<*>
        }
        return null
    }
}

/**
 * Delegates computation of return type to [deferredCalc] and substitutes the resulting type with [substitutor].
 */
private class DelegatingDeferredReturnTypeWithSubstitution(
    private val deferredCalc: DeferredCallableCopyReturnType,
    private val substitutor: ConeSubstitutor,
) : DeferredCallableCopyReturnType() {
    override fun computeReturnType(calc: CallableCopyTypeCalculator): ConeKotlinType? {
        return deferredCalc.computeReturnType(calc)?.let(substitutor::substituteOrSelf)
    }

    override fun toString(): String {
        return "DelegatingDeferredReturnTypeWithSubstitution(deferredCalc=$deferredCalc, substitutor=$substitutor)"
    }
}

private class EnhancementSignatureParts(
    private val session: FirSession,
    override val annotationTypeQualifierResolver: FirAnnotationTypeQualifierResolver,
    private val typeContainer: FirAnnotationContainer?,
    override val isCovariant: Boolean,
    override val forceOnlyHeadTypeConstructor: Boolean,
    override val containerApplicabilityType: AnnotationQualifierApplicabilityType,
    override val containerDefaultTypeQualifiers: JavaTypeQualifiersByElementType?,
    private val forceWarnings: Boolean = false,
) : AbstractSignatureParts<FirAnnotation>() {
    override val enableImprovementsInStrictMode: Boolean
        get() = true

    override val skipRawTypeArguments: Boolean
        get() = false

    override val containerAnnotations: Iterable<FirAnnotation>
        get() = typeContainer?.annotations
            ?.filter { annotationTypeQualifierResolver.isAnnotationApplicableFromContainer(it) }
            .orEmpty()

    override val containerIsVarargParameter: Boolean
        get() = typeContainer is FirValueParameter && typeContainer.isVararg

    override val typeSystem: TypeSystemContext
        get() = session.typeContext

    override val isK2: Boolean
        get() = true

    override fun FirAnnotation.forceWarning(unenhancedType: KotlinTypeMarker?): Boolean =
        this is FirJavaExternalAnnotation || forceWarnings && this in typeContainer?.annotations.orEmpty()

    override val KotlinTypeMarker.annotations: Iterable<FirAnnotation>
        get() = this.asCone().typeAnnotations

    override val KotlinTypeMarker.fqNameUnsafe: FqNameUnsafe?
        get() = this.asCone().classId?.asSingleFqName()?.toUnsafe()

    override val KotlinTypeMarker.enhancedForWarnings: ConeKotlinType?
        get() = EnhancedForWarningConeSubstitutor(session.typeContext).substituteOrNull(asCone())

    override fun KotlinTypeMarker.isEqual(other: KotlinTypeMarker): Boolean =
        AbstractTypeChecker.equalTypes(session.typeContext, this, other)

    override fun KotlinTypeMarker.isArrayOrPrimitiveArray(): Boolean = this.asCone().isArrayOrPrimitiveArray

    override val TypeParameterMarker.isFromJava: Boolean
        get() = this.asCone().symbol.fir.origin is FirDeclarationOrigin.Java

    override val KotlinTypeMarker.shouldPropagateBoundNullness: Boolean
        // If 'annotations' is empty or any annotation should propagate nullability, the type should propagate bound nullness.
        // The use of 'none { !... }' is a little ugly, but it seems the only way to achieve the correct empty case.
        get() = annotations.none { !annotationTypeQualifierResolver.shouldPropagateNullability(it) }
}

class FirEnhancedSymbolsStorage(private val cachesFactory: FirCachesFactory) : FirSessionComponent {
    constructor(session: FirSession) : this(session.firCachesFactory)

    val cacheByOwner: FirCache<FirRegularClassSymbol, EnhancementSymbolsCache, Nothing?> =
        cachesFactory.createCache { _ -> EnhancementSymbolsCache(cachesFactory) }

    class FunctionEnhancementContext(
        val enhancement: FirSignatureEnhancement,
        val name: Name?,
        val precomputedOverridden: List<FirCallableDeclaration>?,
    )

    class EnhancementSymbolsCache(cachesFactory: FirCachesFactory) {
        @OptIn(PrivateForInline::class)
        val enhancedFunctions: FirCache<FirFunctionSymbol<*>, FirFunctionSymbol<*>, FunctionEnhancementContext> =
            cachesFactory.createCache { original, context ->
                context.enhancement.enhance(original, context.name, context.precomputedOverridden).also { enhancedVersion ->
                    val enhancedVersionFir = enhancedVersion.fir
                    enhancedVersionFir.initialSignatureAttr?.let {
                        enhancedVersionFir.initialSignatureAttr =
                            context.enhancement.enhancedFunction(it, it.name)
                    }
                }
            }

        @OptIn(PrivateForInline::class)
        val enhancedVariables: FirCache<FirVariableSymbol<*>, FirVariableSymbol<*>, Pair<FirSignatureEnhancement, Name>> =
            cachesFactory.createCache { original, [enhancement, name] ->
                enhancement.enhance(original, name)
            }
    }
}

private val FirSession.enhancedSymbolStorage: FirEnhancedSymbolsStorage by FirSession.sessionComponentAccessor()

/**
 * A per-thread stack of owners.
 */
private class ThreadLocalOwnerStack {
    private val owners: ThreadLocal<MutableList<FirTypeParameterRefsOwner>> = ThreadLocal.withInitial { SmartList() }

    /**
     * Whether the current thread has [owner] on its stack.
     */
    operator fun contains(owner: FirTypeParameterRefsOwner): Boolean = owners.get().any { it === owner }

    /**
     * Runs [action] with [owner] on the current thread's stack.
     */
    inline fun <R> withOwner(owner: FirTypeParameterRefsOwner, action: () -> R): R {
        val currentOwners = owners.get()
        currentOwners += owner
        return try {
            action()
        } finally {
            currentOwners.removeAt(currentOwners.lastIndex)
        }
    }
}

/**
 * Owners whose type parameter bounds the current thread is enhancing in the second round.
 */
private val ownersInSecondRoundOfBoundsEnhancement = ThreadLocalOwnerStack()

/**
 * Whether the current thread is enhancing the bounds of this owner's type parameters in the second round.
 */
internal fun FirTypeParameterRefsOwner.isInSecondRoundOfTypeParameterBoundsEnhancement(): Boolean =
    this in ownersInSecondRoundOfBoundsEnhancement
