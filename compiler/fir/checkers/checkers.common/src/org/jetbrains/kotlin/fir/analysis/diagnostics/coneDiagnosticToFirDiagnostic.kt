/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.diagnostics

import org.jetbrains.kotlin.*
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.diagnostics.*
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.analysis.checkers.projectionKindAsString
import org.jetbrains.kotlin.fir.analysis.checkers.type.FirDynamicUnsupportedChecker
import org.jetbrains.kotlin.fir.builder.FirSyntaxErrors
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.declarations.constructors
import org.jetbrains.kotlin.fir.declarations.fullyExpandedClass
import org.jetbrains.kotlin.fir.declarations.isDeprecationLevelHidden
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.diagnostics.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.resolve.calls.*
import org.jetbrains.kotlin.fir.resolve.diagnostics.*
import org.jetbrains.kotlin.fir.resolve.inference.AnonymousFunctionBasedMultiLambdaBuilderInferenceRestriction
import org.jetbrains.kotlin.fir.resolve.inference.ConeTypeParameterBasedTypeVariable
import org.jetbrains.kotlin.fir.resolve.inference.model.ConeArgumentConstraintPosition
import org.jetbrains.kotlin.fir.resolve.inference.model.ConeExpectedTypeConstraintPosition
import org.jetbrains.kotlin.fir.resolve.inference.model.ConeLambdaArgumentConstraintPosition
import org.jetbrains.kotlin.fir.resolve.inference.model.ConeReceiverConstraintPosition
import org.jetbrains.kotlin.fir.resolve.isSyntheticSamConstructor
import org.jetbrains.kotlin.fir.resolve.substitution.asCone
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.asCone
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.syntax.parseTreeKind
import org.jetbrains.kotlin.fir.syntax.syntaxService
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.resolve.calls.inference.model.*
import org.jetbrains.kotlin.resolve.calls.tower.ApplicabilityDetail
import org.jetbrains.kotlin.resolve.calls.tower.CandidateApplicability
import org.jetbrains.kotlin.resolve.calls.tower.isSuccess
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.getChild
import org.jetbrains.kotlin.types.EmptyIntersectionTypeKind
import org.jetbrains.kotlin.types.model.K2Only
import org.jetbrains.kotlin.util.ArrayLiteralResolution
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

fun FirBasedSymbol<*>.toInvisibleReferenceDiagnostic(source: KtSourceElement?, session: FirSession): KtDiagnostic? =
    when (val symbol = this) {
        is FirCallableSymbol<*> -> FirErrors.INVISIBLE_REFERENCE.createOn(
            source,
            symbol,
            symbol.visibility,
            symbol.callableId?.classId,
            session
        )
        is FirClassLikeSymbol<*> -> FirErrors.INVISIBLE_REFERENCE.createOn(
            source,
            symbol,
            symbol.visibility,
            symbol.classId.outerClassId,
            session
        )
        else -> shouldNotBeCalled("Unexpected receiver $javaClass")
    }

fun ConeDiagnostic.toFirDiagnostics(
    session: FirSession,
    source: KtSourceElement?,
    callOrAssignmentSource: KtSourceElement?,
    valueParameter: FirValueParameter? = null,
    forNoneApplicable: Boolean = false,
): List<KtDiagnostic> {
    return when (this) {
        is ConeInapplicableCandidateError -> mapInapplicableCandidateError(session, source, callOrAssignmentSource)
        is ConeConstraintSystemHasContradiction -> mapSystemHasContradictionError(session, source, callOrAssignmentSource)
        is ConeAmbiguityError -> mapConeAmbiguityError(source, callOrAssignmentSource, session)
        is ConeFunctionCallExpectedError -> mapFunctionCallExpected(source, session, callOrAssignmentSource)
        else -> listOfNotNull(mapOtherDiagnostic(source, valueParameter, callOrAssignmentSource, session, forNoneApplicable))
    }
}

private fun ConeFunctionCallExpectedError.mapFunctionCallExpected(
    source: KtSourceElement?,
    session: FirSession,
    callOrAssignmentSource: KtSourceElement?,
): List<KtDiagnostic> {
    val result = mutableListOf<KtDiagnostic>()

    result.addIfNotNull(
        FirErrors.FUNCTION_CALL_EXPECTED.createOn(
            source,
            name.asString(),
            hasValueParameters,
            session
        )
    )

    originalDiagnostic?.toFirDiagnostics(session, source, callOrAssignmentSource)?.let(result::addAll)

    return result
}

