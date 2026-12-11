/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers.body.resolve

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.buildValueParameter
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyAccessor
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyBackingField
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.buildEmptyExpressionBlock
import org.jetbrains.kotlin.fir.expressions.impl.FirSingleExpressionBlock
import org.jetbrains.kotlin.fir.extensions.replSnippetResolveExtension
import org.jetbrains.kotlin.fir.extensions.scriptResolutionHacksComponent
import org.jetbrains.kotlin.fir.references.FirResolvedErrorReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.resolve.*
import org.jetbrains.kotlin.fir.resolve.ResolutionMode.ArrayLiteralPosition
import org.jetbrains.kotlin.fir.resolve.calls.ConeResolvedLambdaAtom
import org.jetbrains.kotlin.fir.resolve.calls.candidate.Candidate
import org.jetbrains.kotlin.fir.resolve.calls.candidate.candidate
import org.jetbrains.kotlin.fir.resolve.dfa.FirControlFlowGraphReferenceImpl
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeLocalVariableNoTypeOrInitializer
import org.jetbrains.kotlin.fir.resolve.inference.FirDelegatedPropertyInferenceSession
import org.jetbrains.kotlin.fir.resolve.inference.extractLambdaInfoFromFunctionType
import org.jetbrains.kotlin.fir.resolve.substitution.ChainedSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.asCone
import org.jetbrains.kotlin.fir.resolve.transformers.FirStatusResolver
import org.jetbrains.kotlin.fir.resolve.transformers.contracts.runContractResolveForFunction
import org.jetbrains.kotlin.fir.resolve.transformers.transformVarargTypeToArrayType
import org.jetbrains.kotlin.fir.symbols.id.symbolIdFactory
import org.jetbrains.kotlin.fir.symbols.impl.FirAnonymousObjectSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.fir.types.impl.ResolvedImplicitTypeRef
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.fir.visitors.transformSingle
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.resolve.calls.inference.buildCurrentSubstitutor
import org.jetbrains.kotlin.resolve.calls.inference.components.TypeVariableDirectionCalculator
import org.jetbrains.kotlin.resolve.calls.inference.model.ProvideDelegateFixationPosition
import org.jetbrains.kotlin.types.model.TypeConstructorMarker
import org.jetbrains.kotlin.util.ArrayLiteralResolution
import org.jetbrains.kotlin.util.OnlyForDefaultLanguageFeatureDisabled
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

