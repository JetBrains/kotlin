/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.synthetic.FirSyntheticProperty
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.declarations.utils.isStatic
import org.jetbrains.kotlin.fir.diagnostics.ConeDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.buildFunctionTypeConversionExpression
import org.jetbrains.kotlin.fir.expressions.builder.buildSpreadArgumentExpression
import org.jetbrains.kotlin.fir.expressions.impl.FirExpressionStub
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.references.FirNamedReference
import org.jetbrains.kotlin.fir.references.FirResolvedErrorReference
import org.jetbrains.kotlin.fir.references.builder.buildResolvedCallableReference
import org.jetbrains.kotlin.fir.references.builder.buildResolvedNamedReference
import org.jetbrains.kotlin.fir.references.symbol
import org.jetbrains.kotlin.fir.resolve.*
import org.jetbrains.kotlin.fir.resolve.calls.*
import org.jetbrains.kotlin.fir.resolve.calls.candidate.*
import org.jetbrains.kotlin.fir.resolve.calls.stages.TypeArgumentMapping
import org.jetbrains.kotlin.fir.resolve.dfa.FirDataFlowAnalyzer
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.CfgInternals
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.FirAnonymousFunctionReturnExpressionInfo
import org.jetbrains.kotlin.fir.resolve.diagnostics.*
import org.jetbrains.kotlin.fir.resolve.inference.FirTypeVariablesAfterPCLATransformer
import org.jetbrains.kotlin.fir.resolve.substitution.ChainedSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.createTypeSubstitutorByTypeConstructor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.*
import org.jetbrains.kotlin.fir.scopes.CallableCopyTypeCalculator
import org.jetbrains.kotlin.fir.scopes.impl.ConvertibleIntegerOperators.binaryOperatorsWithSignedArgument
import org.jetbrains.kotlin.fir.scopes.impl.FirClassSubstitutionScope
import org.jetbrains.kotlin.fir.scopes.impl.isWrappedIntegerOperator
import org.jetbrains.kotlin.fir.scopes.impl.isWrappedIntegerOperatorForUnsignedType
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SyntheticCallableId
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildStarProjection
import org.jetbrains.kotlin.fir.types.builder.buildTypeProjectionWithVariance
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.fir.visitors.TransformData
import org.jetbrains.kotlin.fir.visitors.transformSingle
import org.jetbrains.kotlin.resolve.calls.NewCommonSuperTypeCalculator
import org.jetbrains.kotlin.resolve.calls.inference.components.ConstraintSystemCompletionMode
import org.jetbrains.kotlin.resolve.calls.inference.model.InferredEmptyIntersection
import org.jetbrains.kotlin.resolve.calls.tower.ApplicabilityDetail
import org.jetbrains.kotlin.resolve.calls.tower.isSuccess
import org.jetbrains.kotlin.types.AbstractTypeChecker
import org.jetbrains.kotlin.types.TypeApproximatorConfiguration
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.model.TypeConstructorMarker
import org.jetbrains.kotlin.types.model.isError
import org.jetbrains.kotlin.util.ArrayLiteralResolution
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.addToStdlib.runUnless