private fun ConeInapplicableCandidateError.mapInapplicableCandidateError(
    session: FirSession,
    source: KtSourceElement?,
    qualifiedAccessSource: KtSourceElement?,
): List<KtDiagnostic> {
    val typeContext = session.typeContext
    val genericDiagnostic = FirErrors.INAPPLICABLE_CANDIDATE.createOn(source, candidate.symbol, session)
    val diagnostics = mutableSetOf<KtDiagnostic>()

    for (rootCause in candidate.diagnostics.filter { !it.isSuccess }) {
        diagnostics += when (rootCause) {
            is VarargArgumentOutsideParentheses -> FirErrors.VARARG_OUTSIDE_PARENTHESES.createOn(
                rootCause.argument.source ?: qualifiedAccessSource,
                session
            )

            is NamedArgumentNotAllowed -> FirErrors.NAMED_ARGUMENTS_NOT_ALLOWED.createOn(
                rootCause.argument.source,
                rootCause.forbiddenNamedArgumentsTarget,
                session
            )

            is MixingNamedAndPositionArguments -> FirErrors.MIXING_NAMED_AND_POSITIONAL_ARGUMENTS.createOn(
                rootCause.argument.source,
                session,
            )

            is ArgumentTypeMismatch -> {
                if (!candidate.usedOuterCs && rootCause.systemHadContradiction) continue
                diagnostics += argumentTypeMismatch(
                    source = rootCause.argument.source ?: source,
                    expectedType = rootCause.expectedType.substituteTypeVariableTypes(
                        candidate,
                        typeContext,
                    ),
                    // For lambda expressions, use their resolved type because `rootCause.actualType` can contain unresolved types
                    actualType = if (rootCause.argument is FirAnonymousFunctionExpression && !rootCause.argument.resolvedType.hasError()) {
                        rootCause.argument.resolvedType
                    } else {
                        rootCause.actualType.substituteTypeVariableTypes(
                            candidate,
                            typeContext,
                        )
                    },
                    isMismatchDueToNullability = rootCause.isMismatchDueToNullability,
                    parameter = candidate.argumentMapping.entries.find { it.key.expression.unwrapArgument() == rootCause.argument }?.value?.symbol,
                    candidate = candidate,
                    rootCause.anonymousFunctionIfReturnExpression,
                    argument = rootCause.argument,
                    session,
                )
                continue
            }

            is UnitReturnTypeLambdaContradictsExpectedType -> {
                FirErrors.ARGUMENT_TYPE_MISMATCH.createOn(
                    rootCause.sourceForFunctionExpression ?: rootCause.lambda.source ?: source,
                    rootCause.lambda.typeRef.coneType.substituteTypeVariableTypes(
                        candidate,
                        typeContext,
                    ),
                    rootCause.wholeLambdaExpectedType.substituteTypeVariableTypes(
                        candidate,
                        typeContext,
                    ),
                    false,
                    candidate.argumentMapping.entries.find { it.key.expression.unwrapArgument() == rootCause.lambdaExpression }?.value?.symbol,
                    rootCause.lambdaExpression,
                    session // not isMismatchDueToNullability
                )
            }

            // We don't report anything here, because there are already some errors inside the call or declaration
            // And the errors should be reported there
            is ErrorTypeInArguments -> null

            // see EagerResolveOfCallableReferences
            is UnsuccessfulCallableReferenceArgument -> null
            is UnsuccessfulCollectionLiteralArgument -> null
            is UnsuccessfulContextSensitiveResolutionArgument -> null

            is NoReceiverAllowed -> FirErrors.NO_RECEIVER_ALLOWED.createOn(qualifiedAccessSource ?: source, session)

            is NoContextArgument ->
                FirErrors.NO_CONTEXT_ARGUMENT.createOn(
                    qualifiedAccessSource ?: source,
                    rootCause.symbol,
                    session
                )

            is UnsupportedContextualDeclarationCall -> FirErrors.UNSUPPORTED_CONTEXTUAL_DECLARATION_CALL.createOn(source, session)

            is AmbiguousContextArgument ->
                FirErrors.AMBIGUOUS_CONTEXT_ARGUMENT.createOn(
                    qualifiedAccessSource ?: source,
                    rootCause.symbol,
                    session
                )

            is TypeVariableAsExplicitReceiver -> {
                val typeParameter = rootCause.typeParameter
                FirErrors.BUILDER_INFERENCE_STUB_RECEIVER.createOn(
                    rootCause.explicitReceiver.source,
                    typeParameter.symbol.name,
                    typeParameter.symbol.containingDeclarationSymbol.memberDeclarationNameOrNull
                        ?: error("containingDeclarationSymbol must have been a member declaration"),
                    session
                )
            }

            is NullForNotNullType -> FirErrors.NULL_FOR_NONNULL_TYPE.createOn(
                rootCause.argument.source ?: source, rootCause.expectedType.substituteTypeVariableTypes(
                    candidate,
                    typeContext,
                ), session
            )

            is NonVarargSpread -> FirErrors.NON_VARARG_SPREAD.createOn(
                with(session.syntaxService) { rootCause.argument.source?.getChild(KotlinSyntaxTokenIds.MUL, depth = 1) }!!,
                session
            )
            is ArgumentPassedTwice -> FirErrors.ARGUMENT_PASSED_TWICE.createOn(rootCause.argument.source, session)
            is TooManyArguments ->
                unexpectedTrailingLambdaOnNewLineOrNull(rootCause.argument, session)
                    ?: FirErrors.TOO_MANY_ARGUMENTS.createOn(
                        rootCause.argument.source ?: source,
                        rootCause.function.symbol,
                        session
                    )
            is NoValueForParameter -> {
                val symbol = rootCause.valueParameter.symbol
                FirErrors.NO_VALUE_FOR_PARAMETER.createOn(
                    qualifiedAccessSource ?: source,
                    symbol.resolvedReturnType.valueParameterName(session) ?: symbol.name,
                    symbol.resolvedReturnType.substituteTypeParameterTypes(candidate, typeContext).takeIf { it !is ConeErrorType }
                        ?: symbol.resolvedReturnType.takeIf { it !is ConeErrorType },
                    session
                )
            }

            is NameNotFound -> {
                if (
                    !session.languageVersionSettings.supportsFeature(LanguageFeature.ExplicitContextArguments) &&
                    rootCause.function.contextParameters.any { it.name == rootCause.argument.name }
                ) {
                    FirErrors.UNSUPPORTED_FEATURE.createOn(
                        rootCause.argument.source ?: source,
                        LanguageFeature.ExplicitContextArguments to session.languageVersionSettings,
                        session
                    )
                } else {
                    FirErrors.NAMED_PARAMETER_NOT_FOUND.createOn(
                        rootCause.argument.source ?: source,
                        rootCause.argument.name.asString(),
                        session
                    )
                }
            }

            is NameForAmbiguousParameter -> FirErrors.NAME_FOR_AMBIGUOUS_PARAMETER.createOn(
                rootCause.argument.source ?: source,
                session
            )

            is InapplicableUnsafeReceiver -> inapplicableNullableReceiver(
                candidate,
                rootCause,
                source,
                qualifiedAccessSource,
                session
            )
            is ManyLambdaExpressionArguments ->
                unexpectedTrailingLambdaOnNewLineOrNull(rootCause.argument, session)
                    ?: FirErrors.MANY_LAMBDA_EXPRESSION_ARGUMENTS.createOn(
                        rootCause.argument.source ?: source,
                        session
                    )
            is InfixCallOfNonInfixFunction -> FirErrors.INFIX_MODIFIER_REQUIRED.createOn(source, rootCause.function, session)
            is OperatorCallOfNonOperatorFunction ->
                FirErrors.OPERATOR_MODIFIER_REQUIRED.createOn(source, rootCause.function, session)

            is OperatorCallOfConstructor -> FirErrors.OPERATOR_CALL_ON_CONSTRUCTOR.createOn(
                source,
                rootCause.constructor.name.asString(),
                session
            )
            is UnstableSmartCast -> rootCause.mapUnstableSmartCast(session)

            is DslScopeViolation -> FirErrors.DSL_SCOPE_VIOLATION.createOn(source, rootCause.calleeSymbol, session)
            is ReceiverShadowedByContextParameter -> {
                FirErrors.RECEIVER_SHADOWED_BY_CONTEXT_PARAMETER.createOn(
                    source,
                    rootCause.calleeSymbol,
                    rootCause.isDispatchOfMemberExtension,
                    rootCause.compatibleContextParameters,
                    session
                )
            }
            is InferenceError -> {
                diagnostics += rootCause.constraintError.mapConstraintSystemError(
                    source,
                    qualifiedAccessSource,
                    session,
                    candidate
                )
                continue
            }

            is InferredEmptyIntersectionDiagnostic -> inferredIntoEmptyIntersection(
                source,
                rootCause.typeVariable,
                rootCause.incompatibleTypes,
                rootCause.causingTypes,
                rootCause.kind,
                isError = rootCause.isError,
                session
            )

            is AdaptedCallableReferenceIsUsedWithReflection -> FirErrors.ADAPTED_CALLABLE_REFERENCE_AGAINST_REFLECTION_TYPE.createOn(
                qualifiedAccessSource,
                session
            )

            // Reported later
            is TypeParameterAsExpression -> null

            is AmbiguousInterceptedSymbol -> FirErrors.PLUGIN_AMBIGUOUS_INTERCEPTED_SYMBOL.createOn(source, rootCause.pluginNames, session)

            is MissingInnerClassConstructorReceiver -> FirErrors.INNER_CLASS_CONSTRUCTOR_NO_RECEIVER.createOn(
                qualifiedAccessSource ?: source,
                rootCause.candidateSymbol,
                session
            )

            is WrongNumberOfTypeArguments -> FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS.createOn(
                qualifiedAccessSource ?: source,
                rootCause.desiredCount, rootCause.symbol, session
            )

            is InaccessibleOuterClassReceiver -> FirErrors.INACCESSIBLE_OUTER_CLASS_RECEIVER.createOn(
                qualifiedAccessSource ?: source,
                rootCause.symbol,
                session
            )

            is InaccessibleFromClassHeader -> FirErrors.INSTANCE_ACCESS_BEFORE_SUPER_CALL.createOn(
                qualifiedAccessSource ?: source,
                "<this>",
                session,
            )

            UnsupportedCompanionBlockMemberCall -> FirErrors.UNSUPPORTED_FEATURE.createOn(
                qualifiedAccessSource ?: source,
                LanguageFeature.CompanionBlocks to session.languageVersionSettings,
                session,
                positioningStrategyKind = PositioningStrategyKinds.REFERENCE_BY_QUALIFIED,
            )

            // Other synthetic functions are the callees of synthetic calls, which don't exist in the code (see `SyntheticCallableId`):
            // `when`, `try`, `?:`, `!!`, `==`, array literals in annotations, and references, lambdas and collection literals outside
            // call arguments. Their errors are reported on the arguments or by the checkers of these positions instead.
            // SAM constructors are synthetic too, but they are called or referenced explicitly, see KT-92622.
            else -> genericDiagnostic.takeIf {
                when ((candidate.symbol as? FirSyntheticFunctionSymbol)?.kind) {
                    null, SAM_CONSTRUCTOR -> true
                    SELECT -> false // has some coverage
                    CHECK_NOT_NULL -> false // has some coverage
                    ELVIS -> false // no test coverage
                    EQUALITY -> false // no test coverage
                    ACCEPT_SPECIFIC_TYPE -> false // no test coverage
                }
            }
        } ?: continue
    }

    return if (diagnostics.size > 1) {
        // If there are more specific diagnostics, filter out the generic diagnostic.
        diagnostics.filter { it != genericDiagnostic }
    } else {
        diagnostics
    }.toList()
}