open class FirDeclarationsResolveTransformer(
    transformer: FirAbstractBodyResolveTransformerDispatcher
) : FirPartialBodyResolveTransformer(transformer) {
    private val statusResolver: FirStatusResolver = FirStatusResolver(session, scopeSession)

    private fun FirDeclaration.visibilityForApproximation(): Visibility {
        val container = if (isReplSnippetDeclaration == true) {
            // REPL snippets have extra nesting due to the snippet class and eval function.
            context.containers.getOrNull(context.containers.size - 3)
        } else {
            context.containers.getOrNull(context.containers.size - 2)
        }
        return visibilityForApproximation(container?.symbol)
    }

    protected fun transformDeclarationContent(declaration: FirDeclaration, data: ResolutionMode): FirDeclaration {
        return transformer.transformDeclarationContent(declaration, data)
    }

    override fun transformDeclarationStatus(
        declarationStatus: FirDeclarationStatus,
        data: ResolutionMode
    ): FirDeclarationStatus {
        return ((data as? ResolutionMode.WithStatus)?.status ?: declarationStatus)
    }

    private fun prepareSignatureForBodyResolve(callableMember: FirCallableDeclaration) {
        callableMember.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
        callableMember.transformReceiverParameter(transformer, ResolutionMode.ContextIndependent)

        callableMember.contextParameters.forEach {
            it.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
        }

        if (callableMember is FirFunction) {
            callableMember.valueParameters.forEach {
                it.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
                it.transformVarargTypeToArrayType(transformer.session)
            }
        }
    }

    protected fun doTransformTypeParameters(declaration: FirMemberDeclaration) {
        for (typeParameter in declaration.typeParameters) {
            typeParameter.transformChildren(transformer, ResolutionMode.ContextIndependent)
        }
    }

    override fun transformEnumEntry(enumEntry: FirEnumEntry, data: ResolutionMode): FirEnumEntry {
        if (implicitTypeOnly) return enumEntry

        dataFlowAnalyzer.enterEnumEntry(enumEntry)
        return context.withEnumEntry(enumEntry) {
            val result = (enumEntry.transformChildren(this, data) as FirEnumEntry)

            val controlFlowGraph = dataFlowAnalyzer.exitEnumEntry()
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(controlFlowGraph))

            result
        }
    }

    override fun transformDanglingModifierList(
        danglingModifierList: FirDanglingModifierList,
        data: ResolutionMode
    ): FirDanglingModifierList {
        if (implicitTypeOnly) return danglingModifierList

        context.withDanglingModifierList(danglingModifierList) {
            danglingModifierList.transformContextParameters(transformer, data)
            danglingModifierList.transformAnnotations(transformer, data)
        }

        return danglingModifierList
    }

    override fun transformProperty(property: FirProperty, data: ResolutionMode): FirProperty = whileAnalysing(session, property) {
        require(property !is FirSyntheticProperty) { "Synthetic properties should not be processed by body transformers" }

        // script top level destructuring declaration container variables should be treated as properties here
        // to avoid CFG/DFA complications
        if (property.symbol is FirLocalPropertySymbol && property.origin != FirDeclarationOrigin.Synthetic.DestructuringDeclarationContainer) {
            // approximation is required for properties in snippets because they may "leak" to the next snippet
            // it is also reflects the current script behavior (in contrast to a local context), i.e. the code
            // `val x = object { val v = 42 }; x.v`
            // will always report unresolved reference on `v` in a script or K1 REPL
            // There are plans to make it work in the future though, see KT-75302
            val returnTypeRequiresApproximation =
                property.returnTypeRef is FirImplicitTypeRef && context.containerIfAny is FirReplSnippet
            prepareSignatureForBodyResolve(property)
            property.transformStatus(this, property.resolveStatus().mode())
            property.getter?.let { it.transformStatus(this, it.resolveStatus(containingProperty = property).mode()) }
            property.setter?.let { it.transformStatus(this, it.resolveStatus(containingProperty = property).mode()) }
            property.backingField?.let { it.transformStatus(this, it.resolveStatus(containingProperty = property).mode()) }
            context.withProperty(property) {
                doTransformTypeParameters(property)
            }
            return transformLocalVariable(property).apply {
                if (returnTypeRequiresApproximation) {
                    replaceReturnTypeRef(
                        (returnTypeRef as FirResolvedTypeRef)
                            .approximateDeclarationType(
                                property.visibilityForApproximation(),
                                isLocal = false
                            )
                    )
                }
            }
        }

        val cannotHaveDeepImplicitTypeRefs = property.backingField?.returnTypeRef !is FirImplicitTypeRef
        if (!property.isConst && implicitTypeOnly && property.returnTypeRef !is FirImplicitTypeRef && cannotHaveDeepImplicitTypeRefs) {
            return property
        }

        val shouldResolveEverything = !implicitTypeOnly
        val bodyResolveState = property.bodyResolveState
        return withFullBodyResolve {
            val initializerIsAlreadyResolved = bodyResolveState >= FirPropertyBodyResolveState.INITIALIZER_RESOLVED
            if (!initializerIsAlreadyResolved) {
                dataFlowAnalyzer.enterProperty(property)
            }

            var backingFieldIsAlreadyResolved = false
            context.withProperty(property) {
                // this is required to resolve annotations and return types on properties of local classes/scripts
                if (shouldResolveEverything) {
                    property.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
                    property.transformReceiverParameter(transformer, ResolutionMode.ContextIndependent)
                    property.transformContextParameters(transformer, ResolutionMode.ContextIndependent)
                    doTransformTypeParameters(property)

                    property.setUnnamedContextParameterNames()
                }

                // TODO: the [skipCleanup] hack should be reverted on fixing KT-79107
                val skipCleanup = property.isReplSnippetDeclaration == true ||
                        property.isScriptTopLevelDeclaration == true &&
                        session.scriptResolutionHacksComponent?.skipTowerDataCleanupForTopLevelInitializers == true
                context.forPropertyInitializer(skipCleanup) {
                    if (!initializerIsAlreadyResolved) {
                        val resolutionMode = withExpectedType(property.returnTypeRef)
                        property.transformInitializer(transformer, resolutionMode)
                        val initializer = property.initializer
                        val expectedType = property.returnTypeRef.coneTypeOrNull
                        if (initializer != null && expectedType != null) {
                            property.replaceInitializer(initializer.wrapIntoNumericClassConversionIfNeeded(expectedType, session))
                        }
                        property.replaceBodyResolveState(FirPropertyBodyResolveState.INITIALIZER_RESOLVED)
                    }

                    if (property.initializer != null) {
                        storeVariableReturnType(property)
                    }

                    val canResolveBackingFieldEarly = property.hasExplicitBackingField || property.returnTypeRef is FirResolvedTypeRef
                    if (!initializerIsAlreadyResolved && canResolveBackingFieldEarly) {
                        property.backingField?.let {
                            transformBackingField(it, withExpectedType(property.returnTypeRef), shouldResolveEverything)
                        }

                        backingFieldIsAlreadyResolved = true
                    }
                }

                // this is required to resolve annotations on properties of local classes
                if (shouldResolveEverything) {
                    property.transformAnnotations(transformer, data)
                    if (initializerIsAlreadyResolved) {
                        property.backingField?.transformAnnotations(transformer, data)
                    }
                }

                val delegate = property.delegate
                if (delegate != null) {
                    if (bodyResolveState == FirPropertyBodyResolveState.ALL_BODIES_RESOLVED) {
                        requireWithAttachment(shouldResolveEverything, { "Invariant is broken" }) {
                            withFirEntry("property", property)
                        }

                        property.resolveAccessors(mayResolveSetterBody = true, shouldResolveEverything = true)
                    } else {
                        transformPropertyAccessorsWithDelegate(property, delegate, shouldResolveEverything)
                        if (property.delegateFieldSymbol != null) {
                            replacePropertyReferenceTypeInDelegateAccessors(property)
                        }

                        property.replaceBodyResolveState(FirPropertyBodyResolveState.ALL_BODIES_RESOLVED)
                    }
                } else {
                    val hasDefaultAccessors =
                        (property.getter == null || property.getter is FirDefaultPropertyAccessor) &&
                                (property.setter == null || property.setter is FirDefaultPropertyAccessor)
                    val mayResolveSetter = shouldResolveEverything || hasDefaultAccessors
                    val propertyTypeRefAfterResolve = property.returnTypeRef
                    val propertyTypeIsKnown = propertyTypeRefAfterResolve is FirResolvedTypeRef
                    val mayResolveGetter = mayResolveSetter || !propertyTypeIsKnown
                    if (mayResolveGetter) {
                        property.resolveAccessors(
                            mayResolveSetterBody = mayResolveSetter,
                            shouldResolveEverything,
                        )
                        property.replaceBodyResolveState(
                            if (mayResolveSetter) FirPropertyBodyResolveState.ALL_BODIES_RESOLVED
                            else FirPropertyBodyResolveState.INITIALIZER_AND_GETTER_RESOLVED
                        )
                    } else {
                        // Even though we're not going to resolve accessors themselves (so as to avoid resolve cycle, like KT-48634),
                        // we still need to resolve types in accessors (as per IMPLICIT_TYPES_BODY_RESOLVE contract).
                        property.getter?.transformTypeWithPropertyType(propertyTypeRefAfterResolve)
                        property.setter?.transformTypeWithPropertyType(propertyTypeRefAfterResolve)
                    }
                }

                if (!initializerIsAlreadyResolved && !backingFieldIsAlreadyResolved) {
                    property.backingField?.let {
                        transformBackingField(it, withExpectedType(property.returnTypeRef), shouldResolveEverything)
                    }
                }
            }

            if (!initializerIsAlreadyResolved) {
                dataFlowAnalyzer.exitProperty(property)?.let {
                    property.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(it))
                }
            }
            if (session.languageVersionSettings.getFlag(AnalysisFlags.headerMode) &&
                !session.languageVersionSettings.getFlag(AnalysisFlags.headerModeKeepPropertyBodies) &&
                !property.isConst &&
                property.returnTypeRef !is FirImplicitTypeRef &&
                !property.hasAnonymousReturnType(session)
            ) {
                property.replaceInitializer(null)
            }

            property
        }
    }

    override fun transformField(field: FirField, data: ResolutionMode): FirField = whileAnalysing(session, field) {
        val returnTypeRef = field.returnTypeRef
        if (implicitTypeOnly) return field

        dataFlowAnalyzer.enterField(field)
        return withFullBodyResolve {
            context.withField(field) {
                field.transformChildren(transformer, withExpectedType(returnTypeRef))
            }
            if (field.initializer != null) {
                storeVariableReturnType(field)
            }
            dataFlowAnalyzer.exitField(field)?.let {
                field.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(it))
            }
            field
        }
    }

    private fun FirFunctionCall.replacePropertyReferenceTypeInDelegateAccessors(property: FirProperty) {
        // var someProperty: SomeType
        //     get() = delegate.getValue(thisRef, kProperty: KProperty0/1/2<..., SomeType>)
        //     set() = delegate.getValue(thisRef, kProperty: KProperty0/1/2<..., SomeType>, value)
        val propertyReferenceAccess = resolvedArgumentMapping?.keys?.toList()?.getOrNull(1) as? FirCallableReferenceAccess ?: return
        val type = propertyReferenceAccess.resolvedType
        if (property.returnTypeRef is FirResolvedTypeRef) {
            val typeArguments = (type as ConeClassLikeType).typeArguments
            val extensionType = property.receiverParameter?.typeRef?.coneType
            val dispatchType = context.containingClassDeclarations.lastOrNull()?.let { containingClass ->
                containingClass.symbol.constructStarProjectedType(containingClass.typeParameters.size)
            }
            propertyReferenceAccess.replaceConeTypeOrNull(
                type.lookupTag.constructClassType(
                    typeArguments.mapIndexed { index, argument ->
                        when (index) {
                            typeArguments.lastIndex -> property.returnTypeRef.coneType
                            0 -> dispatchType ?: extensionType
                            else -> extensionType
                        } ?: argument
                    }.toTypedArray(),
                ).also {
                    session.lookupTracker?.recordTypeResolveAsLookup(
                        it,
                        propertyReferenceAccess.source ?: source,
                        components.file.source
                    )
                }
            )
        }
    }

    private fun replacePropertyReferenceTypeInDelegateAccessors(property: FirProperty) {
        (property.getter?.body?.statements?.singleOrNull() as? FirReturnExpression)?.let { returnExpression ->
            (returnExpression.result as? FirFunctionCall)?.replacePropertyReferenceTypeInDelegateAccessors(property)
        }
        (property.setter?.body?.statements?.singleOrNull() as? FirReturnExpression)?.let { returnExpression ->
            (returnExpression.result as? FirFunctionCall)?.replacePropertyReferenceTypeInDelegateAccessors(property)
        }
        val delegate = property.delegate?.unwrapReplExpressionRef()
        if (delegate is FirFunctionCall &&
            delegate.calleeReference.name == OperatorNameConventions.PROVIDE_DELEGATE &&
            delegate.source?.kind is KtFakeSourceElementKind.DelegatedPropertyAccessor
        ) {
            delegate.replacePropertyReferenceTypeInDelegateAccessors(property)
        }
    }

    private fun transformPropertyAccessorsWithDelegate(
        property: FirProperty,
        delegateContainer: FirExpression,
        shouldResolveEverything: Boolean,
    ) {
        // TODO(???): Can this logic be merged with `transformReplPropertyWithDelegate()` somehow?
        dataFlowAnalyzer.enterDelegateExpression()

        // First, resolve delegate expression in dependent context withing existing (possibly Default) inference session
        val delegateExpression =
            when {
                delegateContainer is FirReplExpressionReference -> {
                    // REPL snippets split property declaration and delegate expression.
                    // Delegate expression is resolved separately, so it doesn't need to be resolved here.
                    null
                }
                delegateContainer !is FirWrappedDelegateExpression -> error("delegate must be wrapped")
                // Resolve delegate expression; after that, delegate will contain either expr.provideDelegate or expr
                property.isLocalVariableOrParameter -> transformDelegateExpression(delegateContainer)
                else -> {
                    // TODO: the [skipCleanup] hack should be reverted on fixing KT-79107
                    val skipCleanup = property.isScriptTopLevelDeclaration == true &&
                            session.scriptResolutionHacksComponent?.skipTowerDataCleanupForTopLevelInitializers == true
                    context.forPropertyInitializer(skipCleanup) {
                        transformDelegateExpression(delegateContainer)
                    }
                }
            }

        // Then, create a root/child inference session based on the resolved delegate expression
        context.withInferenceSession(
            FirDelegatedPropertyInferenceSession(
                resolutionContext,
                callCompleter,
                delegateExpression,
            )
        ) {
            // Delegate expression is null in cases when the REPL snippet eval function is controlling resolution
            // and not the property itself. In these cases, resolving the eval function will resolve the delegate
            // expression as well, so resolution of the delegate expression does not need to be performed here.
            if (delegateExpression != null) {
                require(delegateContainer is FirWrappedDelegateExpression)
                property.replaceDelegate(
                    getResolvedProvideDelegateIfSuccessful(delegateContainer.provideDelegateCall, delegateExpression)
                        ?: delegateExpression
                )
            }

            // We don't use inference from setValue calls (i.e., don't resolve setters until the delegate inference is completed)
            // when the property doesn't have an explicit type.
            // It's necessary because we need to supply the property type as the 3rd argument for `setValue` and there might be uninferred
            // variables from `getValue`.
            // The same logic was used at K1 (see org.jetbrains.kotlin.resolve.DelegatedPropertyResolver.inferDelegateTypeFromGetSetValueMethods)
            val isImplicitTypedProperty = property.returnTypeRef is FirImplicitTypeRef
            val currentPropertyTypeRef = when {
                isImplicitTypedProperty -> {
                    property.resolveGetter(shouldResolveEverything)
                    property.getter!!.returnTypeRef
                }

                else -> {
                    property.resolveAccessors(mayResolveSetterBody = true, shouldResolveEverything)
                    property.returnTypeRef
                }
            } as FirResolvedTypeRef

            /**
             * There are two kinds of properties, which may be transformed by this function:
             *  A. top-level/member properties of non-local class ("public" properties)
             *  B. local delegated properties/delegated properties of local classes ("private" properties)
             *
             * Here are some facts for this differences:
             * 1. Property of kind `B` may be written inside scope of some other delegate/PCLA inference (e.g., inside another delegate or
             *    `buildList` lambda), and property of kind `A` are always analyzed in top-level delegate inference session
             * 2. Once written, the resolved return type ref of property of kind `A` can be observed by different threads.
             *    [ReturnTypeCalculatorWithJump] relies on the contract, that if some callable declaration has FirResolvedTypeRef as a return
             *    type, then it is fully resolved, and this type cannot be changed in the future
             * 3. Properties of kind `B` can contain uncompleted type variables in the return type until outer inference session will be
             *    completed, and it's completely valid (see the example below)
             *
             * ```kotlin
             * val x = buildList l@{
             *     val o = object {
             *         val list by lazy { this@l }
             *     }
             *     // at this point type of `o.list` is `MutableList<T>`
             *     println(o.list.size)
             *     add("hello")
             * }
             * ```
             *
             * 4. Resolution to property of kind `B` outside the local scope they were declared (and so access of its type) cannot happen
             *    before containing declaration will be completely resolved and all inference sessions will be completed:
             *    - if the property if just a local variable, it cannot be observed outside of the local scope
             *    - property of local class can be observed outside the local scope in case of private member declaration with implicit type:
             *
             * ```kotlin
             * class Some {
             *     private val x = buildList {
             *         val o = object {
             *             val list by lazy { this@l }
             *         }
             *         add(o)
             *     }
             *
             *     fun test() {
             *         x.first().list
             *     }
             *  }
             *  ```
             *    In this case we indeed can access the type of `object.list`, but for that we need to resolve the type of corresponding `x`
             *    property first, which means, that the PCLA session of `buildList` will be completed and type of `list` won't contain any
             *    type variables. If `x` has explicit return type, then local type won't be accessible, as it is non-denotable
             *
             * Resolutions:
             *   - to satisfy the statement `2` we should never write an uncompleted return type for properties of kind `A`
             *   - to satisfy the statement `3` we can write an uncompleted type for properties of kind `B`
             *
             * To distinguish these two cases, we can use the fact if there any other inference session (PCLA or delegate) or not in the scope.
             *   And write the uncompleted type only if there isn't. With such check we won't write an uncompleted type for some of properties
             *   of kind `B`, but it's fine, as we will complete the property right away and write the completed type immediately
             */
            if (parentSessionIsNonTrivial && isImplicitTypedProperty) {
                /**
                 * Replacement of implicit type ref with resolved type ref effectively means the publication of the property
                 *   for [ReturnTypeCalculatorWithJump]. In the case of multi-thread analysis (e.g., in IDE) it means that if the return
                 *   type was once set, it may be observed by other threads which resolve access to this property. This implies that for
                 *   properties of kind `A` (see comment above) it's needed to write the return type only once
                 */
                property.replaceReturnTypeRef(currentPropertyTypeRef)
            }

            completeSessionOrPostponeIfNonRoot { finalSubstitutor ->
                val typeRef = finalSubstitutor.substituteOrNull(currentPropertyTypeRef.coneType)?.let { substitutedType ->
                    currentPropertyTypeRef.withReplacedConeType(substitutedType)
                } ?: currentPropertyTypeRef

                property.getter?.transformTypeWithPropertyType(typeRef, forceUpdateForNonImplicitTypes = true)
                property.setter?.transformTypeWithPropertyType(typeRef, forceUpdateForNonImplicitTypes = true)

                property.replaceReturnTypeRef(
                    typeRef.approximateDeclarationType(
                        property.visibilityForApproximation(),
                        property.isLocalVariableOrParameter
                    )
                )

                // `isImplicitTypedProperty` means we haven't run setter resolution yet (see its second usage)
                if (isImplicitTypedProperty) {
                    property.resolveSetter(mayResolveSetterBody = true, shouldResolveEverything = shouldResolveEverything)
                }
            }

            dataFlowAnalyzer.exitDelegateExpression(delegateContainer)
        }
    }

    private fun getResolvedProvideDelegateIfSuccessful(
        provideDelegateCall: FirFunctionCall,
        resolvedDelegateExpression: FirExpression,
    ): FirFunctionCall? {
        provideDelegateCall.replaceExplicitReceiver(resolvedDelegateExpression)

        // Resolve call for provideDelegate, without completion
        // TODO: this generates some nodes in the control flow graph which we don't want if we
        //  end up not selecting this option, KT-59684
        transformer.expressionsTransformer?.transformFunctionCallInternal(
            provideDelegateCall, ResolutionMode.ReceiverResolution, FirExpressionsResolveTransformer.CallResolutionMode.PROVIDE_DELEGATE,
        )

        // If we got successful candidate for provideDelegate, let's select it
        val provideDelegateCandidate = provideDelegateCall.candidate()
        if (provideDelegateCandidate != null && provideDelegateCandidate.isSuccessful) {
            val additionalBinding = findResultTypeForInnerVariableIfNeeded(provideDelegateCall, provideDelegateCandidate)

            val substitutor = ChainedSubstitutor(
                provideDelegateCandidate.substitutor,
                (context.inferenceSession as FirDelegatedPropertyInferenceSession).currentConstraintStorage.buildCurrentSubstitutor(
                    session.typeContext, additionalBinding?.let(::mapOf) ?: emptyMap()
                ).asCone()
            )

            val toTypeVariableSubstituted =
                substitutor.substituteOrSelf(components.typeFromCallee(provideDelegateCall))

            provideDelegateCall.replaceConeTypeOrNull(toTypeVariableSubstituted)
            return provideDelegateCall
        }

        val provideDelegateReference = provideDelegateCall.calleeReference
        if (provideDelegateReference is FirResolvedNamedReference && provideDelegateReference !is FirResolvedErrorReference) {
            return provideDelegateCall
        }

        return null
    }

    override fun transformPropertyAccessor(propertyAccessor: FirPropertyAccessor, data: ResolutionMode): FirPropertyAccessor {
        return propertyAccessor.also {
            transformProperty(it.propertySymbol.fir, data)
        }
    }

    private fun transformDelegateExpression(delegate: FirWrappedDelegateExpression): FirExpression =
        delegate.expression.transformSingle(transformer, ResolutionMode.Delegate)
            .transformSingle(components.integerLiteralAndOperatorApproximationTransformer, null)

    /**
     * For supporting the case when `provideDelegate` has a signature with type variable as a return type, like
     *  fun <K> K.provideDelegate(receiver: Any?, property: kotlin.reflect.KProperty<*>): K = this
     *
     * Here, if delegate expression returns something like `Delegate<Tv>` where Tv is a variable and the `Delegate` class contains
     * the member `getValue`, we need to fix `K` into `Delegate<Tv>`, so that resulting `provideDelegate()` expression would have the type,
     * so we could look into its member scope (as we can't look into the member scope of `K` type variable).
     *
     * On another hand, we can't just actually fix `K` variable (or just run FULL completion there) as the current result might refer
     * other not fixed yet type variables, and we would break the contract that fixation results should not contain other type variables.
     *
     * Thus, to support exactly the case when we had to look into the member scope of `K`, we just pretend like we fixing it
     *
     * @see compiler/testData/diagnostics/tests/delegatedProperty/provideDelegate/provideDelegateResolutionWithStubTypes.kt
     *
     * In K1, it was working because we used stub types that are not counted as actual type variables, and we've been completing
     * `provideDelegate` FULLy in the context where outer type variables were stubs (thus counted as proper types).
     *
     * But in K2, we decided to get rid of the stub type concept and just stick to the type variables.
     *
     * @return K to Delegate<Tv> or null in case return type of `provideDelegate` is not a type variable.
     *
     * TODO: reconsider the place where the function belong and it necessity after PCLA is implemented (KT-61740 for tracking)
     */
    private fun findResultTypeForInnerVariableIfNeeded(
        provideDelegate: FirFunctionCall,
        candidate: Candidate
    ): Pair<TypeConstructorMarker, ConeKotlinType>? {
        // We're only interested in the case when `provideDelegate` candidate returns a type variable
        // because in other cases we could look into the member scope of the type.
        val returnTypeBasedOnVariable =
            components.typeFromCallee(provideDelegate)
                // Substitut type parameter to type variable
                .let(candidate.substitutor::substituteOrSelf)
                .unwrapTopLevelVariableType() ?: return null
        val typeVariable = returnTypeBasedOnVariable.typeConstructor

        val candidateSystem = candidate.system
        val candidateStorage = candidateSystem.currentStorage()
        val variableWithConstraints =
            candidateSystem.notFixedTypeVariables[typeVariable] ?: error("Not found type variable $typeVariable")

        var resultType: ConeKotlinType? = null

        // Temporary declare all variables as proper (i.e., all inner variables as improper)
        // Without that, all variables (both inner and outer ones) would be considered as improper,
        // while we want to fix to assume `Delegate<Tv>` as proper because `Tv` belongs to the outer system
        // testData/diagnostics/tests/delegatedProperty/inference/provideDelegateFixationResultContainsOtherInnerVariable.kt
        val typeVariablesCountedAsProperTypes =
            if (session.languageVersionSettings.supportsFeature(LanguageFeature.EliminateSecondKindIncorporation)) {
                candidateSystem.notFixedTypeVariables.keys
            } else {
                candidateSystem.outerTypeVariables.orEmpty()
            }
        candidateSystem.withTypeVariablesThatAreCountedAsProperTypes(typeVariablesCountedAsProperTypes) {
            // TODO: reconsider the approach here (KT-61781 for tracking)
            // Actually, this code might fail with an exception in some rare cases (see KT-61781)
            // The problem is that in the issue example, when fixing T type variable, it has two upper bounds: X and Delegate<Y>
            // So, when ResultTypeResolver builds result type, it tries to intersect them and fails with an exception,
            // because both TypeIntersector and CommonSuperTypeCalculator are not ready to the situation
            // where the part of an input is a type variable.
            //
            // Just for the inspiration, take a look at ResultTypeResolver.Context.buildNotFixedVariablesToStubTypesSubstitutor usages:
            // it seems like they do something relevant.
            resultType = with(candidateSystem) {
                inferenceComponents.resultTypeResolver.findResultTypeOrNull(
                    variableWithConstraints, TypeVariableDirectionCalculator.ResolveDirection.UNKNOWN
                )
            } as? ConeKotlinType ?: return@withTypeVariablesThatAreCountedAsProperTypes


            check(!candidateStorage.hasContradiction) { "We only should try fixing variables on successful provideDelegate candidate" }
            // We don't actually fix it, but add an equality constraint as approximation
            candidateSystem.addEqualityConstraint(returnTypeBasedOnVariable, resultType, ProvideDelegateFixationPosition)

            // By design the resulting type shouldn't create new contradictions, but CST computation might lead to overapproximation
            // which in its turn might run into the failure.
            // Though, we still use the resulting binding as the new CS errors would be reported anyway.
            // TODO: Restore check(!candidateStorage.hasContradiction) assertion once KT-88681 and KT-91962 are fixed.
        }

        return resultType?.let {
            typeVariable to it
        }
    }

    private fun transformLocalVariable(variable: FirProperty): FirProperty = whileAnalysing(session, variable) {
        assert(variable.isLocalVariableOrParameter)
        val delegate = variable.delegate

        val hadExplicitType = variable.returnTypeRef !is FirImplicitTypeRef

        // Required because in the [FirAbstractBodyResolveTransformerDispatcher.transformAnnotationCall] we're skipping the annotations
        // if the container for the declaration is not in the context, and it prevents the correct annotation resolution in REPL snippets
        context.withVariableAsContainerIfNeeded(variable, treatAsProperty = context.containerIfAny is FirReplSnippet) {
            if (variable.origin != FirDeclarationOrigin.ScriptCustomization.Parameter &&
                variable.origin != FirDeclarationOrigin.ScriptCustomization.ParameterFromBaseClass
            ) {
                // script parameters should not be added to CFG to avoid graph building compilations
                dataFlowAnalyzer.enterLocalVariableDeclaration(variable)
            }

            if (delegate != null) {
                transformPropertyAccessorsWithDelegate(variable, delegate, shouldResolveEverything = true)
                if (variable.delegateFieldSymbol != null) {
                    replacePropertyReferenceTypeInDelegateAccessors(variable)
                }
                // This ensures there's no ImplicitTypeRef
                // left in the backingField (witch is always present).
                variable.transformBackingField(transformer, withExpectedType(variable.returnTypeRef))
            } else {
                val resolutionMode = withExpectedType(variable.returnTypeRef)
                if (variable.initializer != null && variable.bodyResolveState < FirPropertyBodyResolveState.INITIALIZER_RESOLVED) {
                    if (variable.isCatchParameter == true) {
                        context.forCatchParameterDefault(session) {
                            dataFlowAnalyzer.resolveCatchDefaultValue(variable) {
                                variable.transformInitializer(transformer, ResolutionMode.ContextIndependent)
                            }
                        }
                    } else {
                        variable.transformInitializer(transformer, resolutionMode)
                        val initializer = variable.initializer
                        val expectedType = variable.returnTypeRef.coneTypeOrNull
                        if (initializer != null && expectedType != null) {
                            variable.replaceInitializer(initializer.wrapIntoNumericClassConversionIfNeeded(expectedType, session))
                        }
                        storeVariableReturnType(variable)
                    }
                }
                variable.transformBackingField(transformer, withExpectedType(variable.returnTypeRef))
                variable.resolveAccessors(mayResolveSetterBody = true)
            }

            // We need this return type transformation to resolve annotations from an implicit type
            variable.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
                .transformOtherChildren(transformer, ResolutionMode.ContextIndependent)

            context.storeVariable(variable, session)
            if (variable.origin != FirDeclarationOrigin.ScriptCustomization.Parameter &&
                variable.origin != FirDeclarationOrigin.ScriptCustomization.ParameterFromBaseClass
            ) {
                // script parameters should not be added to CFG to avoid graph building compilations
                dataFlowAnalyzer.exitLocalVariableDeclaration(variable, hadExplicitType)
            }
        }
        return variable
    }

    /**
     * Note that this function updates the return type of the property using type from setter, if the property itself had
     *   an implicit return type
     *
     * In IDE there's a need to resolve setter's parameter types on the implicit-resolution stage
     *   See ad183434137939a0c9eeea2f7df9ef522672a18e commit.
     *   But for delegate inference case, we don't need both body of the setter and its parameter resolved (SKIP mode)
     */
    private fun FirProperty.resolveAccessors(
        mayResolveSetterBody: Boolean,
        shouldResolveEverything: Boolean = true,
    ) {
        resolveGetter(shouldResolveEverything)

        if (returnTypeRef is FirImplicitTypeRef) {
            storeVariableReturnType(this) // Here, we expect `this.returnTypeRef` is updated from the getter's return type
            // We need update type of getter for case when its type was approximated
            getter?.transformTypeWithPropertyType(returnTypeRef, forceUpdateForNonImplicitTypes = true)
        }

        resolveSetter(mayResolveSetterBody, shouldResolveEverything)

        /*
         * We need the getter body in the `storeVariableReturnType`, so we remove bodies
         * for accessors when they both are resolved
         */
        if (
            session.languageVersionSettings.getFlag(AnalysisFlags.headerMode) &&
            !this.isLocal && !this.isInline
        ) {
            if (getter?.body != null && getter?.isInline == false) getter?.replaceBody(newBody = buildEmptyExpressionBlock())
            if (setter?.body != null && setter?.isInline == false) setter?.replaceBody(newBody = buildEmptyExpressionBlock())
        }
    }

    private fun FirProperty.resolveGetter(shouldResolveEverything: Boolean) {
        getter?.let { transformAccessor(it, this, shouldResolveEverything) }
    }

    private fun ConeKotlinType.unwrapTopLevelVariableType(): ConeTypeVariableType? = when {
        this is ConeTypeVariableType -> this
        this is ConeFlexibleType -> lowerBound.unwrapTopLevelVariableType()
        this is ConeDefinitelyNotNullType -> original.unwrapTopLevelVariableType()
        else -> null
    }

    private fun FirProperty.resolveSetter(
        mayResolveSetterBody: Boolean,
        shouldResolveEverything: Boolean,
    ) {
        setter?.let {
            it.transformTypeWithPropertyType(returnTypeRef)

            if (mayResolveSetterBody) {
                transformAccessor(it, this, shouldResolveEverything)
            }
        }
    }

    private fun FirPropertyAccessor.transformTypeWithPropertyType(
        propertyTypeRef: FirTypeRef,
        forceUpdateForNonImplicitTypes: Boolean = false
    ) {
        when {
            isGetter -> {
                if (returnTypeRef is FirImplicitTypeRef || forceUpdateForNonImplicitTypes) {
                    replaceReturnTypeRef(propertyTypeRef.copyWithNewNullableSource(returnTypeRef.source))
                }
            }
            isSetter -> {
                val valueParameter = valueParameters.firstOrNull() ?: return
                if (valueParameter.returnTypeRef is FirImplicitTypeRef || forceUpdateForNonImplicitTypes) {
                    valueParameter.replaceReturnTypeRef(
                        propertyTypeRef.copyWithNewNullableSource(
                            returnTypeRef.source ?: valueParameter.source?.fakeElement(KtFakeSourceElementKind.ImplicitTypeRef)
                        )
                    )
                }
            }
        }
    }

    private fun <R : FirTypeRef> R.copyWithNewNullableSource(newSource: KtSourceElement?): R {
        if (newSource == null) return this
        return copyWithNewSource(newSource)
    }

    private fun transformAccessor(
        accessor: FirPropertyAccessor,
        owner: FirProperty,
        shouldResolveEverything: Boolean,
    ): Unit = whileAnalysing(session, accessor) {
        context.withPropertyAccessor(owner, accessor) {
            val propertyTypeRef = owner.returnTypeRef

            // Currently, this condition might only be true for delegates, because if type is set explicitly for the property,
            // it's been propagated to receivers in the RawFirBuilder
            if (accessor.returnTypeRef is FirImplicitTypeRef && propertyTypeRef !is FirImplicitTypeRef) {
                accessor.replaceReturnTypeRef(propertyTypeRef)
            }

            if (shouldResolveEverything) {
                accessor.resolveLocalFunctionAnnotations()
            }

            if (accessor is FirDefaultPropertyAccessor || accessor.body == null) {
                transformFunctionContent(accessor, resolutionModeForBody = ResolutionMode.ContextIndependent, shouldResolveEverything)
            } else {
                transformFunctionWithGivenSignature(accessor, shouldResolveEverything)
            }
        }
    }

    private fun FirDeclaration.resolveStatus(
        containingClass: FirClass? = null,
        containingProperty: FirProperty? = null,
    ): FirDeclarationStatus {
        val containingDeclaration = context.containerIfAny
        return statusResolver.resolveStatus(
            this,
            containingClass as? FirRegularClass,
            containingProperty,
            isLocal = containingDeclaration != null && containingClass == null
        )
    }

    override fun transformFile(
        file: FirFile,
        data: ResolutionMode,
    ): FirFile {
        checkSessionConsistency(file)
        return withFileAnalysisExceptionWrapping(file) {
            doTransformFile(file, data)
        }
    }

    override fun transformRegularClass(
        regularClass: FirRegularClass,
        data: ResolutionMode,
    ): FirRegularClass = whileAnalysing(session, regularClass) {
        context.withContainingClass(regularClass) {
            val isLocal = regularClass.isLocal
            if (isLocal && regularClass !in context.targetedLocalClasses) {
                return regularClass.runAllPhasesForLocalClassLikeDeclarations(components, data)
            }

            if (isLocal || !implicitTypeOnly) {
                context.withClassHeader(regularClass) {
                    regularClass.transformAnnotations(this, ResolutionMode.ContextIndependent)
                    regularClass.transformTypeParameters(this, ResolutionMode.ContextIndependent)
                    regularClass.transformSuperTypeRefs(this, ResolutionMode.ContextIndependent)
                }
            }

            doTransformRegularClassContent(regularClass, data)
        }
    }

    open fun withScript(script: FirScript, action: () -> FirScript): FirScript {
        val result = context.withScript(script) {
            // see todo in withFile
            dataFlowAnalyzer.enterScript(script, buildGraph = transformer.buildCfgForScripts)
            action()
        }
        val controlFlowGraph = dataFlowAnalyzer.exitScript()
        if (controlFlowGraph != null) {
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(controlFlowGraph))
        }
        return result
    }

    override fun transformScript(script: FirScript, data: ResolutionMode): FirScript = whileAnalysing(session, script) {
        withScript(script) {
            transformDeclarationContent(script, data) as FirScript
        }
    }

    fun withReplSnippet(
        snippet: FirReplSnippet,
        action: () -> FirReplSnippet,
    ): FirReplSnippet = context.withReplSnippet(snippet) {
        action()
    }

    override fun transformReplSnippet(
        replSnippet: FirReplSnippet,
        data: ResolutionMode,
    ): FirReplSnippet = whileAnalysing(session, replSnippet) {
        withReplSnippet(replSnippet) {
            replSnippet.transformSnippetClass(this, data)
            if (!implicitTypeOnly) {
                session.replSnippetResolveExtension?.updateResolved(replSnippet)
            }

            replSnippet
        }
    }

    override fun transformCodeFragment(codeFragment: FirCodeFragment, data: ResolutionMode): FirCodeFragment {
        dataFlowAnalyzer.enterCodeFragment(codeFragment)
        context.withCodeFragment(codeFragment) {
            transformBlock(codeFragment.block, data)
        }
        dataFlowAnalyzer.exitCodeFragment(codeFragment)
        return codeFragment
    }

    override fun transformTypeAlias(typeAlias: FirTypeAlias, data: ResolutionMode): FirTypeAlias = whileAnalysing(session, typeAlias) {
        if (implicitTypeOnly) return typeAlias
        if (typeAlias.isLocal && typeAlias !in context.targetedLocalClasses) {
            return typeAlias.runAllPhasesForLocalClassLikeDeclarations(components, data)
        }

        @OptIn(PrivateForInline::class)
        context.forTypeAlias(typeAlias) {
            doTransformTypeParameters(typeAlias)
            typeAlias.transformAnnotations(transformer, data)
            typeAlias.transformExpandedTypeRef(transformer, data)
        }

        return typeAlias
    }

    private fun doTransformFile(
        file: FirFile,
        data: ResolutionMode,
    ): FirFile = withFile(file) {
        transformDeclarationContent(file, data) as FirFile
    }

    open fun withFile(
        file: FirFile,
        action: () -> FirFile,
    ): FirFile {
        val result = context.withFile(file) {
            // TODO Must be done within 'withFile' as the context - any the analyzer - is cleared as the first step.
            //  yuk. maybe the clear shouldn't happen for `enterFile`? or at maybe separately?
            // also check whether it is applicable in withScript`
            dataFlowAnalyzer.enterFile(file, buildGraph = transformer.buildCfgForFiles)

            action()
        }

        val controlFlowGraph = dataFlowAnalyzer.exitFile()
        if (controlFlowGraph != null) {
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(controlFlowGraph))
        }

        return result
    }

    protected fun doTransformRegularClassContent(
        regularClass: FirRegularClass,
        data: ResolutionMode
    ): FirRegularClass = forRegularClassBody(regularClass) {
        transformDeclarationContent(regularClass, data) as FirRegularClass
    }

    open fun forRegularClassBody(
        regularClass: FirRegularClass,
        action: () -> FirRegularClass
    ): FirRegularClass {
        dataFlowAnalyzer.enterClass(regularClass, buildGraph = transformer.preserveCFGForClasses)
        val result = context.forRegularClassBody(regularClass) {
            action()
        }

        dataFlowAnalyzer.exitClass()?.let { (memberGraph, staticGraph) ->
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(memberGraph))
            if (staticGraph != null) {
                result.replaceStaticControlFlowGraphReference(FirControlFlowGraphReferenceImpl(staticGraph))
            }
        }

        return result
    }

    override fun transformAnonymousObject(
        anonymousObject: FirAnonymousObject,
        data: ResolutionMode
    ): FirAnonymousObject = whileAnalysing(session, anonymousObject) {
        context.withContainingClass(anonymousObject) {
            if (anonymousObject !in context.targetedLocalClasses) {
                return anonymousObject.runAllPhasesForLocalClassLikeDeclarations(components, data)
            }

            require(anonymousObject.controlFlowGraphReference == null)
            val buildGraph = !implicitTypeOnly
            dataFlowAnalyzer.enterClass(anonymousObject, buildGraph)
            val result = context.withAnonymousObject(anonymousObject) {
                transformDeclarationContent(anonymousObject, data) as FirAnonymousObject
            }
            dataFlowAnalyzer.exitClass()?.let { (memberGraph) ->
                result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(memberGraph))
            }
            result
        }
    }

    override fun transformNamedFunction(
        namedFunction: FirNamedFunction,
        data: ResolutionMode
    ): FirNamedFunction = whileAnalysing(session, namedFunction) {
        val shouldResolveEverything = !implicitTypeOnly
        val returnTypeRef = namedFunction.returnTypeRef
        if ((returnTypeRef !is FirImplicitTypeRef) && implicitTypeOnly) {
            return namedFunction
        }

        val containingDeclaration = context.containerIfAny
        return context.withNamedFunction(namedFunction, session) {
            if (shouldResolveEverything) {
                namedFunction.resolveLocalFunctionAnnotations()
            }

            // A local function may still have a class or a file as the container, e.g., inside their annotation arguments
            val isLocal = namedFunction.status.visibility == Visibilities.Local
            if (containingDeclaration != null && isLocal) {
                // For class members everything should be already prepared
                prepareSignatureForBodyResolve(namedFunction)
                namedFunction.transformStatus(this, namedFunction.resolveStatus().mode())

                if (namedFunction.contractDescription != null) {
                    namedFunction.runContractResolveForFunction(session, scopeSession, context)
                }
            }

            context.forFunctionBody(namedFunction) {
                withFullBodyResolve {
                    transformFunctionWithGivenSignature(namedFunction, shouldResolveEverything = shouldResolveEverything)
                }
            }
        }
    }

    /**
     * If [FirFunction.isLocal] is `true`, resolves all annotations in the function signature.
     *
     * It's necessary to call this before the function parameters are added to the scope so that annotation arguments are not resolved
     * to them.
     *
     * Resolves own annotations and annotations in receiver, type parameters, return type, and context and value parameters.
     * Annotations inside parameter default values are not resolved here because they do in fact observe the function parameters.
     *
     * Non-local functions don't have this problem because their annotations are resolved in a different phase.
     */
    private fun FirFunction.resolveLocalFunctionAnnotations() {
        if (!isLocal) return

        transformReceiverParameter(transformer, ResolutionMode.ContextIndependent)
        transformAnnotations(transformer, ResolutionMode.ContextIndependent)
        transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)

        @OptIn(PrivateForInline::class)
        fun transformValueParameterAnnotations(parameters: List<FirValueParameter>) {
            for (parameter in parameters) {
                context.withContainer(parameter) {
                    parameter
                        .transformAnnotations(transformer, ResolutionMode.ContextIndependent)
                        .transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
                }
            }
        }

        transformValueParameterAnnotations(contextParameters)
        transformValueParameterAnnotations(valueParameters)

        doTransformTypeParameters(this)
    }

    private fun <F : FirFunction> transformFunctionWithGivenSignature(function: F, shouldResolveEverything: Boolean): F {
        @Suppress("UNCHECKED_CAST")
        val result = transformFunctionContent(
            function,
            resolutionModeForBody = ResolutionMode.ContextIndependent,
            shouldResolveEverything
        ) as F

        val body = result.body
        val alreadyResolvedReturnTypeRef = (result.returnTypeRef as? ResolvedImplicitTypeRef)?.typeRef
        if (alreadyResolvedReturnTypeRef != null) {
            result.transformReturnTypeRef(transformer, ResolutionMode.UpdateImplicitTypeRef(alreadyResolvedReturnTypeRef))
        } else if (result.returnTypeRef is FirImplicitTypeRef) {
            val namedFunction = function as? FirNamedFunction
            val returnExpression = (body?.statements?.singleOrNull() as? FirReturnExpression)?.result
            val expressionType = returnExpression?.resolvedType
            val newSource = result.returnTypeRef.source
                ?: returnExpression?.source?.fakeElement(KtFakeSourceElementKind.ImplicitTypeRef)
                ?: function.source?.fakeElement(KtFakeSourceElementKind.ImplicitTypeRef)
            val returnTypeRef = expressionType
                ?.toFirResolvedTypeRef(newSource)
                ?.run {
                    if (function.isReplSnippetDeclaration == true)
                        approximateDeclarationType(
                            namedFunction?.visibilityForApproximation(),
                            isLocal = false,
                            isInlineFunction = namedFunction?.isInline == true,
                        )
                    else
                        approximateDeclarationType(
                            namedFunction?.visibilityForApproximation(),
                            isLocal = namedFunction?.let { it.status.visibility == Visibilities.Local } == true,
                            isInlineFunction = namedFunction?.isInline == true
                        )
                }
                ?: buildErrorTypeRef {
                    source = newSource
                    diagnostic = ConeSimpleDiagnostic("empty body", DiagnosticKind.Other)
                }
            result.transformReturnTypeRef(transformer, ResolutionMode.UpdateImplicitTypeRef(returnTypeRef))
        }
        if (
            session.languageVersionSettings.getFlag(AnalysisFlags.headerMode) &&
            function !is FirPropertyAccessor && // property accessors are processed in `resolveAccessors`
            !function.isInline &&
            !function.isLocal &&
            result.body != null &&
            result.returnTypeRef.coneType.toClassSymbol(session) !is FirAnonymousObjectSymbol // Methods of anonymous return types should be preserved.
        ) {
            // Header mode: once the return type for non-inline function is known, the body can be removed.
            result.replaceBody(buildEmptyExpressionBlock())
        }

        return result
    }

    override fun transformFunction(
        function: FirFunction,
        data: ResolutionMode
    ): FirFunction {
        error("Concrete transform functions should be called")
    }

    protected open fun transformFunctionContent(
        function: FirFunction,
        resolutionModeForBody: ResolutionMode,
        shouldResolveEverything: Boolean,
    ): FirFunction {
        val bodyResolved = function.bodyResolved
        dataFlowAnalyzer.enterFunction(function)

        if (shouldResolveEverything) {
            function
                .transformReturnTypeRef(this, ResolutionMode.ContextIndependent)
                .transformContextParameters(this, ResolutionMode.ContextIndependent)
                .transformValueParameters(this, ResolutionMode.ContextIndependent)
                .transformAnnotations(this, ResolutionMode.ContextIndependent)

            function.setUnnamedContextParameterNames()
        }

        if (!bodyResolved) {
            function.transformBody(this, resolutionModeForBody)
        }

        if (shouldResolveEverything && function is FirContractDescriptionOwner) {
            function.transformContractDescription(this, ResolutionMode.ContextIndependent)
        }

        val controlFlowGraphReference = dataFlowAnalyzer.exitFunction(function)
        if (!bodyResolved) {
            function.replaceControlFlowGraphReference(controlFlowGraphReference)
        }

        return function
    }

    override fun transformConstructor(constructor: FirConstructor, data: ResolutionMode): FirConstructor =
        whileAnalysing(session, constructor) {
            if (implicitTypeOnly) return constructor
            val container = context.containerIfAny as? FirRegularClass
            if (constructor.isPrimary && container?.classKind == ClassKind.ANNOTATION_CLASS) {
                return when {
                    useArrayLiteralResolution() -> {
                        @OptIn(ArrayLiteralResolution::class)
                        context.withAnnotationContext {
                            transformConstructorContent(constructor, data)
                        }
                    }
                    else -> {
                        transformConstructorContent(constructor, data)
                    }
                }
            }

            constructor.resolveLocalFunctionAnnotations()

            return transformConstructorContent(constructor, data)
        }

    override fun transformErrorPrimaryConstructor(
        errorPrimaryConstructor: FirErrorPrimaryConstructor,
        data: ResolutionMode,
    ): FirErrorPrimaryConstructor = transformConstructor(errorPrimaryConstructor, data) as FirErrorPrimaryConstructor

    protected open fun transformConstructorContent(constructor: FirConstructor, data: ResolutionMode): FirConstructor {
        val owningClass = context.containerIfAny as? FirRegularClass

        dataFlowAnalyzer.enterFunction(constructor)

        context.forConstructor(constructor) {
            constructor.transformTypeParameters(transformer, data)
                .transformAnnotations(transformer, data)
                .transformReceiverParameter(transformer, data)
                .transformReturnTypeRef(transformer, data)

            context.forConstructorParameters(constructor, owningClass) {
                constructor.transformValueParameters(transformer, data)
            }
            constructor.transformDelegatedConstructor(transformer, data)
            context.forConstructorBody(constructor, session) {
                constructor.transformBody(transformer, data)
            }
        }

        val controlFlowGraphReference = dataFlowAnalyzer.exitFunction(constructor)
        constructor.replaceControlFlowGraphReference(controlFlowGraphReference)
        return constructor
    }

    override fun transformAnonymousInitializer(
        anonymousInitializer: FirAnonymousInitializer,
        data: ResolutionMode
    ): FirAnonymousInitializer = whileAnalysing(session, anonymousInitializer) {
        if (implicitTypeOnly) return anonymousInitializer
        transformAnonymousInitializerContent(anonymousInitializer, data)
    }

    protected open fun transformAnonymousInitializerContent(
        anonymousInitializer: FirAnonymousInitializer,
        data: ResolutionMode
    ): FirAnonymousInitializer {
        dataFlowAnalyzer.enterInitBlock(anonymousInitializer)
        return context.withAnonymousInitializer(anonymousInitializer, session) {
            val result = transformDeclarationContent(anonymousInitializer, ResolutionMode.ContextIndependent) as FirAnonymousInitializer
            val graph = dataFlowAnalyzer.exitInitBlock(result)
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(graph))
            result
        }
    }

    override fun transformReceiverParameter(
        receiverParameter: FirReceiverParameter,
        data: ResolutionMode,
    ): FirReceiverParameter = whileAnalysing(session, receiverParameter) {
        context.withReceiverParameter(receiverParameter) {
            transformDeclarationContent(receiverParameter, data) as FirReceiverParameter
        }
    }

    override fun transformValueParameter(
        valueParameter: FirValueParameter,
        data: ResolutionMode
    ): FirValueParameter = whileAnalysing(session, valueParameter) {
        dataFlowAnalyzer.enterValueParameter(valueParameter)
        val insideAnnotationConstructorDeclaration =
            (valueParameter.containingDeclarationSymbol as? FirConstructorSymbol)?.resolvedReturnType?.toClassSymbol()?.classKind == ClassKind.ANNOTATION_CLASS
        val result = context.withValueParameter(valueParameter, session) {
            transformDeclarationContent(
                valueParameter,
                if (useArrayLiteralResolution()) {
                    @OptIn(ArrayLiteralResolution::class)
                    withExpectedType(
                        valueParameter.returnTypeRef,
                        arrayLiteralPosition = runIf(insideAnnotationConstructorDeclaration) { ArrayLiteralPosition.AnnotationParameter },
                    )
                } else {
                    withExpectedType(valueParameter.returnTypeRef)
                }
            ) as FirValueParameter
        }

        dataFlowAnalyzer.exitValueParameter(result)?.let { graph ->
            result.replaceControlFlowGraphReference(FirControlFlowGraphReferenceImpl(graph))
        }

        if (result.containingDeclarationSymbol.isAnnotationConstructor(session)) {
            result.evaluatedInitializer = FirExpressionEvaluator.evaluateParameterDefaultValue(result, session, file)
        }

        return result
    }

    override fun transformAnonymousFunctionExpression(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        data: ResolutionMode
    ): FirStatement = whileAnalysing(session, anonymousFunctionExpression) {
        val anonymousFunction = anonymousFunctionExpression.anonymousFunction

        @OptIn(PrivateForInline::class)
        context.withTypeParametersOf(anonymousFunction) {
            anonymousFunction.transformAnnotations(transformer, ResolutionMode.ContextIndependent)
            anonymousFunction.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent)
            anonymousFunction.transformReceiverParameter(transformer, ResolutionMode.ContextIndependent)
            anonymousFunction.contextParameters.forEach { it.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent) }
            anonymousFunction.valueParameters.forEach { it.transformReturnTypeRef(transformer, ResolutionMode.ContextIndependent) }

            if (anonymousFunction.contractDescription != null) {
                anonymousFunction.runContractResolveForFunction(session, scopeSession, context)
            }

            return when (data) {
                is ResolutionMode.ContextDependent -> {
                    dataFlowAnalyzer.enterAnonymousFunctionExpression(anonymousFunctionExpression)
                    context.storeContextForAnonymousFunction(anonymousFunction)
                    anonymousFunctionExpression // return the same instance
                }
                is ResolutionMode.WithExpectedType -> {
                    transformTopLevelAnonymousFunctionExpression(anonymousFunctionExpression, data)
                }


                is ResolutionMode.ContextIndependent,
                is ResolutionMode.AssignmentLValue,
                is ResolutionMode.ReceiverResolution,
                is ResolutionMode.Delegate,
                    -> transformTopLevelAnonymousFunctionExpression(anonymousFunctionExpression, null)
                is ResolutionMode.WithStatus, is ResolutionMode.UpdateImplicitTypeRef -> error("Should not be here in ${data::class} mode")
            }
        }
    }

    override fun transformAnonymousFunction(
        anonymousFunction: FirAnonymousFunction,
        data: ResolutionMode
    ): FirAnonymousFunction = whileAnalysing(session, anonymousFunction) {
        error("Transformation of anonymous function should be performed via `transformAnonymousFunctionExpression`")
    }

    /**
     * For lambdas, which are not a part of a value argument list of some call, like
     * `val x: () -> Unit = {}` or `{}.invoke()`
     */
    private fun transformTopLevelAnonymousFunctionExpression(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        expectedTypeData: ResolutionMode.WithExpectedType?,
    ): FirStatement = when {
        LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument.isEnabled() ->
            components.syntheticCallGenerator.resolveAnonymousFunctionExpressionWithSyntheticOuterCall(
                anonymousFunctionExpression, expectedTypeData, resolutionContext
            )
        else -> {
            @OptIn(OnlyForDefaultLanguageFeatureDisabled::class) // ResolveTopLevelLambdasAsSyntheticCallArgument
            val updatedAnonymousFunction = transformTopLevelAnonymousFunctionInObsoleteWay(
                anonymousFunctionExpression, expectedTypeData?.expectedType
            )
            anonymousFunctionExpression.replaceAnonymousFunction(updatedAnonymousFunction)

            anonymousFunctionExpression
        }
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private fun transformTopLevelAnonymousFunctionInObsoleteWay(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        expectedType: ConeKotlinType?
    ): FirAnonymousFunction {
        dataFlowAnalyzer.enterAnonymousFunctionExpression(anonymousFunctionExpression)
        val anonymousFunction = anonymousFunctionExpression.anonymousFunction
        val resolvedLambdaAtom = expectedType?.let {
            extractLambdaInfoFromFunctionType(
                it,
                anonymousFunctionExpression,
                anonymousFunction,
                returnTypeVariable = null,
                components,
                allowCoercionToExtensionReceiver = true,
                containingCallCandidate = null,
                sourceForFunctionExpression = null,
            )
        }
        var lambda = anonymousFunction
        val valueParameters = when {
            resolvedLambdaAtom != null -> obtainValueParametersFromResolvedLambdaAtom(resolvedLambdaAtom, lambda)
            else -> obtainValueParametersFromExpectedType(expectedType, lambda)
        }

        lambda.replaceReceiverParameter(
            lambda.receiverParameter?.takeIf { it.typeRef !is FirImplicitTypeRef }
                ?: resolvedLambdaAtom?.receiverType?.takeIf {
                    !resolvedLambdaAtom.coerceFirstParameterToExtensionReceiver
                }?.let { coneKotlinType ->
                    lambda.receiverParameter?.apply {
                        replaceTypeRef(
                            typeRef.resolvedTypeFromPrototype(
                                coneKotlinType,
                                fallbackSource = lambda.source?.fakeElement(KtFakeSourceElementKind.LambdaReceiver),
                            )
                        )
                    }
                })

        lambda.replaceContextParameters(
            lambda.contextParameters.takeIf { it.isNotEmpty() }
                ?: resolvedLambdaAtom?.contextParameterTypes?.mapIndexed { index, receiverType ->
                    val sourceElement = lambda.source?.fakeElement(KtFakeSourceElementKind.LambdaContextParameter(index))

                    buildValueParameter {
                        resolvePhase = FirResolvePhase.BODY_RESOLVE
                        source = sourceElement
                        containingDeclarationSymbol = lambda.symbol
                        moduleData = session.moduleData
                        origin = FirDeclarationOrigin.Source
                        name = SpecialNames.UNDERSCORE_FOR_UNUSED_VAR
                        symbol = FirValueParameterSymbol(session.symbolIdFactory.sourceBasedOrUnique(sourceElement))
                        returnTypeRef = receiverType.toFirResolvedTypeRef(sourceElement)
                        valueParameterKind = FirValueParameterKind.ContextParameter
                    }
                }.orEmpty()
        )

        lambda.replaceValueParameters(valueParameters)

        lambda = lambda.transformValueParameters(ImplicitToErrorTypeTransformer, null)
        lambda = lambda.transformContextParameters(ImplicitToErrorTypeTransformer, null)
        lambda.setUnnamedContextParameterNames()

        val initialReturnTypeRef = lambda.returnTypeRef as? FirResolvedTypeRef
        val expectedReturnTypeRef = initialReturnTypeRef
            ?: resolvedLambdaAtom?.returnType?.let {
                lambda.returnTypeRef.resolvedTypeFromPrototype(
                    it, lambda.source?.fakeElement(KtFakeSourceElementKind.ImplicitFunctionReturnType)
                )
            }
        lambda = transformAnonymousFunctionBody(lambda, expectedReturnTypeRef ?: components.noExpectedType)

        if (initialReturnTypeRef == null) {
            lambda.replaceReturnTypeRef(lambda.computeReturnTypeRef(expectedReturnTypeRef))
            session.lookupTracker?.recordTypeResolveAsLookup(lambda.returnTypeRef, lambda.source, context.file.source)
        }

        val kind = runIf(lambda.status.isSuspend) { FunctionTypeKind.SuspendFunction }
            ?: resolvedLambdaAtom?.expectedFunctionTypeKind

        lambda.replaceTypeRef(lambda.constructFunctionTypeRef(session, kind))
        session.lookupTracker?.recordTypeResolveAsLookup(lambda.typeRef, lambda.source, context.file.source)
        lambda.addReturnToLastStatementIfNeeded(session)
        return lambda
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private fun FirAnonymousFunction.computeReturnTypeRef(expected: FirResolvedTypeRef?): FirResolvedTypeRef {
        val returnType = computeReturnType(
            session,
            expected?.coneType,
            isPassedAsFunctionArgument = false,
            dataFlowAnalyzer.returnExpressionsOfAnonymousFunction(this),
        )
        return returnTypeRef.resolvedTypeFromPrototype(
            returnType,
            fallbackSource = source?.fakeElement(KtFakeSourceElementKind.ImplicitFunctionReturnType)
        )
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private object ImplicitToErrorTypeTransformer : FirTransformer<Any?>() {
        override fun <E : FirElement> transformElement(element: E, data: Any?): E {
            return element
        }

        override fun transformValueParameter(
            valueParameter: FirValueParameter,
            data: Any?
        ): FirStatement =
            whileAnalysing(valueParameter.moduleData.session, valueParameter) {
                if (valueParameter.returnTypeRef is FirImplicitTypeRef) {
                    valueParameter.replaceReturnTypeRef(
                        valueParameter.returnTypeRef.resolvedTypeFromPrototype(
                            ConeErrorType(
                                ConeSimpleDiagnostic(
                                    "No type for parameter",
                                    DiagnosticKind.ValueParameterWithNoTypeAnnotation
                                )
                            ),
                            fallbackSource = valueParameter.source?.fakeElement(
                                KtFakeSourceElementKind.ImplicitReturnTypeOfLambdaValueParameter,
                            ),
                        )
                    )
                }
                return valueParameter
            }
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private fun obtainValueParametersFromResolvedLambdaAtom(
        resolvedLambdaAtom: ConeResolvedLambdaAtom,
        lambda: FirAnonymousFunction,
    ): List<FirValueParameter> {
        val singleParameterType = resolvedLambdaAtom.parameterTypes.singleOrNull()
        return when {
            lambda.valueParameters.isEmpty() && singleParameterType != null -> {
                val name = StandardNames.IMPLICIT_LAMBDA_PARAMETER_NAME
                val itSource = lambda.source?.fakeElement(KtFakeSourceElementKind.ItLambdaParameter)

                val itParam = buildValueParameter {
                    resolvePhase = FirResolvePhase.BODY_RESOLVE
                    source = itSource
                    containingDeclarationSymbol = resolvedLambdaAtom.anonymousFunction.symbol
                    moduleData = session.moduleData
                    origin = FirDeclarationOrigin.Source
                    returnTypeRef = singleParameterType.toFirResolvedTypeRef(
                        source = lambda.source?.fakeElement(KtFakeSourceElementKind.ImplicitReturnTypeOfLambdaValueParameter)
                    )
                    this.name = name
                    symbol = FirValueParameterSymbol(session.symbolIdFactory.sourceBasedOrUnique(itSource))
                    isCrossinline = false
                    isNoinline = false
                    isVararg = false
                }

                listOf(itParam)
            }

            else -> {
                val parameters = if (resolvedLambdaAtom.coerceFirstParameterToExtensionReceiver) {
                    val receiver = resolvedLambdaAtom.receiverType ?: error("Coercion to an extension function type, but no receiver found")
                    listOf(receiver) + resolvedLambdaAtom.parameterTypes
                } else {
                    resolvedLambdaAtom.parameterTypes
                }

                obtainValueParametersFromExpectedParameterTypes(parameters, lambda)
            }
        }
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private fun obtainValueParametersFromExpectedType(
        expectedType: ConeKotlinType?,
        lambda: FirAnonymousFunction
    ): List<FirValueParameter> {
        if (expectedType == null) return lambda.valueParameters
        if (!expectedType.isNonReflectFunctionType(session)) return lambda.valueParameters
        val parameterTypes = expectedType.typeArguments
            .mapTo(mutableListOf()) { it.type ?: StandardTypes.NullableAny }
            .also { it.removeLastOrNull() }
        if (expectedType.isExtensionFunctionType) {
            parameterTypes.removeFirstOrNull()
        }
        return obtainValueParametersFromExpectedParameterTypes(parameterTypes, lambda)
    }

    @OnlyForDefaultLanguageFeatureDisabled(LanguageFeature.ResolveTopLevelLambdasAsSyntheticCallArgument)
    private fun obtainValueParametersFromExpectedParameterTypes(
        expectedTypeParameterTypes: List<ConeKotlinType>,
        lambda: FirAnonymousFunction
    ): List<FirValueParameter> {
        return lambda.valueParameters.mapIndexed { index, param ->
            if (param.returnTypeRef is FirResolvedTypeRef) {
                param
            } else {
                val resolvedType =
                    param.returnTypeRef.resolvedTypeFromPrototype(
                        expectedTypeParameterTypes[index],
                        param.source?.fakeElement(KtFakeSourceElementKind.ImplicitReturnTypeOfLambdaValueParameter)
                    )
                param.replaceReturnTypeRef(resolvedType)
                param
            }
        }
    }

    internal fun doTransformAnonymousFunctionBodyFromCallCompletion(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        // When completer knows which return type is expected.
        // Otherwise, return expressions are resolved in ContextDependent mode.
        expectedReturnTypeFromCallPosition: FirResolvedTypeRef?,
    ) {
        val anonymousFunction = anonymousFunctionExpression.anonymousFunction
        val expectedReturnTypeRef =
            expectedReturnTypeFromCallPosition
            // For the case of `fun (): ReturnType = ...`
                ?: anonymousFunction.returnTypeRef.takeUnless { it is FirImplicitTypeRef }

        if (expectedReturnTypeFromCallPosition == null) {
            context.withLambdaBeingAnalyzedInDependentContext(anonymousFunction.symbol) {
                transformAnonymousFunctionBody(anonymousFunction, expectedReturnTypeRef)
            }
        } else {
            transformAnonymousFunctionBody(anonymousFunction, expectedReturnTypeRef)
        }
    }

    private fun transformAnonymousFunctionBody(
        anonymousFunction: FirAnonymousFunction,
        expectedReturnTypeRef: FirTypeRef?
    ): FirAnonymousFunction {
        // `transformFunction` will replace both `typeRef` and `returnTypeRef`, so make sure to keep the former.
        val lambdaType = anonymousFunction.typeRef
        return context.withAnonymousFunction(anonymousFunction) {
            doTransformTypeParameters(anonymousFunction)
            withFullBodyResolve {
                if (anonymousFunction.bodyResolved) return@withFullBodyResolve anonymousFunction

                if (expectedReturnTypeRef is FirResolvedTypeRef) {
                    anonymousFunction.transformReturnTypeRef(transformer, ResolutionMode.UpdateImplicitTypeRef(expectedReturnTypeRef))
                }

                whileAnalysing(session, anonymousFunction) {
                    transformFunctionContent(
                        anonymousFunction,
                        resolutionModeForBody = expectedReturnTypeRef?.let(::withExpectedType) ?: ResolutionMode.ContextDependent,
                        shouldResolveEverything = true,
                    ) as FirAnonymousFunction
                }
            }
        }.apply { replaceTypeRef(lambdaType) }
    }

    override fun transformBackingField(
        backingField: FirBackingField,
        data: ResolutionMode,
    ): FirBackingField = transformBackingField(backingField, data, shouldResolveEverything = true)

    private fun transformBackingField(
        backingField: FirBackingField,
        data: ResolutionMode,
        shouldResolveEverything: Boolean,
    ): FirBackingField = whileAnalysing(session, backingField) {
        val initializerData = when {
            backingField.returnTypeRef is FirResolvedTypeRef -> withExpectedType(backingField.returnTypeRef)
            data is ResolutionMode.WithExpectedType -> data
            data is ResolutionMode.ContextIndependent -> ResolutionMode.ContextIndependent
            else -> ResolutionMode.ContextDependent
        }
        backingField.transformInitializer(transformer, initializerData)
        if (shouldResolveEverything) {
            backingField
                .transformAnnotations(transformer, data)
                .transformReturnTypeRef(transformer, data)
        }

        if (
            backingField.returnTypeRef is FirErrorTypeRef ||
            backingField.returnTypeRef is FirResolvedTypeRef
        ) {
            return backingField
        }

        @OptIn(ResolutionMode.WithExpectedType.ExpectedTypeRefAccess::class)
        val inferredType = if (backingField is FirDefaultPropertyBackingField) {
            (data as? ResolutionMode.WithExpectedType)?.expectedTypeRef
        } else {
            backingField.initializer?.unwrapSmartcastExpression()?.resolvedType?.toFirResolvedTypeRef(source = backingField.source)
        }
        val resultType = inferredType
            ?: return backingField.transformReturnTypeRef(
                transformer,
                ResolutionMode.UpdateImplicitTypeRef(
                    buildErrorTypeRef {
                        diagnostic = ConeSimpleDiagnostic(
                            "Cannot infer variable type without an initializer",
                            DiagnosticKind.InferenceError,
                        )
                        source = backingField.source
                    },
                )
            )
        val expectedType = resultType.toExpectedTypeRef(fallbackSource = backingField.source)
        return backingField.transformReturnTypeRef(
            transformer,
            ResolutionMode.UpdateImplicitTypeRef(
                expectedType.approximateDeclarationType(backingField.visibilityForApproximation(), isLocal = false)
            )
        )
    }

    private fun storeVariableReturnType(variable: FirVariable) {
        val initializer = variable.initializer
        if (variable.returnTypeRef is FirImplicitTypeRef) {
            val resultType = when {
                initializer != null -> {
                    val unwrappedInitializer = initializer.unwrapReplExpressionRef().unwrapSmartcastExpression()
                    unwrappedInitializer.resolvedType.toFirResolvedTypeRef(
                        unwrappedInitializer.source?.fakeElement(KtFakeSourceElementKind.ImplicitTypeRef)
                    )
                }
                variable.getter?.body is FirSingleExpressionBlock -> variable.getter?.returnTypeRef
                else -> null
            }

            val newTypeRef: FirResolvedTypeRef = resultType?.let {
                val expectedType = it.toExpectedTypeRef(fallbackSource = variable.source)
                expectedType.approximateDeclarationType(
                    containingCallableVisibility = variable.visibilityForApproximation(),
                    isLocal = variable.isLocalVariableOrParameter,
                    approximateLocalTypes = variable.isReplSnippetDeclaration == true
                )
            } ?: buildErrorTypeRef {
                diagnostic = ConeLocalVariableNoTypeOrInitializer(variable.symbol)
                source = variable.source
            }
            variable.transformReturnTypeRef(transformer, ResolutionMode.UpdateImplicitTypeRef(newTypeRef))
            if (variable.getter?.returnTypeRef is FirImplicitTypeRef) {
                variable.getter?.transformReturnTypeRef(transformer, ResolutionMode.UpdateImplicitTypeRef(newTypeRef))
            }
        }
    }

    private val FirVariable.isLocalVariableOrParameter: Boolean
        get() = when (symbol) {
            is FirValueParameterSymbol -> true
            is FirLocalPropertySymbol -> true
            else -> false
        }

    private fun FirTypeRef.toExpectedTypeRef(fallbackSource: KtSourceElement?): FirResolvedTypeRef {
        val typeRefSource = (this@toExpectedTypeRef.source ?: fallbackSource)?.fakeElement(KtFakeSourceElementKind.ImplicitTypeRef)
        return when (this) {
            is FirImplicitTypeRef -> {
                buildErrorTypeRef {
                    diagnostic = ConeSimpleDiagnostic("No result type for initializer", DiagnosticKind.InferenceError)
                    source = typeRefSource
                    annotations.addAll(this@toExpectedTypeRef.annotations)
                }
            }
            is FirErrorTypeRef -> buildErrorTypeRef {
                diagnostic = this@toExpectedTypeRef.diagnostic
                source = typeRefSource
                annotations.addAll(this@toExpectedTypeRef.annotations)
            }
            else -> {
                buildResolvedTypeRef {
                    coneType = this@toExpectedTypeRef.coneType
                    source = typeRefSource
                    annotations.addAll(this@toExpectedTypeRef.annotations)
                }
            }
        }
    }


    private val FirFunction.bodyResolved: Boolean
        get() = body?.hasResolvedType == true

    private fun FirProperty.hasAnonymousReturnType(session: FirSession): Boolean {
        return returnTypeRef.coneTypeOrNull?.contains { coneType ->
            coneType.toSymbol(session)?.fir is FirAnonymousObject
        } == true
    }
}