class FirCallCompletionResultsWriterTransformer(
    override val session: FirSession,
    override val scopeSession: ScopeSession,
    private val finalSubstitutor: ConeSubstitutor,
    private val typeCalculator: ReturnTypeCalculator,
    private val typeApproximator: ConeTypeApproximator,
    private val dataFlowAnalyzer: FirDataFlowAnalyzer,
    private val integerOperatorApproximator: IntegerLiteralAndOperatorApproximationTransformer,
    private val samResolver: FirSamResolver,
    private val context: BodyResolveContext,
    private val mode: Mode = Mode.Normal,
) : FirAbstractTreeTransformer<ExpectedArgumentType?>(phase = FirResolvePhase.IMPLICIT_TYPES_BODY_RESOLVE),
    SessionAndScopeSessionHolder{

    private fun finallySubstituteOrNull(
        type: ConeKotlinType,
        // Substitutor from type variables (not type parameters)
        substitutor: ConeSubstitutor = finalSubstitutor,
    ): ConeKotlinType? {
        val result = substitutor.substituteOrNull(type)
        if (result == null && type is ConeIntegerLiteralType) {
            return type.approximateIntegerLiteralType()
        }
        return result?.approximateIntegerLiteralType()
    }

    private fun finallySubstituteOrSelf(type: ConeKotlinType): ConeKotlinType {
        return finallySubstituteOrNull(type) ?: type
    }

    @ArrayLiteralResolution
    private val arrayOfCallTransformer = FirArrayOfCallTransformer()

    @ArrayLiteralResolution
    private var enableArrayOfCallTransformation = false

    enum class Mode {
        Normal,
        DelegatedPropertyCompletion,

        /**
         * This mode solves the following problem:
         *
         * To resolve top-level collection literals and lambdas (ones that are not arguments of a call), we create a synthetic
         * outer call which accepts their expected type (or `Any` if there is no expected type). See [FirSyntheticCallGenerator]
         * for details. These calls are resolved in [org.jetbrains.kotlin.fir.resolve.ResolutionMode.ContextIndependent] resolution mode,
         * hence normally completed in [ConstraintSystemCompletionMode.FULL] completion mode.
         *
         * However, in the case of PCLA, we might complete them in [ConstraintSystemCompletionMode.PCLA_POSTPONED_CALL] mode instead.
         * That means we can't really run the whole pipeline of [FirCallCompletionResultsWriterTransformer] immediately, because
         * that would prevent us from running [FirCallCompletionResultsWriterTransformer] of the outer call of PCLA lambda afterward
         * (among other things, [FirCallCompletionResultsWriterTransformer] removes the candidate from `calleeReference`).
         *
         * (We **need** to run [FirCallCompletionResultsWriterTransformer] of outer call for PCLA because it replaces type variables in types
         * which we may not know after resolving [ConstraintSystemCompletionMode.PCLA_POSTPONED_CALL] call.)
         *
         * On the other hand, some of the work done by [FirCallCompletionResultsWriterTransformer] must be done immediately.
         * In particular, we must convert CLs to function calls and set type for lambda expressions (which sometimes might be used, e.g.,
         * in assignment).
         *
         * This mode performs only these tasks that are necessary immediately.
         *
         * TODO: Apply this mode not only to CLs, but also to lambdas.
         *  That should solve some problems like KT-84926.
         */
        TopLevelSyntheticCallInPclaCompletion,
    }

    @ArrayLiteralResolution
    private inline fun <T> withFirArrayOfCallTransformer(block: () -> T): T {
        enableArrayOfCallTransformation = true
        return try {
            block()
        } finally {
            enableArrayOfCallTransformation = false
        }
    }

    private fun <T : FirQualifiedAccessExpression> prepareQualifiedTransform(
        qualifiedAccessExpression: T, calleeReference: FirNamedReferenceWithCandidate,
    ): T {
        val subCandidate = calleeReference.candidate

        subCandidate.updateSubstitutedMemberIfReceiverContainsTypeVariable()

        val declaration = subCandidate.symbol.fir
        val typeArguments = computeTypeArguments(qualifiedAccessExpression, subCandidate)
        val type = if (declaration is FirCallableDeclaration) {
            val calculated = typeCalculator.tryCalculateReturnType(declaration)
            if (calculated !is FirErrorTypeRef) {
                calculated.coneType
            } else {
                ConeErrorType(calculated.diagnostic)
            }
        } else {
            // this branch is for cases when we have
            // some invalid qualified access expression itself.
            // e.g. `T::toString` where T is a generic type.
            // in these cases we should report an error on
            // the calleeReference.source which is not a fake source.
            ConeErrorType(
                when (declaration) {
                    is FirTypeParameter -> ConeTypeParameterInQualifiedAccess(declaration.symbol)
                    else -> ConeSimpleDiagnostic("Callee reference to candidate without return type: ${declaration.render()}")
                }
            )
        }

        if (mode == Mode.DelegatedPropertyCompletion) {
            // Update type for `$delegateField` in `$$delegateField.get/setValue()` calls inside accessors
            val typeUpdater = TypeUpdaterForPCLAAndDelegateReceivers()
            qualifiedAccessExpression.transformExplicitReceiver(typeUpdater, null)
        }

        var dispatchReceiver = subCandidate.dispatchReceiverExpression()
        var extensionReceiver = subCandidate.chosenExtensionReceiverExpression()
        if (!declaration.isWrappedIntegerOperator()) {
            val expectedDispatchReceiverType = (declaration as? FirCallableDeclaration)?.dispatchReceiverType
            // If the candidate is not successful and extension receiver is Integer literal, it should be approximated
            //   to default type (Int), not expected type of extension receiver
            val expectedExtensionReceiverType = runIf(subCandidate.isSuccessful) {
                (declaration as? FirCallableDeclaration)?.receiverParameter?.typeRef?.coneType
            }
            dispatchReceiver = dispatchReceiver?.transformSingle(integerOperatorApproximator, expectedDispatchReceiverType)
            extensionReceiver = extensionReceiver?.transformSingle(integerOperatorApproximator, expectedExtensionReceiverType)
        }

        if (subCandidate.usedOuterCs) {
            val updaterForThisReferences = TypeUpdaterForPCLAAndDelegateReceivers()
            dispatchReceiver = dispatchReceiver?.transformSingle(updaterForThisReferences, null)
            extensionReceiver = extensionReceiver?.transformSingle(updaterForThisReferences, null)
        }

        qualifiedAccessExpression.apply {
            replaceCalleeReference(calleeReference.toResolvedReference())
            replaceDispatchReceiver(dispatchReceiver)
            replaceExtensionReceiver(extensionReceiver)
            replaceExplicitReceiverIfNecessary(dispatchReceiver, subCandidate)
        }

        qualifiedAccessExpression.replaceContextArguments(subCandidate.contextArguments())

        subCandidate.diagnostics.firstIsInstanceOrNull<NotFunctionAsOperator>()?.let { propertyAsOperator ->
            val coneNotFunctionAsOperator = ConeNotFunctionAsOperator(propertyAsOperator.symbol)
            val nonFatalDiagnostics: List<ConeDiagnostic> = buildList {
                addAll(qualifiedAccessExpression.nonFatalDiagnostics)
                add(coneNotFunctionAsOperator)
            }
            qualifiedAccessExpression.replaceNonFatalDiagnostics(nonFatalDiagnostics)
        }

        qualifiedAccessExpression.replaceConeTypeOrNull(type)
        qualifiedAccessExpression.replaceTypeArguments(typeArguments)

        runPCLARelatedTasksForCandidate(subCandidate)

        session.lookupTracker?.recordTypeResolveAsLookup(type, qualifiedAccessExpression.source, context.file.source)
        return qualifiedAccessExpression
    }

    private fun runPCLARelatedTasksForCandidate(candidate: Candidate) {
        // NB: The order is important here, especially for the case of delegated var property with an implicit type.
        // (see usages of `isImplicitTypedProperty` at FirDeclarationsResolveTransformer.transformPropertyAccessorsWithDelegate)
        for (postponedCall in candidate.postponedPCLACalls) {
            postponedCall.expression.transformSingle(this, null)
        }

        // Currently, those callbacks are only from nested FirDelegatedPropertyInferenceSession.
        // They update the property / accessor types _and_ resolve setter if it wasn't yet resolved (again implicitly typed delegated var).
        // It should be done _after_ completion of the delegation call.
        for (callback in candidate.onPCLACompletionResultsWritingCallbacks) {
            callback(finalSubstitutor)
        }

        // TODO: Be aware of exponent
        // This should happen after `onPCLACompletionResultsWritingCallbacks`,
        // to guarantee that the setter of implicitly typed delegated var is resolved.
        val firStubTypeTransformer = FirTypeVariablesAfterPCLATransformer(finalSubstitutor)
        for (lambda in candidate.lambdasAnalyzedWithPCLA) {
            lambda.transformSingle(firStubTypeTransformer, null)
        }
    }

    /**
     * Currently, it's only necessary for delegate inference, e.g. when the delegate expression returns some generic type
     * with non-fixed yet type variables and inside its member scope we find the `getValue` function that might still contain
     * the type variables, too and they even might be used to adding some constraints for them.
     *
     * After the completion ends and all the variables are fixed, this member candidate still contains them, so what this function does
     * is replace the candidate from Delegate<Tv, ...> scope to the same candidate from Delegate<ResultTypeForT, ..>.
     *
     * The fun fact is that it wasn't necessary before Delegate Inference refactoring because there were stub types left and FIR2IR
     * handled them properly as equal-to-anything unlike the type variable types.
     *
     * See codegen/box/delegatedProperty/noTypeVariablesLeft.kt
     *
     * That all looks a bit ugly, but there are not many options.
     * In an ideal world, we wouldn't have substitution overrides in FIR, but instead used a pair original symbol and substitution
     * everywhere, but we're not there yet.
     *
     * TODO: In future, it would be nice to get rid of it and there's actually a way to do it – not using substitution overrides (see KT-61618)
     */
    private fun Candidate.updateSubstitutedMemberIfReceiverContainsTypeVariable() {
        val updatedSymbol = symbol.updateSubstitutedMemberIfReceiverContainsTypeVariable(usedOuterCs) ?: return
        val oldSymbol = symbol

        @OptIn(Candidate.UpdatingCandidateInvariants::class)
        updateSymbol(updatedSymbol)

        check(updatedSymbol is FirCallableSymbol<*>)

        @OptIn(Candidate.UpdatingCandidateInvariants::class)
        updateSubstitutor(
            substitutorByMap(
                updatedSymbol.typeParameterSymbols.zip(freshVariables).associate { [typeParameter, typeVariable] ->
                    typeParameter to typeVariable.defaultType
                },
                session,
            )
        )

        if (updatedSymbol !is FirFunctionSymbol) return
        require(oldSymbol is FirFunctionSymbol)

        val oldArgumentMapping = argumentMapping
        val oldValueParametersToNewMap = oldSymbol.valueParameterSymbols.zip(updatedSymbol.valueParameterSymbols).toMap()

        @OptIn(Candidate.UpdatingCandidateInvariants::class)
        updateArgumentMapping(oldArgumentMapping.mapValuesTo(linkedMapOf()) { oldValueParametersToNewMap[it.value.symbol]!!.fir })
    }

    private fun FirBasedSymbol<*>.updateSubstitutedMemberIfReceiverContainsTypeVariable(usedOuterCs: Boolean): FirBasedSymbol<*>? {
        // TODO: Add assertion that this function returns not-null only for BI and delegation inference
        if (mode != Mode.DelegatedPropertyCompletion && !usedOuterCs) return null

        val fir = fir
        if (fir !is FirCallableDeclaration) return null

        val dispatchReceiverType = fir.dispatchReceiverType ?: return null
        val updatedDispatchReceiverType = finalSubstitutor.substituteOrNull(dispatchReceiverType) ?: return null

        val scope =
            updatedDispatchReceiverType.scope(
                CallableCopyTypeCalculator.DoNothing,
                FirResolvePhase.STATUS
            ) as? FirClassSubstitutionScope ?: return null

        val original = fir.originalForSubstitutionOverride ?: return null

        if (fir is FirSyntheticProperty && fir.symbol is FirSimpleSyntheticPropertySymbol && original is FirSyntheticProperty) {
            var result: FirBasedSymbol<*>? = null
            FirSyntheticPropertiesScope.createIfSyntheticNamesProviderIsDefined(session, updatedDispatchReceiverType, scope)
                ?.processPropertiesByName(fir.name) {
                    val newProperty = it.fir as? FirSyntheticProperty ?: return@processPropertiesByName
                    val originalForNew = newProperty.originalForSubstitutionOverride ?: return@processPropertiesByName
                    if (originalForNew.getter.delegate == original.getter.delegate) {
                        check(result == null)
                        result = it
                    }
                }

            return result ?: error("Not found synthetic property: ${fir.renderWithType()}")
        }

        return findSingleSubstitutedSymbolWithOriginal(original.symbol) { processor ->
            when (original) {
                is FirNamedFunction -> scope.processFunctionsByName(original.name, processor)
                is FirProperty -> scope.processPropertiesByName(original.name, processor)
                is FirConstructor -> scope.processDeclaredConstructors(processor)
                else -> error("Unexpected declaration kind ${original.render()}")
            }
        }
    }

    private fun findSingleSubstitutedSymbolWithOriginal(
        original: FirBasedSymbol<*>,
        processCallables: ((FirCallableSymbol<*>) -> Unit) -> Unit,
    ): FirBasedSymbol<*> {
        var result: FirBasedSymbol<*>? = null

        processCallables { symbol ->
            if (symbol.originalForSubstitutionOverride == original) {
                check(result == null) {
                    "Expected single, but ${result!!.fir.render()} and ${symbol.fir.render()} found"
                }
                result = symbol
            }
        }

        return result ?: error("No symbol found for ${original.fir.render()}")
    }

    override fun transformQualifiedAccessExpression(
        qualifiedAccessExpression: FirQualifiedAccessExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val calleeReference = qualifiedAccessExpression.calleeReference as? FirNamedReferenceWithCandidate
            ?: return qualifiedAccessExpression
        val result = prepareQualifiedTransform(qualifiedAccessExpression, calleeReference)
        val subCandidate = calleeReference.candidate

        val resultType = result.resolvedType.substituteType(subCandidate)
        resultType.ensureResolvedTypeDeclaration(session)
        result.replaceConeTypeOrNull(resultType)
        session.lookupTracker?.recordTypeResolveAsLookup(resultType, qualifiedAccessExpression.source, context.file.source)

        result.addNonFatalDiagnostics(subCandidate)
        return result
    }

    override fun transformPropertyAccessExpression(
        propertyAccessExpression: FirPropertyAccessExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        data?.argumentReplacements?.get(propertyAccessExpression)?.let { replacement ->
            return replacement.transformSingle(this, data)
        }
        return transformQualifiedAccessExpression(propertyAccessExpression, data)
    }

    override fun transformResolvedQualifier(resolvedQualifier: FirResolvedQualifier, data: ExpectedArgumentType?): FirStatement {
        data?.argumentReplacements?.get(resolvedQualifier)?.let { replacement ->
            return replacement.transformSingle(this, data)
        }
        // The original name is not needed anymore once the containing call is completed
        resolvedQualifier.replaceOriginalNameForContextSensitiveResolution(null)
        return super.transformResolvedQualifier(resolvedQualifier, data)
    }

    @ArrayLiteralResolution
    private fun transformArrayLiteralInAnnotation(arrayLiteral: FirCollectionLiteral, data: ExpectedArgumentType?): FirStatement {
        if (arrayLiteral.hasResolvedType) return arrayLiteral
        val expectedArrayType = data?.getExpectedType(arrayLiteral)
        val expectedArrayElementType = expectedArrayType?.arrayElementType()
        arrayLiteral.transformChildren(this, expectedArrayElementType?.toExpectedType(data.argumentReplacements))
        val arrayElementType =
            session.typeContext.commonSuperTypeOrNull(arrayLiteral.arguments.map { it.resolvedType })?.let {
                typeApproximator.approximateToSuperType(
                    it,
                    TypeApproximatorConfiguration.IntermediateApproximationToSupertypeAfterCompletionInK2
                ) ?: it
            } ?: expectedArrayElementType ?: session.builtinTypes.nullableAnyType.coneType
        arrayLiteral.resultType =
            arrayElementType.createArrayType(createPrimitiveArrayTypeIfPossible = expectedArrayType?.fullyExpandedType()?.isPrimitiveArray == true)
        return arrayLiteral
    }

    override fun transformCollectionLiteral(
        collectionLiteral: FirCollectionLiteral,
        data: ExpectedArgumentType?
    ): FirStatement {
        if (useArrayLiteralResolution()) {
            @OptIn(ArrayLiteralResolution::class)
            return transformArrayLiteralInAnnotation(collectionLiteral, data)
        }

        data?.argumentReplacements?.get(collectionLiteral)?.let { replacement ->
            handleArgumentReplacementInCfg(collectionLiteral, replacement)
            return if (mode == Mode.TopLevelSyntheticCallInPclaCompletion) {
                replacement.apply {
                    // we need to replace already fixed type variables here
                    // otherwise, we may try to incorporate constraints with fixed variables later
                    replaceConeTypeOrNull(finallySubstituteOrSelf(resultType))
                }
            } else replacement.transform(this, data)
        }

        return collectionLiteral
    }

    @OptIn(CfgInternals::class)
    private fun handleArgumentReplacementInCfg(original: FirExpression, replacement: FirExpression) {
        if (original !is FirCollectionLiteral) return
        check(replacement is FirFunctionCall) {
            "Collection literal replacement must be a ${FirFunctionCall::class.simpleName}"
        }
        dataFlowAnalyzer.updateCollectionLiteralNodes(original, replacement)
    }

    override fun transformFunctionCall(functionCall: FirFunctionCall, data: ExpectedArgumentType?): FirStatement {
        val calleeReference = functionCall.calleeReference as? FirNamedReferenceWithCandidate
            ?: return functionCall
        val subCandidate = calleeReference.candidate

        if (mode == Mode.TopLevelSyntheticCallInPclaCompletion) {
            functionCall.transformArgumentList(subCandidate.createArgumentsMapping(calleeReference.isError))
            return functionCall
        }
        val result = prepareQualifiedTransform(functionCall, calleeReference)
        val originalArgumentList = result.argumentList
        val resultType = result.resolvedType.substituteType(
            subCandidate,
            substitutor = subCandidate.prepareCustomReturnTypeSubstitutorForFunctionCall() ?: finalSubstitutor
        )
        val allArgs = calleeReference.computeAllArguments(originalArgumentList)
        val (regularMapping, allArgsMapping) = subCandidate.handleVarargsAndReturnResultingArgumentsMapping(allArgs)
        if (calleeReference.isError) {
            result.replaceArgumentList(buildArgumentListForErrorCall(originalArgumentList, allArgsMapping))
        } else {
            val newArgumentList = buildResolvedArgumentList(originalArgumentList, regularMapping)
            val symbol = subCandidate.symbol
            val functionIsInline =
                (symbol as? FirNamedFunctionSymbol)?.fir?.isInline == true || symbol.isArrayConstructorWithLambda
            for ([argument, parameter] in newArgumentList.mapping) {
                session.lookupTracker?.recordTypeResolveAsLookup(parameter.returnTypeRef, argument.source, context.file.source)
                val lambda = (argument.unwrapArgument() as? FirAnonymousFunctionExpression)?.anonymousFunction ?: continue
                lambda.transformInlineStatus(parameter, functionIsInline, session)
            }
            result.replaceArgumentList(newArgumentList)
        }
        val expectedArgumentsTypeMapping = subCandidate.createArgumentsMapping(forErrorReference = calleeReference.isError)

        result.transformArgumentList(expectedArgumentsTypeMapping)
        result.transformContextArguments(this, expectedArgumentsTypeMapping)

        result.updateExplicitContextArgumentsFromArgumentList(subCandidate)

        result.replaceConeTypeOrNull(resultType)
        session.lookupTracker?.recordTypeResolveAsLookup(resultType, functionCall.source, context.file.source)

        if (useArrayLiteralResolution()) {
            @OptIn(ArrayLiteralResolution::class)
            if (enableArrayOfCallTransformation) {
                return arrayOfCallTransformer.transformFunctionCall(result, session)
            }
        }

        result.addNonFatalDiagnostics(subCandidate)
        return result
    }

    private fun FirFunctionCall.updateExplicitContextArgumentsFromArgumentList(
        subCandidate: Candidate,
    ) {
        if (contextArguments.isEmpty()) return

        val explicitArgumentMappingEntries = (argumentList as? FirResolvedArgumentList)
            ?.mappingIncludingContextArguments?.filter { it.value.valueParameterKind == FirValueParameterKind.ContextParameter }
        if (explicitArgumentMappingEntries.isNullOrEmpty()) return

        val newContextArguments = contextArguments.toMutableList()
        val contextParameterToIndex: Map<FirValueParameterSymbol, Int> = buildMap {
            (subCandidate.symbol as? FirCallableSymbol)?.contextParameterSymbols?.withIndex()?.forEach { [index, parameter] ->
                put(parameter, index)
            }
        }

        explicitArgumentMappingEntries.forEach { [expression, parameter] ->
            if (parameter.valueParameterKind == FirValueParameterKind.ContextParameter) {
                newContextArguments[contextParameterToIndex.getValue(parameter.symbol)] = expression
            }
        }
        replaceContextArguments(newContextArguments)
    }

    private fun FirNamedReferenceWithCandidate.computeAllArguments(originalArgumentList: FirArgumentList): List<FirExpression> {
        return when {
            this.isError -> originalArgumentList.arguments
            else -> candidate.argumentMapping.keys.unwrapAtoms()
        }
    }

    /**
     * For Java constructors (both real and SAM ones) call with explicit type arguments, replace relevant values with non-flexible
     * counterparts.
     *
     * That hack is necessary because
     * at [org.jetbrains.kotlin.fir.resolve.calls.CreateFreshTypeVariableSubstitutorStage.getTypePreservingFlexibilityWrtTypeVariable]
     * we add flexible type constraints even for explicit type arguments.
     *
     * It's necessary because of lack of KT-59138 we need to preserve argument-lambda parameters flexible (see KT-67999), even for nullable
     * type argument.
     *
     * But at the same time, for constructors we'd like to see the invariant `typeOf<JavaClass<T>()> := JavaClass<T>`,
     * and not `JavaClass<T!>`.
     *
     * See K1 counterpart at [org.jetbrains.kotlin.resolve.calls.tower.NewAbstractResolvedCall.getSubstitutorWithoutFlexibleTypes].
     *
     * TODO: consider dropping this function once [LanguageFeature.DontMakeExplicitNullableJavaTypeArgumentsFlexible] is removed.
     * As a variant, we could consider applying similar transformation inside CreateFreshTypeVariableSubstitutorStage
     * together with changing constructor's return type.
     *
     * @return `null` for all other cases where [finalSubstitutor] should be used
     */
    private fun Candidate.prepareCustomReturnTypeSubstitutorForFunctionCall(): ConeSubstitutor? {
        if (typeArgumentMapping == TypeArgumentMapping.NoExplicitArguments) return null

        val symbol = symbol
        // We're only interested in Java constructors (both real and SAM ones)
        if (!symbol.isJavaConstructor() && !symbol.isSyntheticSamConstructor()) return null

        val baseSubstitutor = finalSubstitutor
        val overridingMap = mutableMapOf<TypeConstructorMarker, ConeKotlinType>()

        for ([index, freshVariable] in freshVariables.withIndex()) {
            val baseTypeArgument = baseSubstitutor.substituteOrNull(freshVariable.defaultType) ?: continue
            if (baseTypeArgument !is ConeFlexibleType) continue

            val typeArgument = typeArgumentMapping[index]
            if (typeArgument is FirPlaceholderProjection) continue
            val explicitArgument = typeArgument.toConeTypeProjection().type ?: continue

            overridingMap[freshVariable.typeConstructor] =
                baseTypeArgument.withNullabilityOf(explicitArgument, session.typeContext)
        }

        if (overridingMap.isEmpty()) return null

        return ChainedSubstitutor(
            createTypeSubstitutorByTypeConstructor(overridingMap, session.typeContext, approximateIntegerLiterals = false),
            baseSubstitutor,
        )
    }

    private fun FirBasedSymbol<*>.isJavaConstructor(): Boolean {
        if (this !is FirConstructorSymbol) return false

        return this.unwrapUseSiteSubstitutionOverrides().origin == FirDeclarationOrigin.Enhancement
    }

    private fun FirCall.transformArgumentList(
        expectedArgumentsTypeMapping: ExpectedArgumentType.ArgumentsMap?,
    ) {
        val mapping = (argumentList as? FirResolvedArgumentList)?.mapping

        class ArgumentTransformer : FirTransformer<Nothing?>() {
            override fun <E : FirElement> transformElement(element: E, data: Nothing?): E {
                // We want to handle only the most top-level "real" expressions
                // We only recursively transform named, spread, lambda argument and vararg expressions.
                if (element is FirWrappedArgumentExpression || element is FirVarargArgumentsExpression) {
                    @Suppress("UNCHECKED_CAST")
                    return element.transformChildren(this, null) as E
                }

                // Once we encounter the first "real" expression, we delegate to the outer transformer.
                var transformed: FirElement =
                    element.transformSingle(this@FirCallCompletionResultsWriterTransformer, expectedArgumentsTypeMapping)

                val key = (element as? FirAnonymousFunctionExpression)?.anonymousFunction ?: element
                expectedArgumentsTypeMapping?.argumentsWithFunctionKindConversion[key]?.let { functionKindConversion ->
                    check(transformed is FirExpression) { "Function kind conversion should be applied to expressions only" }

                    transformed = transformed.wrapInFunctionTypeConversionExpression(
                        expectedArgumentType = functionKindConversion.expectedType,
                        kind = functionKindConversion.toKind(),
                        newSourceKind = KtFakeSourceElementKind.FunctionTypeConversion,
                    )
                }

                // Finally, the result can be wrapped in a SAM conversion if necessary.
                expectedArgumentsTypeMapping?.samConversions?.get(key)?.let { samInfo ->
                    check(transformed is FirExpression) { "SAM conversion should be applied to expressions only" }

                    val samConversionExpression = transformed.wrapInFunctionTypeConversionExpression(
                        expectedArgumentType = samInfo.samType,
                        kind = FirFunctionConversionKind.Sam,
                        newSourceKind = KtFakeSourceElementKind.SamConversion,
                    )

                    transformed = samConversionExpression
                }

                expectedArgumentsTypeMapping?.numericClassConversions?.get(key)?.let { expectedType ->
                    check(transformed is FirExpression) { "Numeric class conversions conversion should be applied to expressions only" }
                    transformed = transformed.wrapIntoNumericClassConversionTo(expectedType)
                }

                @Suppress("UNCHECKED_CAST")
                return transformed as E
            }

            override fun transformNamedArgumentExpression(
                namedArgumentExpression: FirNamedArgumentExpression,
                data: Nothing?,
            ): FirStatement {
                val expression = transformElement(namedArgumentExpression.expression, data)
                val parameter = mapping?.get(namedArgumentExpression)
                return if (namedArgumentExpression.isSpread || parameter?.isVararg == true) {
                    buildSpreadArgumentExpression {
                        this.source = namedArgumentExpression.source
                        this.expression = expression
                        this.isNamed = true
                        this.isFakeSpread = !namedArgumentExpression.isSpread
                    }
                } else {
                    expression
                }
            }
        }

        argumentList.transformArguments(ArgumentTransformer(), null)
    }

    private fun FirExpression.wrapInFunctionTypeConversionExpression(
        expectedArgumentType: ConeKotlinType,
        kind: FirFunctionConversionKind,
        newSourceKind: KtFakeSourceElementKind,
    ): FirFunctionTypeConversionExpression {
        return buildFunctionTypeConversionExpression {
            expression = this@wrapInFunctionTypeConversionExpression
            coneTypeOrNull = expectedArgumentType.withNullabilityOfCanBeNull(resolvedType, session.typeContext)
                .let {
                    typeApproximator.approximateToSuperType(
                        it,
                        TypeApproximatorConfiguration.TypeArgumentApproximationAfterCompletionInK2
                    ) ?: it
                }
            this.kind = kind
            source = this@wrapInFunctionTypeConversionExpression.source?.fakeElement(newSourceKind)
        }
    }

    @ArrayLiteralResolution
    private fun transformAnnotationCallPreCollectionLiterals(
        annotationCall: FirAnnotationCall,
        calleeReference: FirNamedReferenceWithCandidate,
        subCandidate: Candidate
    ): FirAnnotationCall {
        val expectedArgumentsTypeMapping = subCandidate.createArgumentsMapping(forErrorReference = calleeReference.isError)
        val argumentMappingWithArrayOfCalls = withFirArrayOfCallTransformer {
            annotationCall.argumentList.transformArguments(this, expectedArgumentsTypeMapping)
            var index = 0
            subCandidate.argumentMapping.mapKeysTo(LinkedHashMap(subCandidate.argumentMapping.size)) {
                annotationCall.argumentList.arguments[index++]
            }
        }
        val allArgs = when {
            calleeReference.isError -> annotationCall.argumentList.arguments
            else -> argumentMappingWithArrayOfCalls.keys.toList()
        }
        val (regularMapping, allArgsMapping) = subCandidate.handleVarargsAndReturnResultingArgumentsMapping(
            allArgs,
            argumentMapping = argumentMappingWithArrayOfCalls
        )
        val newArgumentList = when {
            !calleeReference.isError -> buildResolvedArgumentList(annotationCall.argumentList, mapping = regularMapping)
            else -> buildArgumentListForErrorCall(annotationCall.argumentList, mapping = allArgsMapping)
        }
        annotationCall.replaceArgumentList(newArgumentList)

        annotationCall.transformArgumentList(expectedArgumentsTypeMapping = null)
        return annotationCall
    }

    override fun transformAnnotationCall(
        annotationCall: FirAnnotationCall,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val calleeReference = annotationCall.calleeReference as? FirNamedReferenceWithCandidate ?: return annotationCall
        annotationCall.replaceCalleeReference(calleeReference.toResolvedReference())
        val subCandidate = calleeReference.candidate

        if (useArrayLiteralResolution()) {
            @OptIn(ArrayLiteralResolution::class)
            return transformAnnotationCallPreCollectionLiterals(annotationCall, calleeReference, subCandidate)
        }

        val allArgs = calleeReference.computeAllArguments(annotationCall.argumentList)
        val (regularMapping, allArgsMapping) = subCandidate.handleVarargsAndReturnResultingArgumentsMapping(allArgs)
        val newArgumentList = when {
            !calleeReference.isError -> buildResolvedArgumentList(annotationCall.argumentList, mapping = regularMapping)
            else -> buildArgumentListForErrorCall(annotationCall.argumentList, mapping = allArgsMapping)
        }
        annotationCall.replaceArgumentList(newArgumentList)

        annotationCall.transformArgumentList(subCandidate.createArgumentsMapping(forErrorReference = calleeReference.isError))
        return annotationCall
    }

    override fun transformErrorAnnotationCall(errorAnnotationCall: FirErrorAnnotationCall, data: ExpectedArgumentType?): FirStatement {
        return transformAnnotationCall(errorAnnotationCall, data)
    }

    private data class ResultingArgumentsMapping(
        val regularMapping: LinkedHashMap<FirExpression, FirValueParameter>,
        val allArgsMapping: LinkedHashMap<FirExpression, FirValueParameter?>,
    )

    /**
     * The function does two things:
     * 1. Changes [Candidate.argumentMapping] if at least one vararg is presented.
     *    The new mapping wraps vararg arguments
     * 2. Returns mapping of **all** args to parameters. Since args can be missing in the [Candidate.argumentMapping],
     *    the returned collection may contain `null`s. Generally speaking, it should only happen only in some cases when
     *    `calleeReference.isError` is `true` (see function usages)
     */
    private fun Candidate.handleVarargsAndReturnResultingArgumentsMapping(
        argumentList: List<FirExpression>,
        argumentMapping: LinkedHashMap<FirExpression, FirValueParameter> = this.argumentMapping.unwrapAtoms(),
    ): ResultingArgumentsMapping {
        val varargParameter = argumentMapping.values.firstOrNull { it.isVararg }
        return if (varargParameter != null) {
            // Create a FirVarargArgumentExpression for the vararg arguments
            val varargParameterTypeRef = varargParameter.returnTypeRef
            val resolvedArrayType = varargParameterTypeRef.substitute(this)
            val argumentMappingWithAllArgs =
                remapArgumentsWithVararg(session, varargParameter, resolvedArrayType, argumentMapping, argumentList)
            ResultingArgumentsMapping(
                argumentMappingWithAllArgs.filterValuesNotNull(),
                argumentMappingWithAllArgs
            )
        } else {
            ResultingArgumentsMapping(
                argumentMapping,
                argumentList.associateWithTo(LinkedHashMap()) { argumentMapping[it] }
            )
        }
    }

    private fun <D : FirExpression> D.replaceTypeWithSubstituted(
        calleeReference: FirNamedReferenceWithCandidate,
        typeRef: FirResolvedTypeRef,
    ): D {
        val resultType = typeRef.coneType.substituteType(calleeReference.candidate)
        replaceConeTypeOrNull(resultType)
        session.lookupTracker?.recordTypeResolveAsLookup(resultType, source, context.file.source)
        return this
    }

    private fun ConeKotlinType.substituteType(
        candidate: Candidate,
        // Substitutor from type variables (not type parameters)
        substitutor: ConeSubstitutor = finalSubstitutor,
    ): ConeKotlinType {
        // Type parameters are replaced with type variables
        val initialType = candidate.substitutor.substituteOrSelf(this)
        // Type variables are replaced with final type arguments
        val substitutedType = finallySubstituteOrNull(initialType, substitutor) ?: initialType
        // Everything is approximated
        val finalType = typeApproximator.approximateToSuperType(
            type = substitutedType,
            TypeApproximatorConfiguration.IntermediateApproximationToSupertypeAfterCompletionInK2,
        ) ?: substitutedType

        // This is probably a temporary hack, but it seems necessary because elvis has that attribute and it may leak further like
        // fun <E> foo() = materializeNullable<E>() ?: materialize<E>() // `foo` return type unexpectedly gets inferred to @Exact E
        //
        // In FE1.0, it's not necessary since the annotation for elvis have some strange form (see org.jetbrains.kotlin.resolve.descriptorUtil.AnnotationsWithOnly)
        // that is not propagated further.
        return finalType.removeExactAttribute()
    }

    private fun ConeKotlinType.removeExactAttribute(): ConeKotlinType {
        if (attributes.contains(CompilerConeAttributes.Exact)) {
            return withAttributes(attributes.remove(CompilerConeAttributes.Exact))
        }

        return this
    }

    override fun transformSafeCallExpression(
        safeCallExpression: FirSafeCallExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        safeCallExpression.transformSelector(
            this,
            data?.getExpectedType(
                safeCallExpression
            )?.toExpectedType(data.argumentReplacements)
        )

        safeCallExpression.propagateTypeFromQualifiedAccessAfterNullCheck(session, context.file)

        return safeCallExpression
    }

    override fun transformCallableReferenceAccess(
        callableReferenceAccess: FirCallableReferenceAccess,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val calleeReference =
            callableReferenceAccess.calleeReference as? FirNamedReferenceWithCandidate ?: return callableReferenceAccess
        val subCandidate = calleeReference.candidate
        val typeArguments = computeTypeArguments(callableReferenceAccess, subCandidate)

        val initialType = calleeReference.candidate.substitutor.substituteOrSelf(callableReferenceAccess.resolvedType)
        val finalType = finallySubstituteOrSelf(initialType)

        (callableReferenceAccess.explicitReceiver?.unwrapSmartcastExpression() as? FirResolvedQualifier)?.apply {
            subCandidate.ifLhsResolvedToType { lhs, kind ->
                if (lhs.shouldBeConsideredType(kind)) {
                    replaceResolvedLhsTypeForCallableReferenceOrNull(lhs.type)
                }
            }

            markNotUsedAsExpressionIf(!isUsedAsExpressionReceiverIn(subCandidate))
        }

        callableReferenceAccess.replaceConeTypeOrNull(finalType)
        callableReferenceAccess.replaceTypeArguments(typeArguments)
        session.lookupTracker?.recordTypeResolveAsLookup(
            finalType,
            callableReferenceAccess.source ?: callableReferenceAccess.source,
            context.file.source
        )

        val resolvedReference = when (calleeReference) {
            is FirErrorReferenceWithCandidate -> calleeReference.toErrorReference(calleeReference.diagnostic)
            else -> buildResolvedCallableReference {
                source = calleeReference.source
                name = calleeReference.name
                resolvedSymbol = calleeReference.candidateSymbol
                inferredTypeArguments.addAll(computeTypeArgumentTypes(calleeReference.candidate))
                mappedArguments = subCandidate.callableReferenceAdaptation?.mappedArguments?.mapValues { [_, argument] ->
                    argument.map { it.expression }
                } ?: emptyMap()
            }
        }

        var dispatchReceiver = subCandidate.dispatchReceiverExpression()
        var extensionReceiver = subCandidate.chosenExtensionReceiverExpression()

        if (subCandidate.usedOuterCs) {
            val updaterForThisReferences = TypeUpdaterForPCLAAndDelegateReceivers()
            dispatchReceiver = dispatchReceiver?.transformSingle(updaterForThisReferences, null)
            extensionReceiver = extensionReceiver?.transformSingle(updaterForThisReferences, null)
        }

        return callableReferenceAccess.apply {
            replaceCalleeReference(resolvedReference)
            replaceDispatchReceiver(dispatchReceiver)
            replaceExtensionReceiver(extensionReceiver)
            replaceExplicitReceiverIfNecessary(dispatchReceiver, subCandidate)
            addNonFatalDiagnostics(subCandidate)
        }
    }

    override fun transformSmartCastExpression(smartCastExpression: FirSmartCastExpression, data: ExpectedArgumentType?): FirStatement {
        return smartCastExpression.transformOriginalExpression(this, data)
    }

    private inner class TypeUpdaterForPCLAAndDelegateReceivers : FirTransformer<Any?>() {
        override fun <E : FirElement> transformElement(element: E, data: Any?): E {
            return element
        }

        override fun transformThisReceiverExpression(thisReceiverExpression: FirThisReceiverExpression, data: Any?): FirStatement {
            return transformTypeRefForQualifiedAccess(thisReceiverExpression)
        }

        override fun transformQualifiedAccessExpression(
            qualifiedAccessExpression: FirQualifiedAccessExpression,
            data: Any?,
        ): FirStatement {
            return transformTypeRefForQualifiedAccess(qualifiedAccessExpression)
        }

        override fun transformPropertyAccessExpression(propertyAccessExpression: FirPropertyAccessExpression, data: Any?): FirStatement {
            return transformQualifiedAccessExpression(propertyAccessExpression, data)
        }

        private fun transformTypeRefForQualifiedAccess(qualifiedAccessExpression: FirQualifiedAccessExpression): FirQualifiedAccessExpression {
            val originalType = qualifiedAccessExpression.resolvedType
            val substitutedReceiverType = finallySubstituteOrNull(originalType) ?: return qualifiedAccessExpression
            qualifiedAccessExpression.replaceConeTypeOrNull(substitutedReceiverType)
            session.lookupTracker?.recordTypeResolveAsLookup(substitutedReceiverType, qualifiedAccessExpression.source, context.file.source)
            return qualifiedAccessExpression
        }
    }

    private fun FirTypeRef.substitute(candidate: Candidate): ConeKotlinType {
        return coneType.substitute(candidate)
    }

    private fun ConeKotlinType.substitute(candidate: Candidate): ConeKotlinType {
        return finallySubstituteOrSelf(candidate.substitutor.substituteOrSelf(this))
    }

    private fun Candidate.createArgumentsMapping(forErrorReference: Boolean): ExpectedArgumentType.ArgumentsMap? {
        val lambdasReturnType = postponedAtoms.filterIsInstance<ConeResolvedLambdaAtom>().associate {
            Pair(it.anonymousFunction, finallySubstituteOrSelf(substitutor.substituteOrSelf(it.returnType)))
        }

        val isIntegerOperator = symbol.isWrappedIntegerOperator()

        var samConversions: MutableMap<FirElement, FirSamResolver.SamConversionInfo>? = null
        var functionConversions: MutableMap<FirExpression, Candidate.FunctionConversionDescription>? = null
        var numericClassConversions: MutableMap<FirElement, ConeKotlinType>? = null
        val arguments = argumentMapping.flatMap { [atom, valueParameter] ->
            val argument = atom.expression
            val expectedType = when {
                isIntegerOperator -> ConeIntegerConstantOperatorTypeImpl(
                    isUnsigned = symbol.isWrappedIntegerOperatorForUnsignedType() && callInfo.name in binaryOperatorsWithSignedArgument,
                    isMarkedNullable = false
                )
                valueParameter.isVararg -> valueParameter.returnTypeRef.substitute(this).varargElementType()
                else -> valueParameter.returnTypeRef.substitute(this)
            }

            argument.unwrapAndFlattenArgument(flattenArrays = false).map {
                val element: FirElement = (it as? FirAnonymousFunctionExpression)?.anonymousFunction ?: it
                samConversionInfosOfArguments?.get(it)?.let { samInfo ->
                    if (samConversions == null) samConversions = mutableMapOf()
                    samConversions[element] = FirSamResolver.SamConversionInfo(
                        functionalType = samInfo.functionalType.substituteType(this),
                        samType = samInfo.samType.substituteType(this)
                    )
                }
                argumentsWithFunctionKindConversion?.get(it)?.let { conversionDescription ->
                    if (functionConversions == null) functionConversions = mutableMapOf()
                    functionConversions[it] = conversionDescription.copy(
                        expectedType = conversionDescription.expectedType.substituteType(this),
                    )
                }
                argumentsWithNumericClassConversion?.get(it)?.let { expectedType ->
                    if (numericClassConversions == null) numericClassConversions = mutableMapOf()
                    numericClassConversions[it] = expectedType
                }
                element to expectedType
            }
        }.toMap()

        val argumentReplacements = this@createArgumentsMapping.argumentReplacements

        if (lambdasReturnType.isEmpty() && arguments.isEmpty() && argumentReplacements.isNullOrEmpty()) return null
        return ExpectedArgumentType.ArgumentsMap(
            map = arguments,
            lambdasReturnTypes = lambdasReturnType,
            samConversions = samConversions ?: emptyMap(),
            argumentsWithFunctionKindConversion = functionConversions ?: emptyMap(),
            numericClassConversions = numericClassConversions ?: emptyMap(),
            forErrorReference = forErrorReference,
            argumentReplacements,
        )
    }

    override fun transformDelegatedConstructorCall(
        delegatedConstructorCall: FirDelegatedConstructorCall,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val calleeReference =
            delegatedConstructorCall.calleeReference as? FirNamedReferenceWithCandidate ?: return delegatedConstructorCall
        val subCandidate = calleeReference.candidate

        val originalArgumentList = delegatedConstructorCall.argumentList
        val allArgs = calleeReference.computeAllArguments(originalArgumentList)
        val (regularMapping, allArgsMapping) = subCandidate.handleVarargsAndReturnResultingArgumentsMapping(allArgs)
        if (calleeReference.isError) {
            delegatedConstructorCall.replaceArgumentList(buildArgumentListForErrorCall(originalArgumentList, allArgsMapping))
        } else {
            regularMapping.let {
                delegatedConstructorCall.replaceArgumentList(buildResolvedArgumentList(originalArgumentList, it))
            }
        }

        runPCLARelatedTasksForCandidate(subCandidate)

        val argumentsMapping = subCandidate.createArgumentsMapping(forErrorReference = calleeReference.isError)
        delegatedConstructorCall.transformArgumentList(argumentsMapping)

        return delegatedConstructorCall.apply {
            replaceCalleeReference(calleeReference.toResolvedReference())
        }
    }

    private fun computeTypeArguments(
        access: FirQualifiedAccessExpression,
        candidate: Candidate,
    ): List<FirTypeProjection> {
        val typeArguments = computeTypeArgumentTypes(candidate)
            .mapIndexed { index, type ->
                val argument = access.typeArguments.getOrNull(index)
                val sourceForTypeArgument = argument?.source
                    ?: access.calleeReference.source?.fakeElement(KtFakeSourceElementKind.ImplicitTypeArgument)
                when (argument) {
                    is FirTypeProjectionWithVariance -> {
                        val typeRef = argument.typeRef as FirResolvedTypeRef
                        buildTypeProjectionWithVariance {
                            source = sourceForTypeArgument
                            this.typeRef =
                                if (typeRef.coneType.fullyExpandedType() is ConeErrorType) typeRef else typeRef.withReplacedConeType(
                                    type
                                )
                            variance = argument.variance
                        }
                    }
                    is FirStarProjection -> {
                        buildStarProjection {
                            source = sourceForTypeArgument
                        }
                    }
                    else -> {
                        buildTypeProjectionWithVariance {
                            source = sourceForTypeArgument
                            typeRef = type.toFirResolvedTypeRef(sourceForTypeArgument)
                            variance = Variance.INVARIANT
                        }
                    }
                }
            }

        // We must ensure that all extra type arguments are preserved in the result, so that they can still be resolved later (e.g. for
        // navigation in the IDE).
        return if (typeArguments.size < access.typeArguments.size) {
            typeArguments + access.typeArguments.subList(typeArguments.size, access.typeArguments.size).map {
                if (it !is FirPlaceholderProjection) it
                else buildTypeProjectionWithVariance {
                    source = it.source
                    typeRef = buildErrorTypeRef {
                        source = it.source
                        diagnostic = ConeSimpleDiagnostic("Unmapped placeholder type argument")
                    }
                    variance = Variance.INVARIANT
                }
            }
        } else typeArguments
    }

    private fun computeTypeArgumentTypes(
        candidate: Candidate,
    ): List<ConeKotlinType> {
        val declaration = candidate.symbol.fir as? FirCallableDeclaration ?: return emptyList()

        return declaration.typeParameters.map {
            val typeParameter = ConeTypeParameterType(it.symbol.toLookupTag(), false)
            val substitution = candidate.substitutor.substituteOrSelf(typeParameter)
            finallySubstituteOrSelf(substitution).let { substitutedType ->
                typeApproximator.approximateToSuperType(
                    substitutedType, TypeApproximatorConfiguration.TypeArgumentApproximationAfterCompletionInK2,
                ) ?: substitutedType
            }
        }
    }

    override fun transformAnonymousFunctionExpression(
        anonymousFunctionExpression: FirAnonymousFunctionExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        return anonymousFunctionExpression.transformAnonymousFunction(this, data)
    }

    override fun transformAnonymousFunction(
        anonymousFunction: FirAnonymousFunction,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val returnExpressions =
            dataFlowAnalyzer
                .returnExpressionsOfAnonymousFunction(anonymousFunction)
                .replacePostponedAtomsInReturnExpressions(data)

        /*
         * If the resolved call contains some errors, we want to consider expected type only for calculation of
         *   the functional kind of the lambda, not for its parameter or return types
         *
         * Theoretically, there is nothing wrong in using the expected type all the times, but if the expected type contains error types,
         *   they will leak inside types of lambda, which will cause some diagnostics to be duplicated (like `CANNOT_INFER_PARAMETER_TYPE`)
         * Examples of affected tests:
         * - compiler/testData/diagnostics/tests/inference/crashWithNestedLambdasRedCode.kt
         * - compiler/testData/diagnostics/tests/inference/pcla/regresssions/exponentialErrorsInCSInitial.kt
         * - compiler/testData/diagnostics/tests/resolve/lambdaAgainstTypeVariableWithConstraintAfter.kt
         */
        val containingCallIsError = (data as? ExpectedArgumentType.ArgumentsMap)?.forErrorReference == true
        val initialExpectedType = data?.getExpectedType(anonymousFunction)?.let { expectedArgumentType ->
            // From the argument mapping, the expected type of this anonymous function would be:
            when {
                // a built-in functional type, no-brainer
                expectedArgumentType.isSomeFunctionType(session) -> expectedArgumentType.lowerBoundIfFlexible()
                // fun interface (a.k.a. SAM), then unwrap it and build a functional type from that interface function
                else -> {
                    val samInfo = (data as? ExpectedArgumentType.ArgumentsMap)?.samConversions?.get(anonymousFunction)
                        ?: samResolver.getSamInfoForPossibleSamType(expectedArgumentType)
                    samInfo?.functionalType?.lowerBoundIfFlexible()
                }
            }
        }
        val expectedType = initialExpectedType?.takeUnless { containingCallIsError }
        var needUpdateLambdaType = anonymousFunction.typeRef is FirImplicitTypeRef

        val receiverParameter = anonymousFunction.receiverParameter
        val initialReceiverType = receiverParameter?.typeRef?.coneTypeSafe<ConeKotlinType>()
        val resultReceiverType = initialReceiverType?.let { finallySubstituteOrNull(it) }
        if (resultReceiverType != null) {
            receiverParameter.replaceTypeRef(
                receiverParameter.typeRef.resolvedTypeFromPrototype(
                    resultReceiverType,
                    (receiverParameter.source ?: anonymousFunction.source)?.fakeElement(KtFakeSourceElementKind.LambdaReceiver)
                )
            )
            needUpdateLambdaType = true
        }

        val initialReturnType = anonymousFunction.returnTypeRef.coneTypeSafe<ConeKotlinType>()
        val expectedReturnType = initialReturnType?.let { finallySubstituteOrSelf(it) }
            ?: runIf(returnExpressions.any { it.expression.source?.kind is KtFakeSourceElementKind.ImplicitUnit.Return })
            { session.builtinTypes.unitType.coneType }
            ?: (expectedType as? ConeClassLikeType)?.returnType(session) as? ConeClassLikeType
            ?: runUnless(containingCallIsError) { (data as? ExpectedArgumentType.ArgumentsMap)?.lambdasReturnTypes?.get(anonymousFunction) }

        val newData = expectedReturnType?.toExpectedType(data?.argumentReplacements)
        for ((expression, _ = isExplicit) in returnExpressions) {
            expression.transformSingle(this, newData)
        }

        // TODO: Avoid recursive transformation of statements again (KT-76677)
        // The only thing that seems necessary is writing the resulting type of the block
        // from already analyzed statements.
        // On the other hand, what does "resulting type of a block" means and why it's obtained from the last statement-only
        // is a different question.
        // Currently, it only seems to be heavily used by org.jetbrains.kotlin.fir.resolve.ResolveUtilsKt.addReturnToLastStatementIfNeeded
        // below when checking the `isNothing` case.
        anonymousFunction.body?.let { transformBlock(it, newData) }

        val resultReturnType = anonymousFunction.computeReturnType(
            session,
            expectedReturnType,
            isPassedAsFunctionArgument = true,
            returnExpressions,
        )

        if (initialReturnType != resultReturnType) {
            val fakeSource = anonymousFunction.source?.fakeElement(KtFakeSourceElementKind.ImplicitFunctionReturnType)
            anonymousFunction.replaceReturnTypeRef(anonymousFunction.returnTypeRef.resolvedTypeFromPrototype(resultReturnType, fakeSource))
            session.lookupTracker?.recordTypeResolveAsLookup(anonymousFunction.returnTypeRef, anonymousFunction.source, context.file.source)
            needUpdateLambdaType = true
        }

        if (needUpdateLambdaType) {
            // When we get the FunctionTypeKind, we have to check the deserialized ConeType first because it checks both
            // class ID and annotations. On the other hand, `functionTypeKind()` checks only class ID.
            val kind = initialExpectedType?.functionTypeKindForDeserializedConeType()
                ?: initialExpectedType?.functionTypeKind(session)
                ?: anonymousFunction.typeRef.coneTypeSafe<ConeClassLikeType>()?.functionTypeKind(session)
            anonymousFunction.replaceTypeRef(anonymousFunction.constructFunctionTypeRef(session, kind))
            session.lookupTracker?.recordTypeResolveAsLookup(anonymousFunction.typeRef, anonymousFunction.source, context.file.source)
        }
        // Have to delay this until the type is written to avoid adding a return if the type is Unit.
        anonymousFunction.addReturnToLastStatementIfNeeded(session)
        return anonymousFunction
    }

    /**
     * Some postponed atoms when may require replacing one FIR nodes with another one.
     * For example, after context-sensitive resolution, FirPropertyAccessExpression may turn into FirResolvedQualifier.
     *
     * So, we need to replace them both inside FirAnonymousFunctionReturnExpressionInfo, but also transform
     * the parent node (return-expression or block for last statement in lambda).
     */
    private fun Collection<FirAnonymousFunctionReturnExpressionInfo>.replacePostponedAtomsInReturnExpressions(
        data: ExpectedArgumentType?,
    ): Collection<FirAnonymousFunctionReturnExpressionInfo> {

        val replacements = data?.argumentReplacements ?: return this

        return map { returnInfo ->
            val replacement = replacements[returnInfo.expression] ?: return@map returnInfo

            class ReturnExpressionReplacer : FirTransformer<Nothing?>() {
                override fun <E : FirElement> transformElement(element: E, data: Nothing?): E {
                    @Suppress("UNCHECKED_CAST")
                    return when {
                        element === returnInfo.expression -> {
                            handleArgumentReplacementInCfg(returnInfo.expression, replacement)
                            replacement as E
                        }
                        else -> element
                    }
                }

                override fun transformReturnExpression(
                    returnExpression: FirReturnExpression,
                    data: Nothing?,
                ): FirStatement {
                    return returnExpression.transformResult(this, data)
                }

                override fun transformBlock(
                    block: FirBlock,
                    data: Nothing?,
                ): FirStatement {
                    return block.transformStatementsIndexed(this) { index ->
                        // Transform only the last statement
                        if (index == block.statements.lastIndex)
                            TransformData.Data(null)
                        else
                            TransformData.Nothing
                    }
                }
            }

            returnInfo.copy(
                expression = replacement,
                containingStatement =
                    returnInfo.containingStatement.transformSingle(ReturnExpressionReplacer(), null),
            )
        }
    }

    private fun ConeKotlinType.functionTypeKindForDeserializedConeType(): FunctionTypeKind? {
        val coneClassLikeType = this.lowerBoundIfFlexible() as? ConeClassLikeType ?: return null
        val classId = coneClassLikeType.classId
        return session.functionTypeService.extractSingleExtensionKindForDeserializedConeType(classId, coneClassLikeType.customAnnotations)
    }

    override fun transformReturnExpression(
        returnExpression: FirReturnExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val labeledElement = returnExpression.target.labeledElement
        if (labeledElement is FirAnonymousFunction) {
            return returnExpression
        }

        val newData =
            labeledElement.returnTypeRef.coneTypeSafe<ConeKotlinType>()?.toExpectedType(data?.argumentReplacements)
        return super.transformReturnExpression(returnExpression, newData)
    }

    override fun transformBlock(block: FirBlock, data: ExpectedArgumentType?): FirStatement {
        transformElement(block, data)
        if (!block.isUnitCoerced) {
            block.writeResultType(session)
        }
        return block
    }

    // Transformations for synthetic calls generated by FirSyntheticCallGenerator

    override fun transformWhenExpression(
        whenExpression: FirWhenExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        return transformSyntheticCallWithDataFlowTypeRefining(
            whenExpression, data
        ) {
            when {
                isProperlyExhaustive -> branches.map { it.result.resultType }
                else -> null
            }
        }.apply {
            replaceReturnTypeIfNotExhaustive(session)
        }
    }

    override fun transformTryExpression(
        tryExpression: FirTryExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        return transformSyntheticCallWithDataFlowTypeRefining(
            tryExpression, data
        ) {
            buildList {
                add(tryBlock.resultType)
                catches.mapTo(this) { it.block.resultType }
            }
        }
    }

    override fun transformCheckNotNullCall(
        checkNotNullCall: FirCheckNotNullCall,
        data: ExpectedArgumentType?,
    ): FirStatement {
        return transformSyntheticCallWithDataFlowTypeRefining(
            checkNotNullCall,
            data
        ) {
            listOf(argumentList.arguments[0].resultType.makeConeTypeDefinitelyNotNullOrNotNull(session.typeContext))
        }
    }

    /**
     * Transforms synthetic call as usual plus adding RefinedTypeForDataFlowTypeAttribute if branches have more precise types
     * than the inferred expression type.
     *
     * It might happen because we add equality constraint with the expected type to preserve K1 semantics.
     * See [org.jetbrains.kotlin.fir.resolve.inference.FirCallCompleter.isSyntheticFunctionCallThatShouldUseEqualityConstraint]
     */
    private inline fun <reified D> transformSyntheticCallWithDataFlowTypeRefining(
        syntheticCall: D,
        data: ExpectedArgumentType?,
        computeBranchTypes: D.() -> List<ConeKotlinType>?,
    ): D where D : FirResolvable, D : FirExpression {
        // Having this variable before `transformSyntheticCall` is crucial because after there would be no candidate left
        val wasExpectedTypeAddedAsEqualityForSyntheticCall = syntheticCall.wasExpectedTypeAddedAsEqualityForSyntheticCall()
        return transformSyntheticCall(syntheticCall, data).apply {
            if (wasExpectedTypeAddedAsEqualityForSyntheticCall &&
                LanguageFeature.EqualityConstraintForOperatorsUnderAssignments.isEnabled()
            ) {
                computeBranchTypes()?.let { branchTypes -> addRefinedTypeForDataFlow(branchTypes) }
            }
        }
    }

    private fun FirResolvable.wasExpectedTypeAddedAsEqualityForSyntheticCall(): Boolean =
        candidate()?.wasExpectedTypeAddedAsEqualityForSyntheticCall == true

    /**
     * Adds RefinedTypeForDataFlowTypeAttribute if CST of the branch types differs from the current type.
     */
    private fun FirExpression.addRefinedTypeForDataFlow(branchTypes: List<ConeKotlinType>): Unit = context(session.typeContext) {
        val currentType = resultType
        if (currentType.isUnitOrFlexibleUnit) return
        if (branchTypes.any { type -> type.contains { it.isError() } }) return

        val refinedTypeForDataFlow = NewCommonSuperTypeCalculator.commonSuperType(branchTypes) as ConeKotlinType

        if (!refinedTypeForDataFlow.isUnitOrFlexibleUnit &&
            currentType != refinedTypeForDataFlow &&
            // the refined type doesn't contradict the expression type
            AbstractTypeChecker.isSubtypeOf(session.typeContext, refinedTypeForDataFlow, currentType)
        ) {
            resultType = currentType.withAttributes(
                currentType.attributes.add(RefinedTypeForDataFlowTypeAttribute(refinedTypeForDataFlow))
            )
        }
    }

    override fun transformElvisExpression(
        elvisExpression: FirElvisExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        // We don't call transformSyntheticCallWithDataFlowTypeRefining for elvis because currently they're being
        // treated very specially at FirControlFlowStatementsResolveTransformer.transformElvisExpression
        return transformSyntheticCall(elvisExpression, data)
    }

    override fun transformEqualityOperatorCall(
        equalityOperatorCall: FirEqualityOperatorCall,
        data: ExpectedArgumentType?,
    ): FirStatement {
        return transformSyntheticCall(equalityOperatorCall, data)
    }

    private inline fun <reified D> transformSyntheticCall(
        syntheticCall: D,
        data: ExpectedArgumentType?,
    ): D where D : FirResolvable, D : FirExpression {
        val calleeReference = syntheticCall.calleeReference as? FirNamedReferenceWithCandidate
        val declaration = calleeReference?.candidate?.symbol?.fir as? FirNamedFunction

        if (calleeReference == null || declaration == null) {
            transformSyntheticCallChildren(syntheticCall, data)
            return syntheticCall
        }

        val typeRef = typeCalculator.tryCalculateReturnType(declaration)
        syntheticCall.replaceTypeWithSubstituted(calleeReference, typeRef)
        transformSyntheticCallChildren(syntheticCall, data)

        runPCLARelatedTasksForCandidate(calleeReference.candidate)

        val resolvedCalleeReference = calleeReference.toResolvedReference()

        // If we have a conflict between the expected type and the inferred type, we would like to set the inferred type on the expression,
        // so that we report INITIALIZER_TYPE_MISMATCH/RETURN_TYPE_MISMATCH.
        // This is required so that the IDE provides the correct quick fixes.
        if (calleeReference.symbol?.let { it is FirCallableSymbol && (it.callableId == SyntheticCallableId.WHEN || it.callableId == SyntheticCallableId.TRY) } == true &&
            syntheticCall.resultType !is ConeErrorType &&
            resolvedCalleeReference is FirResolvedErrorReference
        ) {
            val diagnostic = resolvedCalleeReference.diagnostic
            if (diagnostic is ConeConstraintSystemHasContradiction) {
                val candidate = diagnostic.candidate as Candidate
                val argumentTypes = candidate.argumentMapping.keys.unwrapResolvedTypes()
                val newSyntheticCallType = session.typeContext.commonSuperTypeOrNull(argumentTypes)
                if (newSyntheticCallType != null && !newSyntheticCallType.hasError()) {
                    syntheticCall.replaceConeTypeOrNull(newSyntheticCallType)
                }
            }
        }

        syntheticCall.replaceCalleeReference(resolvedCalleeReference)

        return syntheticCall
    }

    private inline fun <reified D> transformSyntheticCallChildren(
        syntheticCall: D,
        data: ExpectedArgumentType?,
    ) where D : FirResolvable, D : FirExpression {
        val newExpectedType = data?.getExpectedType(syntheticCall) ?: syntheticCall.resolvedType
        val newData = newExpectedType.toExpectedType(syntheticCall.candidate()?.argumentReplacements)

        if (syntheticCall is FirTryExpression) {
            syntheticCall.transformCalleeReference(this, newData)
            syntheticCall.transformTryBlock(this, newData)
            syntheticCall.transformCatches(this, newData)
            return
        }

        syntheticCall.transformChildren(
            this,
            data = newData
        )
    }

    override fun transformLiteralExpression(
        literalExpression: FirLiteralExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val expectedType = data?.getExpectedType(literalExpression)
        if (expectedType is ConeIntegerConstantOperatorType) {
            return literalExpression
        }
        return literalExpression.transformSingle(integerOperatorApproximator, expectedType)
    }

    override fun transformIntegerLiteralOperatorCall(
        integerLiteralOperatorCall: FirIntegerLiteralOperatorCall,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val expectedType = data?.getExpectedType(integerLiteralOperatorCall)
        if (expectedType is ConeIntegerConstantOperatorType) {
            return integerLiteralOperatorCall
        }
        return integerLiteralOperatorCall.transformSingle(integerOperatorApproximator, expectedType)
    }

    override fun transformVarargArgumentsExpression(
        varargArgumentsExpression: FirVarargArgumentsExpression,
        data: ExpectedArgumentType?,
    ): FirStatement {
        val expectedType = data?.getExpectedType(varargArgumentsExpression)
            ?.let { ExpectedArgumentType.ExpectedType(it, data.argumentReplacements) }
        varargArgumentsExpression.transformChildren(this, expectedType)
        return varargArgumentsExpression
    }

    // TODO: report warning with a checker and return true here only in case of errors, KT-59676
    private fun FirNamedReferenceWithCandidate.hasAdditionalResolutionErrors(): Boolean =
        candidate.errors.any { it is InferredEmptyIntersection }

    private fun FirNamedReferenceWithCandidate.toResolvedReference(): FirNamedReference {
        val errorDiagnostic = when {
            this is FirErrorReferenceWithCandidate -> this.diagnostic
            @OptIn(ApplicabilityDetail::class)
            !candidate.lowestApplicability.isSuccess -> ConeInapplicableCandidateError(candidate.lowestApplicability, candidate)
            !candidate.isSuccessful -> {
                require(candidate.system.hasContradiction) {
                    "Candidate is not successful, but system has no contradiction"
                }

                ConeConstraintSystemHasContradiction(candidate)
            }

            // NB: these additional errors might not lead to marking candidate unsuccessful because it may be a warning in FE 1.0
            // We consider those warnings as errors in FIR
            hasAdditionalResolutionErrors() -> ConeConstraintSystemHasContradiction(candidate)
            else -> null
        }

        return when (errorDiagnostic) {
            null -> when {
                candidate.isExplicitBackingFieldAccess -> buildExplicitBackingFieldReference(source, name, candidate)
                else -> buildResolvedNamedReference {
                    source = this@toResolvedReference.source
                    name = this@toResolvedReference.name
                    resolvedSymbol = this@toResolvedReference.candidateSymbol
                }
            }

            else -> toErrorReference(errorDiagnostic)
        }
    }

    override fun <E : FirElement> transformElement(
        element: E,
        data: ExpectedArgumentType?,
    ): E {
        // FirCallCompletionResultsWriterTransformer is expected to transform only a call and its expression arguments.
        // Though one of the arguments might be a lambda with arbitrary declarations inside, for a non-PCLA case all of them should be
        // processed in IndependentMode and fully completed.
        // In the case of PCLA, we use a dedicated FirTypeVariablesAfterPCLATransformer for adapting all the type variable usages inside the
        // lambda.
        //
        // This `if` is not only a fast-path avoiding unnecessary tree traversal, but also semantically necessary to avoid
        // traversal of some nodes that are not fully ready yet.
        // The main case currently is a delegated _var_ property inside PCLA, for which deliberately not resolve its setter until the
        // completion ends
        // (see usages of `isImplicitTypedProperty` at FirDeclarationsResolveTransformer.transformPropertyAccessorsWithDelegate).
        if (element is FirDeclaration) return element
        return super.transformElement(element, data)
    }
}