private fun ConeConstraintSystemHasContradiction.mapSystemHasContradictionError(
    session: FirSession,
    source: KtSourceElement?,
    qualifiedAccessSource: KtSourceElement?,
): List<KtDiagnostic> {
    val errors = candidate.errors
    return errors.flatMap { error ->
        error.mapConstraintSystemError(
            source,
            qualifiedAccessSource,
            session,
            candidate,
        )
    }.ifEmpty {
        // Check if we already have some other reported error
        if (errors.any { error ->
                fun FirAnonymousFunction.containsErrorType(): Boolean =
                    returnTypeRef is FirErrorTypeRef || receiverType is ConeErrorType ||
                            valueParameters.any { it.returnTypeRef is FirErrorTypeRef } ||
                            contextParameters.any { it.returnTypeRef is FirErrorTypeRef }

                when (error) {
                    // Error should be reported on the error type itself
                    is ConstrainingTypeIsError -> true
                    // In this case we will have an error type with a reported error either as:
                    // - return type of some synthetic call (if/try/!!/?:)
                    // - type argument of some qualified access
                    // ...or, we have a delegated constructor call with an error reported separately,
                    // see `ConstraintSystemError.mapConstraintSystemError`, branch `is NotEnoughInformationForTypeParameter<*>`
                    is NotEnoughInformationForTypeParameter<*> -> error.typeVariable is ConeTypeParameterBasedTypeVariable ||
                            // ... or, we will report a diagnostic on this type inside ErrorNodeDiagnosticCollectorComponent
                            (error.resolvedAtom as? FirAnonymousFunction)?.containsErrorType() == true
                    else -> false
                }
            }
        ) return emptyList()
        listOfNotNull(
            errors.firstNotNullOfOrNull {
                if (it is NewConstraintError) {
                    if (it.position.from is FixVariableConstraintPosition<*>) {
                        val morePreciseDiagnosticExists = errors.any { other ->
                            other is NewConstraintError && other.position.from !is FixVariableConstraintPosition<*>
                        }
                        if (morePreciseDiagnosticExists) return@firstNotNullOfOrNull null
                    }
                    val typeContext = session.typeContext
                    FirErrors.TYPE_MISMATCH.createOn(
                        qualifiedAccessSource ?: source,
                        it.upperConeType.substituteTypeVariableTypes(candidate, typeContext),
                        it.lowerConeType.substituteTypeVariableTypes(candidate, typeContext),
                        false,
                        session
                    )
                } else {
                    // This branch is probably dead, at least we don't have any coverage in test data
                    val message = "Inference error: ${it::class.simpleName}"
                    FirErrors.NEW_INFERENCE_ERROR.createOn(qualifiedAccessSource ?: source, message, session)
                }
            }
        )
    }
}

private fun ConeAmbiguityError.mapConeAmbiguityError(
    source: KtSourceElement?,
    callOrAssignmentSource: KtSourceElement?,
    session: FirSession,
): List<KtDiagnostic> {
    fun AbstractConeResolutionAtom.containsErrorTypeForSuppressingAmbiguityError(): Boolean {
        return when (val unwrapped = expression.unwrapArgument()) {
            is FirCollectionLiteral, is FirCallableReferenceAccess, is FirAnonymousFunctionExpression -> false
            else -> unwrapped.resolvedType.hasError()
        }
    }

    fun ConeAmbiguityError.noneApplicable(
        source: KtSourceElement?,
        session: FirSession,
    ): List<KtDiagnostic> {
        return buildList {
            // For every overload, build a list with all its nested diagnostics.
            val candidatesWithDiagnostics = candidatesWithErrors.map { [candidate, coneDiagnostic] ->
                candidate.symbol to coneDiagnostic?.toFirDiagnostics(
                    session,
                    source,
                    callOrAssignmentSource = null,
                    forNoneApplicable = true
                ).orEmpty()
            }

            // Determine the list of nested diagnostics shared by every overload and report them on the top-level.
            val sharedDiagnostics = candidatesWithDiagnostics
                .flatMap { [symbol, diagnostics] -> diagnostics.map { it to symbol } }
                .groupBy({ it.first }, { it.second })
                .filter { it.value.size == candidatesWithDiagnostics.size }

            // Report NONE_APPLICABLE with only the nested diagnostics that are not shared between all overloads.
            val candidatesWithFilteredDiagnostics = candidatesWithDiagnostics.map { [symbol, diagnostics] ->
                symbol to diagnostics.filter { it !in sharedDiagnostics }.map(KtDiagnostic::renderMessage)
            }

            addIfNotNull(
                FirErrors.NONE_APPLICABLE.createOn(
                    source,
                    candidatesWithFilteredDiagnostics,
                    callOrAssignmentSource,
                    session
                )
            )

            for ([diagnostic] in sharedDiagnostics) {
                add(diagnostic)
            }

        }
    }

    @OptIn(ApplicabilityDetail::class)
    return when {
        // Don't report ambiguity when some non-lambda, non-callable-reference, non-collection-literal argument has an error type
        candidates.all {
            if (it !is AbstractCallCandidate<*>) return@all false
            // Ambiguous candidates may be not fully processed, so argument mapping may be not initialized
            if (!it.argumentMappingInitialized) return@all false
            it.argumentMapping.keys.any(AbstractConeResolutionAtom::containsErrorTypeForSuppressingAmbiguityError) ||
                    it.contextArguments?.any(AbstractConeResolutionAtom::containsErrorTypeForSuppressingAmbiguityError) == true ||
                    it.chosenExtensionReceiver?.containsErrorTypeForSuppressingAmbiguityError() == true
        } -> emptyList()
        applicability.isSuccess -> listOfNotNull(
            FirErrors.OVERLOAD_RESOLUTION_AMBIGUITY.createOn(
                source,
                this.candidates.map { it.symbol },
                session
            )
        )
        applicability == CandidateApplicability.UNSAFE_CALL -> {
            val diagnosticAndCandidate = candidates.firstNotNullOfOrNull {
                (it as? AbstractCallCandidate<*>)?.diagnostics?.firstIsInstanceOrNull<InapplicableUnsafeReceiver>()?.to(it)
            }
            if (diagnosticAndCandidate != null) {
                listOfNotNull(
                    inapplicableNullableReceiver(
                        diagnosticAndCandidate.second,
                        diagnosticAndCandidate.first,
                        source,
                        callOrAssignmentSource,
                        session
                    )
                )
            } else {
                noneApplicable(source, session)
            }
        }

        applicability == CandidateApplicability.UNSTABLE_SMARTCAST -> {
            val unstableSmartcast = this.candidates.firstNotNullOf {
                (it as? AbstractCallCandidate<*>)?.diagnostics?.firstIsInstanceOrNull<UnstableSmartCast>()
            }
            listOfNotNull(unstableSmartcast.mapUnstableSmartCast(session))
        }

        else -> noneApplicable(source, session)
    }
}

private fun ConeDiagnostic.mapOtherDiagnostic(
    source: KtSourceElement?,
    valueParameter: FirValueParameter?,
    callOrAssignmentSource: KtSourceElement?,
    session: FirSession,
    forNoneApplicable: Boolean,
): KtDiagnostic? = when (this) {
    is ConeUnresolvedReferenceError -> FirErrors.UNRESOLVED_REFERENCE.createOn(
        source,
        this.name.asString(),
        null,
        null,
        session,
    )

    is ConeUnresolvedSymbolError -> FirErrors.UNRESOLVED_REFERENCE.createOn(source, this.classId.asString(), null, null, session)
    is ConeUnresolvedNameError -> {
        FirErrors.UNRESOLVED_REFERENCE.createOn(source, name.asString(), operatorToken, receiverInfo, session)
    }
    is ConeUnresolvedTypeQualifierError -> {
        when {
            // this.qualifiers will contain all resolved qualifiers from the left up to (including) the first unresolved qualifier.
            // We want to report UNRESOLVED_REFERENCE exactly on the first unresolved qualifier with its name as argument.
            // Examples: <!UNRESOLVED_REFERENCE!>Unresolved<!>, <!UNRESOLVED_REFERENCE!>Unresolved<!>.Foo,
            // Resolved.<!UNRESOLVED_REFERENCE!>Unresolved<!>, Resolved.<!UNRESOLVED_REFERENCE!>Unresolved<!>.Foo
            source?.kind == KtRealSourceElementKind -> {
                val lastQualifier = this.qualifiers.last()
                if (lastQualifier.source?.text == "_" && qualifiers.size == 1) {
                    FirErrors.PLACEHOLDER_PROJECTION_IN_TYPEREF.createOn(lastQualifier.source, session)
                } else {
                    FirErrors.UNRESOLVED_REFERENCE.createOn(lastQualifier.source, lastQualifier.name.asString(), null, null, session)
                }
            }
            else -> {
                FirErrors.UNRESOLVED_REFERENCE.createOn(source, this.qualifier, null, null, session)
            }
        }
    }
    is ConeFunctionExpectedError -> FirErrors.FUNCTION_EXPECTED.createOn(source, this.expression, this.type, session)
    is ConeNoConstructorError -> FirErrors.NO_CONSTRUCTOR.createOn(callOrAssignmentSource ?: source, session)
    is ConeNoImplicitDefaultConstructorOnExpectClass -> FirErrors.NO_IMPLICIT_DEFAULT_CONSTRUCTOR_ON_EXPECT_CLASS.createOn(
        callOrAssignmentSource ?: source,
        session
    )
    is ConeResolutionToClassifierError -> when (this.candidateSymbol.classKind) {
        ClassKind.INTERFACE -> FirErrors.INTERFACE_AS_FUNCTION.createOn(source, this.candidateSymbol, session)
        ClassKind.CLASS -> when {
            this.candidateSymbol.isInner -> FirErrors.INNER_CLASS_CONSTRUCTOR_NO_RECEIVER.createOn(source, this.candidateSymbol, session)
            this.candidateSymbol.isExpect -> FirErrors.EXPECT_CLASS_AS_FUNCTION.createOn(source, this.candidateSymbol, session)
            else -> FirErrors.RESOLUTION_TO_CLASSIFIER.createOn(source, this.candidateSymbol, session)
        }
        else -> FirErrors.RESOLUTION_TO_CLASSIFIER.createOn(source, this.candidateSymbol, session)
    }
    is ConeHiddenCandidateError -> {
        // Usages of callables with @Deprecated(DeprecationLevel.HIDDEN) should look like unresolved references.
        // See: https://kotlinlang.org/api/latest/jvm/stdlib/kotlin/-deprecated/
        FirErrors.UNRESOLVED_REFERENCE.createOn(
            source,
            ((this.candidateSymbol as? FirCallableSymbol)?.name ?: SpecialNames.NO_NAME_PROVIDED).asString(),
            null,
            null,
            session,
        )
    }

    is ConeTypeVisibilityError -> symbol.toInvisibleReferenceDiagnostic(smallestUnresolvablePrefix.last().source, session)
    is ConeVisibilityError -> symbol.toInvisibleReferenceDiagnostic(source, session)
    is ConeInapplicableWrongReceiver -> when (val diagnostic = primaryDiagnostic) {
        is DynamicReceiverExpectedButWasNonDynamic ->
            FirErrors.DYNAMIC_RECEIVER_EXPECTED_BUT_WAS_NON_DYNAMIC.createOn(source, diagnostic.actualType, session)
        is InapplicableCompanionExtensionReceiver ->
            FirErrors.UNRESOLVED_REFERENCE_WRONG_COMPANION_RECEIVER.createOn(
                source,
                this.candidateSymbol,
                diagnostic.actualClassId,
                session,
            )
        else -> FirErrors.UNRESOLVED_REFERENCE_WRONG_RECEIVER.createOn(
            source,
            this.candidateSymbol, this.operatorToken,
            // This diagnostic only fires when the extension receiver of `symbol` doesn't typecheck.
            // Observation: if the call site has both an explicit and an implicit receiver, it
            // must have necessarily been the explicit one that failed.
            candidate.chosenExtensionReceiver?.expression?.resolvedType
                ?: candidate.dispatchReceiver?.expression?.resolvedType
                ?: error("Receiver missing in ConeInapplicableWrongReceiver"),
            session,
        )
    }
    is ConeNoCompanionObject -> FirErrors.NO_COMPANION_OBJECT.createOn(
        source,
        a = this.candidateSymbol as FirClassLikeSymbol<*>,
        b = suggestConstructorForQualifier(candidate, session = session),
        session
    )

    is ConeOperatorAmbiguityError -> FirErrors.ASSIGN_OPERATOR_AMBIGUITY.createOn(source, this.candidateSymbols, session)
    is ConeVariableExpectedError -> FirErrors.VARIABLE_EXPECTED.createOn(source, session)

    is ConeUnexpectedTypeArgumentsError -> FirErrors.TYPE_ARGUMENTS_NOT_ALLOWED.createOn(
        source,
        "for type parameters",
        session
    )
    is ConeIllegalAnnotationError -> FirErrors.NOT_AN_ANNOTATION_CLASS.createOn(source, this.name.asString(), session)
    is ConePlaceholderProjectionInQualifierResolution -> FirErrors.PLACEHOLDER_PROJECTION_IN_QUALIFIER.createOn(source, session)
    is ConeWrongNumberOfTypeArgumentsError ->
        FirErrors.WRONG_NUMBER_OF_TYPE_ARGUMENTS.createOn(
            sourceToReportOn(elementSource = source, session), this.desiredCount, this.symbol, session
        )
    is ConeTypeArgumentsForOuterClassWhenNestedReferencedError ->
        FirErrors.TYPE_ARGUMENTS_FOR_OUTER_CLASS_WHEN_NESTED_REFERENCED.createOn(sourceToReportOn(elementSource = source, session), session)
    is ConeNestedClassAccessedViaInstanceReference ->
        FirErrors.NESTED_CLASS_ACCESSED_VIA_INSTANCE_REFERENCE.createOn(
            sourceToReportOn(elementSource = source, session), this.symbol, session
        )

    is ConeOuterClassArgumentsRequired ->
        FirErrors.OUTER_CLASS_ARGUMENTS_REQUIRED.createOn(callOrAssignmentSource ?: source, this.symbol, session)

    is ConeNoTypeArgumentsOnRhsError ->
        FirErrors.NO_TYPE_ARGUMENTS_ON_RHS.createOn(callOrAssignmentSource ?: source, this.desiredCount, this.symbol, session)

    is ConeSyntaxDiagnostic -> FirSyntaxErrors.SYNTAX.createOn(callOrAssignmentSource ?: source, reason, session)

    is ConeSimpleDiagnostic -> {
        fun KtFakeSourceElementKind.shouldIgnoreSimpleDiagnostic(): Boolean =
            // `DelegatingConstructorCall` because in this case there is either `UNRESOLVED_REFERENCE` or `SYNTAX` already.
            this == KtFakeSourceElementKind.DelegatingConstructorCall
                    // `ErrorTypeRef` because in this case there is `SYNTAX` already.
                    || this == KtFakeSourceElementKind.ErrorTypeRef

        when {
            (source?.kind as? KtFakeSourceElementKind)?.shouldIgnoreSimpleDiagnostic() == true -> null
            // Special handling of KT-75831 case
            valueParameter?.name == SpecialNames.NO_NAME_PROVIDED && kind == DiagnosticKind.ValueParameterWithNoTypeAnnotation -> null
            else -> this.getFactory(source).createOn(callOrAssignmentSource ?: source, session)
        }
    }

    is ConeCannotInferTypeParameterType -> FirErrors.CANNOT_INFER_PARAMETER_TYPE.createOn(source, this.typeParameter, session)
    is ConeCannotInferValueParameterType -> when {
        isTopLevelLambda -> FirErrors.VALUE_PARAMETER_WITHOUT_EXPLICIT_TYPE.createOn(source, session)
        source?.syntaxId == KotlinSyntaxNodeTypeIds.THIS_EXPRESSION -> FirErrors.CANNOT_INFER_RECEIVER_PARAMETER_TYPE.createOn(source, session)
        else -> (this.valueParameter ?: valueParameter?.symbol)?.takeIf { !it.name.isSpecial }?.let { valueParameterSymbol ->
            FirErrors.CANNOT_INFER_VALUE_PARAMETER_TYPE.createOn(
                source, valueParameterSymbol, session
            )
        } ?: FirErrors.CANNOT_INFER_IT_PARAMETER_TYPE.createOn(source, session)
    }
    is ConeCannotInferReceiverParameterType -> FirErrors.CANNOT_INFER_RECEIVER_PARAMETER_TYPE.createOn(source, session)
    is ConeTypeVariableTypeIsNotInferred -> FirErrors.INFERENCE_ERROR.createOn(callOrAssignmentSource ?: source, session)
    is ConeInstanceAccessBeforeSuperCall -> FirErrors.INSTANCE_ACCESS_BEFORE_SUPER_CALL.createOn(source, this.target, session)
    is ConeInaccessibleOuterClass -> FirErrors.INACCESSIBLE_OUTER_CLASS_RECEIVER.createOn(source, this.symbol, session)
    is ConeUnreportedDuplicateDiagnostic -> null // Unreported because we always report something different
    is ConeIntermediateDiagnostic -> null // At least some usages are accounted in FirMissingDependencyClassChecker
    is ConeContractDescriptionError -> FirErrors.ERROR_IN_CONTRACT_DESCRIPTION.createOn(source, this.reason, session)
    is ConeTypeParameterSupertype -> FirErrors.SUPERTYPE_NOT_A_CLASS_OR_INTERFACE.createOn(source, this.reason, session)
    is ConeUnionTypeInSupertype -> FirErrors.SUPERTYPE_NOT_A_CLASS_OR_INTERFACE.createOn(source, this.reason, session)
    is ConeIllegalProjectionInExpansion -> FirErrors.ILLEGAL_PROJECTION_IN_TYPEALIAS_EXPANSION.createOn(source, session)
    is ConeTypeParameterInQualifiedAccess -> runIf(forNoneApplicable) { // when not for NONE_APPLICABLE, reported in various checkers
        FirErrors.TYPE_PARAMETER_IS_NOT_AN_EXPRESSION.createOn(source, this.symbol, session)
    }
    is ConeNotAnnotationContainer -> null // Reported in FirAnnotationExpressionChecker.checkAnnotationUsedAsAnnotationArgument
    is ConeImportFromSingleton -> FirErrors.CANNOT_ALL_UNDER_IMPORT_FROM_SINGLETON.createOn(source, this.name, session)
    is ConeUnsupported -> FirErrors.UNSUPPORTED.createOn(this.source ?: source, this.reason, session)
    is ConeLocalVariableNoTypeOrInitializer -> runIf(symbol is FirLocalPropertySymbol) {
        // Top/Class-level declarations are handled in FirTopLevelPropertiesChecker
        FirErrors.VARIABLE_WITH_NO_TYPE_NO_INITIALIZER.createOn(source, session)
    }
    is ConeForbiddenIntersection -> null // reported in FirDefinitelyNotNullableChecker

    // Both are errors about labeled expressions.
    // `source` is the expression without the label, so we can't call `sourceToReportOn`.
    // Because they aren't reported on types, they shouldn't be copied to unrelated places.
    is ConeUnderscoreIsReserved -> FirErrors.UNDERSCORE_IS_RESERVED.createOn(this.source, session)
    is ConeMultipleLabelsAreForbidden -> FirErrors.MULTIPLE_LABELS_ARE_FORBIDDEN.createOn(this.source, session)

    is ConeAmbiguousSuper -> FirErrors.AMBIGUOUS_SUPER.createOn(source, this.candidateTypes, session)
    is ConeUnresolvedParentInImport -> null // reported in FirUnresolvedImportChecker
    is ConeAmbiguousAlteredAssign -> FirErrors.AMBIGUOUS_ALTERED_ASSIGN.createOn(source, this.altererNames, session)
    is ConeAmbiguouslyResolvedAnnotationFromPlugin -> {
        FirErrors.COMPILER_REQUIRED_ANNOTATION_AMBIGUITY.createOn(source, typeFromCompilerPhase, typeFromTypesPhase, session)
    }
    is ConeAmbiguouslyResolvedAnnotationArgument ->
        FirErrors.AMBIGUOUS_ANNOTATION_ARGUMENT.createOn(
            source,
            listOfNotNull(symbolFromCompilerPhase, symbolFromAnnotationArgumentsPhase),
            session
        )
    is ConeAmbiguousFunctionTypeKinds -> FirErrors.AMBIGUOUS_FUNCTION_TYPE_KIND.createOn(source, kinds, session)
    is ConeFunctionWithTooLargeArity -> FirErrors.FUNCTION_TYPE_OF_TOO_LARGE_ARITY.createOn(
        source,
        kind.numberedClassId(arity), kind.maxArity,
        session
    )
    is ConeUnsupportedClassLiteralsWithEmptyLhs -> FirErrors.UNSUPPORTED_CLASS_LITERALS_WITH_EMPTY_LHS.createOn(source, session)
    is ConeTypeMismatch -> FirErrors.TYPE_MISMATCH.createOn(source, lowerType, upperType, false, session)
    is ConeDynamicUnsupported -> FirErrors.UNSUPPORTED.createOn(source, FirDynamicUnsupportedChecker.MESSAGE, session)
    is ConeContextParameterWithDefaultValue -> FirErrors.CONTEXT_PARAMETER_WITH_DEFAULT.createOn(source, session)
    is ConeCyclicTypeBound -> null // reported in FirCyclicTypeBoundsChecker
    is ConeCollectionLiteralAmbiguity -> FirErrors.AMBIGUOUS_COLLECTION_LITERAL.createOn(source, candidatesWithOf, session)
    is ConeFallbackIsImpossible -> {
        val incompatibleBound = this.bound.substituteTypeVariableTypes(this.containingCandidate, session.typeContext)
        FirErrors.UNRESOLVED_COLLECTION_LITERAL.createOn(source, incompatibleBound, session)
    }
    else -> throw IllegalArgumentException("Unsupported diagnostic type: ${this.javaClass}")
}