sealed class ExpectedArgumentType(
    val argumentReplacements: Map<FirElement, FirExpression>?,
) {
    class ArgumentsMap(
        val map: Map<FirElement, ConeKotlinType>,
        val lambdasReturnTypes: Map<FirAnonymousFunction, ConeKotlinType>,
        val samConversions: Map<FirElement, FirSamResolver.SamConversionInfo>,
        val argumentsWithFunctionKindConversion: Map<FirExpression, Candidate.FunctionConversionDescription>,
        val numericClassConversions: Map<FirElement, ConeKotlinType>,
        val forErrorReference: Boolean,
        argumentReplacements: Map<FirElement, FirExpression>?,
    ) : ExpectedArgumentType(argumentReplacements)

    class ExpectedType(
        val type: ConeKotlinType,
        argumentReplacements: Map<FirElement, FirExpression>?,
    ) : ExpectedArgumentType(argumentReplacements)
}

private fun ExpectedArgumentType.getExpectedType(argument: FirElement): ConeKotlinType? = when (this) {
    is ExpectedArgumentType.ArgumentsMap -> map[argument]
    is ExpectedArgumentType.ExpectedType -> type
}

fun ConeKotlinType.toExpectedType(
    argumentReplacements: Map<FirElement, FirExpression>?,
): ExpectedArgumentType = ExpectedArgumentType.ExpectedType(this, argumentReplacements)

internal fun Candidate.doesResolutionResultOverrideOtherToPreserveCompatibility(): Boolean =
    ResolutionResultOverridesOtherToPreserveCompatibility in diagnostics

/**
 * If the [LanguageFeature.CompanionBlocks] is enabled, we allow `JustSimpleQuailifer::staticMember` instead of
 * `QualifierWithTypeArguments<...>::staticMember`. HOWEVER, in case the static receiver has explicit type arguments,
 * we still have to pretend it is a type (because we need to report errors on incorrect types).
 */
context(_: SessionHolder)
private fun CallableReferenceLhsAsType.shouldBeConsideredType(kind: CallableReferenceWithTypeLhsKind): Boolean {
    return !isProperStaticReceiver
            || kind == CallableReferenceWithTypeLhsKind.FOR_CLASS_MEMBER
            || LanguageFeature.CompanionBlocks.isDisabled()
}

context(_: SessionHolder)
private fun CallableReferenceLhsAsType.shouldReportInvalidStaticReceiver(kind: CallableReferenceWithTypeLhsKind): Boolean {
    if (kind == CallableReferenceWithTypeLhsKind.FOR_CLASS_MEMBER) return false
    return hasExplicitTypeArguments && LanguageFeature.CompanionBlocks.isEnabled() || hasNullableMark
}