/**
 * Chooses the source for an error in a type.
 *
 * Usually, it is the source stored in the diagnostic, because it is the most precise one. For example, if `A` has no type parameters,
 * it is only the `<Int>` in `val x: A<Int>`, while [elementSource] is the whole `A<Int>`.
 *
 * However, an expression can get its type, including the error, from another declaration:
 * ```
 * fun foo(f: A<Int>.() -> Unit) {}
 * fun bar() = foo { this } // the type of `this` is `A<Int>`
 * ```
 * When we check `this`, the source stored in the diagnostic is still the `<Int>` in `foo`, which may even be in another file.
 * It isn't a part of `this`, so we highlight `this` instead, which is the [elementSource].
 */
private fun ConeDiagnosticWithSource.sourceToReportOn(elementSource: KtSourceElement?, session: FirSession): KtSourceElement? {
    val realElementSource = elementSource?.realElement() ?: return null
    val isInsideElement = with(session.syntaxService) {
        generateSequence(source) { it.findParentSource(KtRealSourceElementKind) }.any { it == realElementSource }
    }
    return if (isInsideElement) this.source else elementSource
}

context(session: FirSession)
fun suggestConstructorForQualifier(candidate: AbstractCallCandidate<*>): FirConstructorSymbol? =
    suggestConstructorForQualifier(candidate.symbol, candidate.callInfo.containingFile, candidate.callInfo.containingDeclarations)

@OptIn(SymbolInternals::class)
context(session: FirSession)
fun suggestConstructorForQualifier(
    symbol: FirBasedSymbol<*>,
    containingFile: FirFile,
    containingDeclarations: List<FirDeclaration>,
): FirConstructorSymbol? = (symbol as? FirClassLikeSymbol<*>)?.fullyExpandedClass(session)
    ?.takeIf { it.isClass && (it.modality == Modality.FINAL || it.modality == Modality.OPEN) }
    ?.constructors(session)
    ?.filter {
        it.lazyResolveToPhase(FirResolvePhase.STATUS)
        session.visibilityChecker.isVisible(
            declaration = it.fir, session = session, useSiteFile = containingFile,
            containingDeclarations = containingDeclarations,
            dispatchReceiver = null,
        )
    }?.filter { !it.isDeprecationLevelHidden(session) }
    ?.takeIf { it.isNotEmpty() }
    ?.minBy { it.valueParameterSymbols.size }