context(_: SessionHolder)
internal fun FirQualifiedAccessExpression.addNonFatalDiagnostics(candidate: Candidate) {
    val newNonFatalDiagnostics = mutableListOf<ConeDiagnostic>()
    candidate.ifLhsResolvedToType { lhs, kind ->
        if (lhs.diagnostic == null) {
            if (lhs.shouldReportInvalidStaticReceiver(kind)) {
                newNonFatalDiagnostics.add(
                    ConeInvalidStaticReceiverInCallableReference(
                        forObject = kind == CallableReferenceWithTypeLhsKind.FOR_OBJECT_MEMBER,
                        dueToNullableMark = !lhs.hasExplicitTypeArguments,
                    )
                )
            }
        } else if (lhs.shouldBeConsideredType(kind)) {
            newNonFatalDiagnostics.add(lhs.diagnostic)
        }
    }

    if (candidate.doesResolutionResultOverrideOtherToPreserveCompatibility()) {
        newNonFatalDiagnostics += ConeResolutionResultOverridesOtherToPreserveCompatibility
    }

    for (diagnostic in candidate.diagnostics) {
        if (diagnostic is CallToDeprecatedOverrideOfHidden) {
            newNonFatalDiagnostics += ConeCallToDeprecatedOverrideOfHidden
        }
    }

    appendNonFatalDiagnostics(newNonFatalDiagnostics)
}

fun FirQualifiedAccessExpression.appendNonFatalDiagnostics(newDiagnostics: List<ConeDiagnostic>) {
    if (newDiagnostics.isNotEmpty()) {
        replaceNonFatalDiagnostics(nonFatalDiagnostics + newDiagnostics)
    }
}

fun FirQualifiedAccessExpression.appendNonFatalDiagnostics(vararg newDiagnostics: ConeDiagnostic) {
    if (newDiagnostics.isNotEmpty()) {
        replaceNonFatalDiagnostics(nonFatalDiagnostics + newDiagnostics)
    }
}

fun FirResolvedQualifier.appendNonFatalDiagnostics(vararg newDiagnostics: ConeDiagnostic) {
    if (newDiagnostics.isNotEmpty()) {
        replaceNonFatalDiagnostics(nonFatalDiagnostics + newDiagnostics)
    }
}

private enum class CallableReferenceWithTypeLhsKind {
    FOR_STATIC, FOR_CLASS_MEMBER, FOR_OBJECT_MEMBER
}

private inline fun Candidate.ifLhsResolvedToType(block: (CallableReferenceLhsAsType, CallableReferenceWithTypeLhsKind) -> Unit) {
    val callableReferenceInfo = callInfo as? CallableReferenceInfo ?: return
    val lhsAsType = callableReferenceInfo.lhsAsType ?: return

    val kind = when {
        callableReferenceInfo.explicitReceiver is FirExpressionStub -> CallableReferenceWithTypeLhsKind.FOR_CLASS_MEMBER
        // fallback to FOR_CLASS_MEMBER when unresolved
        symbol is FirErrorFunctionSymbol -> CallableReferenceWithTypeLhsKind.FOR_CLASS_MEMBER
        (symbol as? FirCallableSymbol<*>)?.isStatic == true -> CallableReferenceWithTypeLhsKind.FOR_STATIC
        // inner class constructor may be called on the object / companion object child
        (symbol as? FirCallableSymbol<*>)?.isInner == true -> CallableReferenceWithTypeLhsKind.FOR_OBJECT_MEMBER
        symbol is FirConstructorSymbol -> CallableReferenceWithTypeLhsKind.FOR_STATIC
        symbol.isSyntheticSamConstructor() -> CallableReferenceWithTypeLhsKind.FOR_STATIC
        else -> CallableReferenceWithTypeLhsKind.FOR_OBJECT_MEMBER
    }
    block(lhsAsType, kind)
}