private fun inapplicableNullableReceiver(
    candidate: AbstractCallCandidate<*>,
    rootCause: InapplicableUnsafeReceiver,
    source: KtSourceElement?,
    qualifiedAccessSource: KtSourceElement?,
    session: FirSession,
): KtDiagnostic? {
    if (candidate.callInfo.isImplicitInvoke) {
        return FirErrors.UNSAFE_IMPLICIT_INVOKE_CALL.createOn(source, rootCause.actualType, session)
    }

    val candidateFunctionSymbol = candidate.symbol as? FirNamedFunctionSymbol
    val candidateFunctionName = candidateFunctionSymbol?.name
    val receiverExpression = candidate.callInfo.explicitReceiver
    val singleArgument = candidate.callInfo.argumentList.arguments.singleOrNull()
    if (receiverExpression != null && singleArgument != null &&
        (source?.syntaxId == KotlinSyntaxNodeTypeIds.OPERATION_REFERENCE || source?.syntaxId == KotlinSyntaxNodeTypeIds.BINARY_EXPRESSION) &&
        (candidateFunctionSymbol?.isOperator == true || candidateFunctionSymbol?.isInfix == true)
    ) {
        // For augmented assignment operations (e.g., `a += b`), the source is the entire binary expression (BINARY_EXPRESSION).
        // TODO, KT-59809: No need to check for source.syntaxId == BINARY_EXPRESSION if we use operator as callee reference source
        //  (see FirExpressionsResolveTransformer.transformAssignmentOperatorStatement)
        val hasIdentifier = with(session.syntaxService) {
            val operationSource = if (source.syntaxId == KotlinSyntaxNodeTypeIds.BINARY_EXPRESSION) {
                source.getChild(KotlinSyntaxNodeTypeIds.OPERATION_REFERENCE)
            } else {
                source
            }
            operationSource?.getChild(KotlinSyntaxTokenIds.IDENTIFIER) != null
        }
        return if (hasIdentifier) {
            FirErrors.UNSAFE_INFIX_CALL.createOn(
                source,
                rootCause.actualType,
                receiverExpression,
                candidateFunctionName!!.asString(),
                singleArgument.takeIf { it.source != null },
                session,
            )
        } else {
            FirErrors.UNSAFE_OPERATOR_CALL.createOn(
                source,
                rootCause.actualType,
                receiverExpression,
                candidateFunctionName!!.asString(),
                singleArgument.takeIf { it.source != null },
                session,
            )
        }
    }

    return when {
        candidate.callInfo.callSite is FirCallableReferenceAccess -> {
            FirErrors.UNSAFE_CALLABLE_REFERENCE.createOn(qualifiedAccessSource ?: source, rootCause.actualType, session)
        }
        source?.kind == KtFakeSourceElementKind.ArrayAccessNameReference -> {
            FirErrors.UNSAFE_CALL.createOn(source, rootCause.actualType, receiverExpression, session)
        }
        else -> {
            FirErrors.UNSAFE_CALL.createOn(qualifiedAccessSource ?: source, rootCause.actualType, receiverExpression, session)
        }
    }
}

private fun unexpectedTrailingLambdaOnNewLineOrNull(argument: FirExpression, session: FirSession): KtDiagnostic? {
    val argumentSource = argument.source ?: return null
    val isTrailingLambdaOnNewLine = with(session.syntaxService) { argumentSource.isTrailingLambdaOnNewLine() }
    return runIf(isTrailingLambdaOnNewLine) {
        FirErrors.UNEXPECTED_TRAILING_LAMBDA_ON_A_NEW_LINE.createOn(argumentSource, session)
    }
}

private fun argumentTypeMismatch(
    source: KtSourceElement?,
    expectedType: ConeKotlinType,
    actualType: ConeKotlinType,
    isMismatchDueToNullability: Boolean,
    parameter: FirValueParameterSymbol?,
    candidate: AbstractCallCandidate<*>,
    /**
     * See [ArgumentTypeMismatch.anonymousFunctionIfReturnExpression]
     */
    anonymousFunctionIfReturnExpression: FirAnonymousFunctionExpression?,
    argument: FirExpression,
    session: FirSession,
): List<KtDiagnostic> {
    val symbol = candidate.symbol as FirCallableSymbol
    val receiverType = (candidate.chosenExtensionReceiver ?: candidate.dispatchReceiver)?.expression?.resolvedType

    fun ConeCapturedType.isBasedOnStarOrOut(): Boolean =
        constructor.projection.kind.let { it == ProjectionKind.OUT || it == ProjectionKind.STAR }

    fun areFunctionTypesWithCompatibleReturnType(): Boolean =
        expectedType.isSomeFunctionType(session) && actualType.isSomeFunctionType(session)
                && expectedType.typeArguments.size == actualType.typeArguments.size

    val diagnostic = when {
        anonymousFunctionIfReturnExpression != null ->
            FirErrors.RETURN_TYPE_MISMATCH.createOn(
                source, expectedType, actualType, anonymousFunctionIfReturnExpression.anonymousFunction, isMismatchDueToNullability, session
            )
        expectedType is ConeCapturedType && expectedType.isBasedOnStarOrOut() && receiverType != null ->
            FirErrors.MEMBER_PROJECTED_OUT.createOn(
                source,
                receiverType,
                expectedType.projectionKindAsString(),
                symbol.originalOrSelf(),
                session,
            )
        argument is FirAnonymousFunctionExpression && areFunctionTypesWithCompatibleReturnType() -> {
            val lambdaParameters = argument.anonymousFunction.valueParameters

            lambdaParameters.withIndex().mapNotNull { [it, parameter] ->
                val actualType = parameter.returnTypeRef.coneType
                val expectedTypeArgument = expectedType.typeArguments.getOrNull(it)
                val expectedType = (expectedTypeArgument as? ConeKotlinTypeProjection)?.type

                when {
                    expectedType == null || actualType.isSubtypeOf(expectedType, session) -> null
                    else -> FirErrors.EXPECTED_PARAMETER_TYPE_MISMATCH.createOn(parameter.source, actualType, expectedType, session)
                }
            }.ifNotEmpty {
                return this
            }

            FirErrors.ARGUMENT_TYPE_MISMATCH.createOn(
                source,
                actualType,
                expectedType,
                isMismatchDueToNullability,
                parameter,
                argument,
                session
            )
        }
        else -> FirErrors.ARGUMENT_TYPE_MISMATCH.createOn(
            source,
            actualType,
            expectedType,
            isMismatchDueToNullability,
            parameter,
            argument,
            session,
        )
    }

    return listOfNotNull(diagnostic)
}

private fun UnstableSmartCast.mapUnstableSmartCast(session: FirSession): KtDiagnostic? {
    val factory = when {
        isImplicitInvokeReceiver -> FirErrors.SMARTCAST_IMPOSSIBLE_ON_IMPLICIT_INVOKE_RECEIVER
        else -> FirErrors.SMARTCAST_IMPOSSIBLE
    }
    return factory.createOn(
        argument.source,
        targetType,
        argument,
        argument.smartcastStability.description,
        isCastToNotNull,
        session
    )
}

@OptIn(K2Only::class)
private fun ConstraintSystemError.mapConstraintSystemError(
    source: KtSourceElement?,
    qualifiedAccessSource: KtSourceElement?,
    session: FirSession,
    candidate: AbstractCallCandidate<*>,
): List<KtDiagnostic> {
    // This error is always reported as CANNOT_INFER_PARAMETER_TYPE except (!) delegated constructor calls
    //  and `arrayOf` calls transformed to collection literals (including if they themselves originate from collection literals,
    //  see KT-82684)
    fun isUnreportedNotEnoughInformationForTypeParameter(): Boolean {
        return candidate.symbol is FirConstructorSymbol && candidate.callInfo.callSite is FirDelegatedConstructorCall
                || source?.kind == @OptIn(ArrayLiteralResolution::class) KtFakeSourceElementKind.ErrorExpressionForTransformedArrayOf
    }

    val typeContext = session.typeContext

    val diagnostic = when (this) {
        is NewConstraintError -> {
            val position = position.from
            val [argumentExpression, reportOn] =
                when (position) {
                    is ConeArgumentConstraintPosition -> position.argument to null
                    is ConeLambdaArgumentConstraintPosition -> position.lambdaExpression to position.anonymousFunctionReturnExpression?.source
                    is ConeReceiverConstraintPosition -> position.argument to (position.argument.source.takeIf { it?.kind == KtRealSourceElementKind }
                        ?: position.source)
                    // ConeExpectedTypeConstraintPosition is processed below,
                    // all others are reported as NEW_INFERENCE_ERROR instead (see mapSystemHasContradictionError);
                    // About calls from mapInapplicableCandidateError:
                    // - ConeExplicitTypeParameterConstraintPosition is reported as UPPER_BOUND_VIOLATED
                    // (see e.g. testCheckEnhancedUpperBounds)
                    // - ConeFixVariableConstraintPosition is occurred in delegates only,
                    // and reported as DELEGATE_SPECIAL_FUNCTION_NONE_APPLICABLE (see testSuccessfulProvideDelegateLeadsToRedGetValue)
                    // Finally, ConeDeclaredUpperBoundConstraintPosition never occurs here
                    else -> null to null
                }
            val argument = when (position) {
                is ConeLambdaArgumentConstraintPosition -> position.lambda
                else -> argumentExpression
            }

            val typeMismatchDueToNullability = typeContext.isTypeMismatchDueToNullability(lowerConeType, upperConeType)
            argumentExpression?.let {
                return argumentTypeMismatch(
                    source = reportOn ?: it.source ?: source,
                    expectedType = upperConeType.substituteTypeVariableTypes(candidate, typeContext),
                    actualType = lowerConeType.substituteTypeVariableTypes(candidate, typeContext),
                    isMismatchDueToNullability = typeMismatchDueToNullability,
                    parameter = candidate.argumentMapping.entries.find { it.key.expression.unwrapArgument() == argument }?.value?.symbol,
                    candidate = candidate,
                    anonymousFunctionIfReturnExpression = (position as? ConeLambdaArgumentConstraintPosition)?.lambdaExpression,
                    argument = argumentExpression,
                    session = session,
                )
            }

            when (position) {
                is ConeExpectedTypeConstraintPosition -> {
                    val inferredType =
                        if (!lowerConeType.isNullableNothing)
                            lowerConeType
                        else
                            upperConeType.withNullability(nullable = true, typeContext)

                    FirErrors.TYPE_MISMATCH.createOn(
                        qualifiedAccessSource ?: source,
                        upperConeType.substituteTypeVariableTypes(candidate, typeContext),
                        inferredType.substituteTypeVariableTypes(candidate, typeContext),
                        typeMismatchDueToNullability,
                        session
                    )
                }

                else -> null
            }
        }

        is NotEnoughInformationForTypeParameter<*> ->
            if (isUnreportedNotEnoughInformationForTypeParameter()) {
                val lookupTag = this.typeVariable.asCone().typeConstructor.originalTypeParameter?.asCone()
                if (lookupTag != null) {
                    FirErrors.CANNOT_INFER_PARAMETER_TYPE.createOn(
                        source,
                        lookupTag.typeParameterSymbol,
                        session
                    )
                } else null
            } else null

        is InferredEmptyIntersection -> {
            fun AbstractCallCandidate<*>.sourceOfCallToSymbolWith(
                typeVariable: ConeTypeVariable,
            ): KtSourceElement? {
                if (typeVariable !is ConeTypeParameterBasedTypeVariable) return null

                var narrowedSource: KtSourceElement? = null

                callInfo.callSite.accept(object : FirVisitorVoid() {
                    override fun visitElement(element: FirElement) {
                        if (narrowedSource != null) return

                        if (element is FirQualifiedAccessExpression) {
                            val symbol = element.calleeReference.toResolvedCallableSymbol()
                            if (symbol != null && symbol.typeParameterSymbols.contains(typeVariable.typeParameterSymbol)) {
                                narrowedSource = element.calleeReference.source
                                return
                            }
                        }

                        element.acceptChildren(this)
                    }
                }, null)

                return narrowedSource
            }

            val typeVariable = typeVariable.asCone()
            val narrowedSource = candidate.sourceOfCallToSymbolWith(typeVariable)

            @Suppress("UNCHECKED_CAST")
            inferredIntoEmptyIntersection(
                narrowedSource ?: source,
                typeVariable,
                incompatibleTypes as Collection<ConeKotlinType>,
                causingTypes as Collection<ConeKotlinType>,
                kind,
                this is InferredEmptyIntersectionError,
                session,
            )
        }

        is OnlyInputTypesDiagnostic -> {
            FirErrors.TYPE_INFERENCE_ONLY_INPUT_TYPES_ERROR.createOn(
                source,
                (typeVariable as ConeTypeParameterBasedTypeVariable).typeParameterSymbol,
                session
            )
        }

        is AnonymousFunctionBasedMultiLambdaBuilderInferenceRestriction -> {
            val typeParameterSymbol = typeParameter.asCone().typeParameterSymbol
            FirErrors.BUILDER_INFERENCE_MULTI_LAMBDA_RESTRICTION.createOn(
                anonymous.source ?: source,
                typeParameterSymbol.name,
                typeParameterSymbol.containingDeclarationSymbol.memberDeclarationNameOrNull
                    ?: error("containingDeclarationSymbol must have been a member declaration"),
                session
            )
        }

        is MultiLambdaBuilderInferenceRestriction<*> -> shouldNotBeCalled()

        else -> null
    }

    return listOfNotNull(diagnostic)
}

private fun ConeKotlinType.substituteTypeVariableTypes(
    candidate: AbstractCallCandidate<*>,
    typeContext: ConeTypeContext,
): ConeKotlinType {
    val nonErrorSubstitutionMap = candidate.system.asReadOnlyStorage().fixedTypeVariables.filterValues { it !is ConeErrorType }
    val substitutor = typeContext.typeSubstitutorByTypeConstructor(nonErrorSubstitutionMap).asCone()

    return substitutor.substituteOrSelf(this).removeTypeVariableTypes(typeContext, TypeVariableReplacement.ErrorType)
}

private fun ConeKotlinType.substituteTypeParameterTypes(candidate: AbstractCallCandidate<*>, typeContext: ConeInferenceContext): ConeKotlinType =
    candidate.substitutor.substituteOrSelf(this).substituteTypeVariableTypes(candidate, typeContext)

private fun inferredIntoEmptyIntersection(
    source: KtSourceElement?,
    typeVariable: ConeTypeVariable,
    incompatibleTypes: Collection<ConeKotlinType>,
    causingTypes: Collection<ConeKotlinType>,
    kind: EmptyIntersectionTypeKind,
    isError: Boolean,
    session: FirSession
): KtDiagnostic? {
    val typeVariableText =
        (typeVariable.typeConstructor.originalTypeParameter as? ConeTypeParameterLookupTag)?.name?.asString()
            ?: typeVariable.toString()
    val causingTypesText = if (incompatibleTypes == causingTypes) "" else ": ${causingTypes.joinToString()}"
    val factory =
        when {
            !kind.isDefinitelyEmpty -> FirErrors.INFERRED_TYPE_VARIABLE_INTO_POSSIBLE_EMPTY_INTERSECTION
            isError -> FirErrors.INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION.errorFactory
            else -> FirErrors.INFERRED_TYPE_VARIABLE_INTO_EMPTY_INTERSECTION.warningFactory
        }

    return factory.createOn(source, typeVariableText, incompatibleTypes, kind.description, causingTypesText, session)
}

private val NewConstraintError.lowerConeType: ConeKotlinType get() = lowerType.asCone()
private val NewConstraintError.upperConeType: ConeKotlinType get() = upperType.asCone()