private fun <K, V : Any> LinkedHashMap<out K, out V?>.filterValuesNotNull(): LinkedHashMap<K, V> {
    val result = LinkedHashMap<K, V>()
    for ([key, value] in this) {
        if (value != null) {
            result[key] = value
        }
    }
    return result
}

fun <V> LinkedHashMap<ConeResolutionAtom, V>.unwrapAtoms(): LinkedHashMap<FirExpression, V> {
    return mapKeysToLinkedMap { it.expression }
}

inline fun <K1, K2, V> LinkedHashMap<K1, V>.mapKeysToLinkedMap(transform: (K1) -> K2): LinkedHashMap<K2, V> {
    return mapKeysTo(LinkedHashMap()) { transform(it.key) }
}

private fun Collection<ConeResolutionAtom>.unwrapAtoms(): List<FirExpression> {
    return map { it.expression }
}

private fun Collection<ConeResolutionAtom>.unwrapResolvedTypes(): List<ConeKotlinType> {
    fun ConeResolutionAtom.unwrapExpression(): FirExpression =
        when (this) {
            is ConeCollectionLiteralAtom -> subAtom?.unwrapExpression() ?: expression
            is ConeResolutionAtomWithPostponedChild -> subAtom?.unwrapExpression() ?: expression
            else -> expression
        }

    return map { it.unwrapExpression().resolvedType }
}