private fun ConeSimpleDiagnostic.getFactory(source: KtSourceElement?): KtDiagnosticFactory0 {
    return when (kind) {
        DiagnosticKind.ReturnNotAllowed -> FirErrors.RETURN_NOT_ALLOWED
        DiagnosticKind.NotAFunctionLabel -> FirErrors.NOT_A_FUNCTION_LABEL
        DiagnosticKind.UnresolvedLabel -> FirErrors.UNRESOLVED_LABEL
        DiagnosticKind.AmbiguousLabel -> FirErrors.AMBIGUOUS_LABEL
        DiagnosticKind.LabelNameClash -> FirErrors.LABEL_NAME_CLASH
        DiagnosticKind.NoThis -> FirErrors.NO_THIS
        DiagnosticKind.IllegalConstExpression -> FirErrors.ILLEGAL_CONST_EXPRESSION
        DiagnosticKind.IllegalUnderscore -> FirErrors.ILLEGAL_UNDERSCORE
        DiagnosticKind.DeserializationError -> FirErrors.DESERIALIZATION_ERROR
        DiagnosticKind.InferenceError -> FirErrors.INFERENCE_ERROR
        DiagnosticKind.RecursionInImplicitTypes -> FirErrors.RECURSION_IN_IMPLICIT_TYPES
        DiagnosticKind.Java -> FirErrors.ERROR_FROM_JAVA_RESOLUTION
        DiagnosticKind.SuperNotAllowed -> FirErrors.SUPER_IS_NOT_AN_EXPRESSION
        DiagnosticKind.ExpressionExpected -> when (source?.syntaxId) {
            KotlinSyntaxNodeTypeIds.BINARY_EXPRESSION -> FirErrors.ASSIGNMENT_IN_EXPRESSION_CONTEXT
            KotlinSyntaxNodeTypeIds.FUNCTION -> FirErrors.ANONYMOUS_FUNCTION_WITH_NAME
            KotlinSyntaxNodeTypeIds.WHEN_CONDITION_IN_RANGE, KotlinSyntaxNodeTypeIds.WHEN_CONDITION_IS_PATTERN, KotlinSyntaxNodeTypeIds.WHEN_CONDITION_EXPRESSION ->
                FirErrors.EXPECTED_CONDITION
            else -> FirErrors.EXPRESSION_EXPECTED
        }

        DiagnosticKind.JumpOutsideLoop -> FirErrors.BREAK_OR_CONTINUE_OUTSIDE_A_LOOP
        DiagnosticKind.NotLoopLabel -> FirErrors.NOT_A_LOOP_LABEL
        DiagnosticKind.VariableExpected -> FirErrors.VARIABLE_EXPECTED
        DiagnosticKind.ValueParameterWithNoTypeAnnotation -> FirErrors.VALUE_PARAMETER_WITHOUT_EXPLICIT_TYPE
        DiagnosticKind.IllegalProjectionUsage -> FirErrors.ILLEGAL_PROJECTION_USAGE
        DiagnosticKind.MissingStdlibClass -> FirErrors.MISSING_STDLIB_CLASS
        DiagnosticKind.IntLiteralOutOfRange -> FirErrors.INT_LITERAL_OUT_OF_RANGE
        DiagnosticKind.IntLiteralWithLeadingZeros -> FirErrors.INT_LITERAL_WITH_LEADING_ZEROS
        DiagnosticKind.FloatLiteralOutOfRange -> FirErrors.FLOAT_LITERAL_OUT_OF_RANGE
        DiagnosticKind.WrongLongSuffix -> FirErrors.WRONG_LONG_SUFFIX
        DiagnosticKind.UnsignedNumbersAreNotPresent -> FirErrors.UNSIGNED_LITERAL_WITHOUT_DECLARATIONS_ON_CLASSPATH
        DiagnosticKind.IncorrectCharacterLiteral -> FirErrors.INCORRECT_CHARACTER_LITERAL
        DiagnosticKind.EmptyCharacterLiteral -> FirErrors.EMPTY_CHARACTER_LITERAL
        DiagnosticKind.TooManyCharactersInCharacterLiteral -> FirErrors.TOO_MANY_CHARACTERS_IN_CHARACTER_LITERAL
        DiagnosticKind.IllegalEscape -> FirErrors.ILLEGAL_ESCAPE
        DiagnosticKind.RecursiveTypealiasExpansion -> FirErrors.RECURSIVE_TYPEALIAS_EXPANSION
        DiagnosticKind.LoopInSupertype -> FirErrors.CYCLIC_INHERITANCE_HIERARCHY
        DiagnosticKind.IllegalSelector -> FirErrors.ILLEGAL_SELECTOR
        DiagnosticKind.NoReceiverAllowed -> FirErrors.NO_RECEIVER_ALLOWED
        DiagnosticKind.IsEnumEntry -> FirErrors.IS_ENUM_ENTRY
        DiagnosticKind.EnumEntryAsType -> FirErrors.ENUM_ENTRY_AS_TYPE
        DiagnosticKind.NotASupertype -> FirErrors.NOT_A_SUPERTYPE
        DiagnosticKind.SuperNotAvailable -> FirErrors.SUPER_NOT_AVAILABLE
        DiagnosticKind.AnnotationInWhereClause -> FirErrors.ANNOTATION_IN_WHERE_CLAUSE_ERROR
        DiagnosticKind.MultipleAnnotationWithAllTarget -> FirErrors.INAPPLICABLE_ALL_TARGET_IN_MULTI_ANNOTATION
        DiagnosticKind.UnderscoreWithoutRenamingInDestructuring -> FirErrors.NAME_BASED_DESTRUCTURING_UNDERSCORE_WITHOUT_RENAMING
        DiagnosticKind.UnresolvedSupertype,
        DiagnosticKind.UnresolvedExpandedType,
        DiagnosticKind.Other,
            -> FirErrors.OTHER_ERROR
    }
}

private fun FirSession.toDiagnosticContext(): DiagnosticContext {
    // Data class is required to preserve structural equality of KtDiagnostics, TODO: KT-91957
    data class SessionWrapper(
        override val session: FirSession
    ) : DiagnosticContext, SessionHolder {
        override val languageVersionSettings: LanguageVersionSettings
            get() = session.languageVersionSettings

        override val containingFile: KtSourceFile? get() = null

        override val parseTreeKind: ParseTreeKind
            get() = session.parseTreeKind

        override fun isDiagnosticSuppressed(diagnostic: KtDiagnostic): Boolean = false
    }

    return SessionWrapper(this)
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun KtDiagnosticFactory0.createOn(
    element: KtSourceElement?,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, positioningStrategyKind, session.toDiagnosticContext())
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun <A> KtDiagnosticFactory1<A>.createOn(
    element: KtSourceElement?,
    a: A,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, a, positioningStrategyKind, session.toDiagnosticContext())
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun <A, B> KtDiagnosticFactory2<A, B>.createOn(
    element: KtSourceElement?,
    a: A,
    b: B,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, a, b, positioningStrategyKind, session.toDiagnosticContext())
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun <A, B, C> KtDiagnosticFactory3<A, B, C>.createOn(
    element: KtSourceElement?,
    a: A,
    b: B,
    c: C,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, a, b, c, positioningStrategyKind, session.toDiagnosticContext())
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun <A, B, C, D> KtDiagnosticFactory4<A, B, C, D>.createOn(
    element: KtSourceElement?,
    a: A,
    b: B,
    c: C,
    d: D,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, a, b, c, d, positioningStrategyKind, session.toDiagnosticContext())
}

@OptIn(InternalDiagnosticFactoryMethod::class)
internal fun <A, B, C, D, E> KtDiagnosticFactory5<A, B, C, D, E>.createOn(
    element: KtSourceElement?,
    a: A,
    b: B,
    c: C,
    d: D,
    e: E,
    session: FirSession,
    positioningStrategyKind: PositioningStrategyKind? = null,
): KtDiagnostic? {
    return onOrFallback(element, a, b, c, d, e, positioningStrategyKind, session.toDiagnosticContext())
}
