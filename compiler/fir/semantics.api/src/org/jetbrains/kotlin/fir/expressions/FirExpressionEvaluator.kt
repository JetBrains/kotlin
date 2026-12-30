/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.expressions

import org.jetbrains.kotlin.AbstractKtSourceElement
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.contracts.description.LogicOperationKind
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.FirEvaluatorResult.*
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.declarations.FirVariable
import org.jetbrains.kotlin.fir.declarations.isArrayOfOrArrayDotOfFunction
import org.jetbrains.kotlin.fir.declarations.unwrapArgumentsOfArrayOfCall
import org.jetbrains.kotlin.fir.declarations.utils.evaluatedInitializer
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.declarations.utils.isStatic
import org.jetbrains.kotlin.fir.declarations.utils.modality
import org.jetbrains.kotlin.fir.expressions.builder.*
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.references.FirResolvedCallableReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.references.resolved
import org.jetbrains.kotlin.fir.references.symbol
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.isSubtypeOf
import org.jetbrains.kotlin.fir.visitors.FirVisitor
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.resolve.constants.evaluate.CompileTimeType
import org.jetbrains.kotlin.resolve.constants.evaluate.canEvalOp
import org.jetbrains.kotlin.resolve.constants.evaluate.evalBinaryOp
import org.jetbrains.kotlin.resolve.constants.evaluate.evalUnaryOp
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.exceptions.rethrowIntellijPlatformExceptionIfNeeded

@RequiresOptIn(
    "Internal FirExpressionEvaluator API. Should be avoided because it can be changed or dropped anytime. " +
            "Consider using `evaluatePropertyInitializer` or `evaluateAnnotationArguments` instead."
)
annotation class PrivateConstantEvaluatorAPI

object FirExpressionEvaluator {
    /**
     * During constant evaluation, we can go from kotlin world to java world and back (see the example)
     *
     * Java constants are evaluated using PSI evaluator, which knows nothing about this particular class and no context is provided
     *   to its entrypoint. So we should somehow track cases of recursion without any context
     *
     * Since [EvaluationVisitor] should be side-effect free, we can't write anything directly in the tree, so it was decided
     *   to collect the list of properties which were already checked on the constant evaluator path in the thread-local list.
     *   So when the execution comes back to kotlin after java, this context will be preserved
     * ```
     * // FILE: Bar.java
     * public class Bar {
     *     public static final int BAR = TestKt.recursion2 + 1;
     * }
     *
     * // FILE: Test.kt
     * const val a = recursion1 + 1
     *
     * const val recursion1 = Bar.BAR + 1
     * const val recursion2 = recursion1 + 1
     * ```
     *
     * This property cannot be converted into a non-thread-local as we cannot control the entire stack of the call.
     * For instance, we may jump through a Java class, so there is no other way to restore the previous stack.
     * [evaluatedInitializer][org.jetbrains.kotlin.fir.declarations.utils.evaluatedInitializer]
     * cannot be used for this purpose as the
     * [CONSTANT_EVALUATION][org.jetbrains.kotlin.fir.declarations.FirResolvePhase.CONSTANT_EVALUATION]
     * is non-jumping phase, so it cannot modify unrelated declarations.
     *
     * Code example:
     * ```
     * // FILE: KotlinClass.kt
     * class KotlinClass {
     *   companion object {
     *     const val foo: Int = JavaClass.javaField + 1
     *     const val bar: Int = foo + 1
     *   }
     * }
     *
     * // FILE: JavaClass.java
     * public class JavaClass {
     *     public static int javaField = KotlinClass.bar + 1;
     * }
     * ```
     */
    private val visitedCallables: ThreadLocal<HashSet<FirCallableSymbol<*>>> = ThreadLocal.withInitial(::hashSetOf)

    fun evaluatePropertyInitializer(property: FirProperty, session: FirSession, firFile: FirFile? = null): FirEvaluatorResult? {
        property.evaluatedInitializer?.let { return it }
        if (!property.isConst) {
            return null
        }

        return evaluateVariableValue(
            property,
            session,
            firFile,
            isAllowedType = { canBeUsedForConstVal() },
            value = { initializer }
        )
    }

    fun evaluateParameterDefaultValue(parameter: FirValueParameter, session: FirSession, firFile: FirFile? = null): FirEvaluatorResult? {
        return evaluateVariableValue(
            parameter,
            session,
            firFile,
            { true },
            { defaultValue }
        )
    }

    private inline fun <T : FirVariable> evaluateVariableValue(
        variable: T,
        session: FirSession,
        firFile: FirFile?,
        isAllowedType: ConeKotlinType.() -> Boolean,
        value: T.() -> FirExpression?,
    ): FirEvaluatorResult? {
        val type = variable.returnTypeRef.coneTypeOrNull?.fullyExpandedType(session)
        if (type == null || type is ConeErrorType || !type.isAllowedType()) {
            return null
        }

        val initializer = variable.value()
        if (initializer == null || !initializer.canBeEvaluated()) {
            return null
        }

        return initializer.evaluateAndAdjustType(session, firFile, variable)
    }

    fun evaluateAnnotationArguments(annotation: FirAnnotation, session: FirSession, firFile: FirFile? = null): Map<Name, FirEvaluatorResult> {
        val argumentMapping = annotation.argumentMapping.mapping
        val parameters = (annotation as? FirAnnotationCall)?.resolvedArgumentMapping?.values?.associate { it.name to it } ?: emptyMap()

        return argumentMapping.mapValues { [name, expression] ->
            expression.evaluateAndAdjustType(session, firFile, parameters[name])
        }
    }

    @PrivateConstantEvaluatorAPI
    fun evaluateExpression(expression: FirExpression, session: FirSession): FirEvaluatorResult? {
        if (!expression.canBeEvaluated()) return null
        return expression.evaluate(session, calledOnCheckerStage = true)
    }

    private fun FirExpression?.canBeEvaluated(): Boolean {
        return this != null && this !is FirLazyExpression && hasResolvedType
    }

    private fun FirExpression.evaluate(session: FirSession, firFile: FirFile? = null, calledOnCheckerStage: Boolean): FirEvaluatorResult {
        val visitor = EvaluationVisitor(session, firFile, calledOnCheckerStage)
        return this.accept(visitor, null)
    }

    private fun FirExpression.evaluateAndAdjustType(
        session: FirSession, firFile: FirFile? = null, variable: FirVariable?,
    ): FirEvaluatorResult {
        val evaluated = this.evaluate(session, firFile, calledOnCheckerStage = false)
        val expression = evaluated.resultOrNull<FirLiteralExpression>() ?: return evaluated

        // Convert literal expression to the variable's type
        val expectedType = variable?.returnTypeRef?.coneType ?: return evaluated
        val resultWithAdjustedType = withSession(session) {
            expression.value.adjustTypeAndConvertToResult(expression, expectedType)
        }
        return resultWithAdjustedType as? Evaluated ?: evaluated
    }

    private inline fun <T> FirCallableSymbol<*>.visit(block: () -> T): T {
        val visited = visitedCallables.get()
        visited.add(this)
        return try {
            block()
        } finally {
            visited.remove(this)
            if (visited.isEmpty()) {
                // to avoid keeping large empty collections in memory
                visitedCallables.remove()
            }
        }
    }

    private fun FirCallableSymbol<*>.wasVisited(): Boolean = this in visitedCallables.get()

    private class EvaluationVisitor(
        override val session: FirSession,
        private val firFile: FirFile? = null,
        private val calledOnCheckerStage: Boolean = false,
    ) : FirVisitor<FirEvaluatorResult, Nothing?>(), SessionHolder {
        private inline fun <reified T : FirElement> evaluateOr(element: FirElement?, action: (NotEvaluated) -> Nothing): T {
            val result = element?.accept(this, null) ?: NotConst(element?.source)
            when {
                result is NotEvaluated -> action(result)
                (result as Evaluated).result !is T -> action(NotConst(element?.source))
                else -> return result.result as T
            }
        }

        /**
         * Imagine some argument in the named form for some vararg parameter:
         * `MyAnno(myVarargParam = arrayOf("42"))`.
         *
         * If we just do nothing, the representation of this argument will be: `varargExpr(spread(["42"]))`.
         * This is a complex structure, easy to mistreat, especially if in the end goal is to obtain the list of
         * passed arguments (in this case, `"42"`).
         *
         * Therefore, here we inline the array/vararg contents of spread arguments:
         * `varargExpr(spread(["42"]))` becomes `varargExpr("42")`.
         * Similarly, `arrayOf(*[1, 2, 3])` is inlined to `[1, 2, 3]`.
         */
        private inline fun evaluateVarargOr(
            arguments: List<FirExpression>,
            action: (NotEvaluated) -> Nothing,
        ): List<FirExpression> {
            return buildList {
                for (argument in arguments) {
                    when (val result = evaluateOr<FirExpression>(argument, action)) {
                        is FirSpreadArgumentExpression -> {
                            when (val inner = result.expression) {
                                // the function is applied after arguments are already evaluated,
                                // so inner.arguments have already flat structure
                                is FirCollectionLiteral -> addAll(inner.arguments)
                                else -> add(result)
                            }
                        }
                        else -> add(result)
                    }
                }
            }
        }

        override fun visitElement(element: FirElement, data: Nothing?): FirEvaluatorResult {
            return NotConst(element.source)
        }

        override fun visitErrorExpression(errorExpression: FirErrorExpression, data: Nothing?): FirEvaluatorResult {
            // Error expression already signalizes about some problem, and later we will report some diagnostic.
            // Depending on the context, we can count this as valid or as error expression.
            // So we delegate the final decision to the caller.
            return ResolutionError(errorExpression.source)
        }

        override fun visitLiteralExpression(literalExpression: FirLiteralExpression, data: Nothing?): FirEvaluatorResult {
            // Copy the literal to cast the value to the correct type
            return literalExpression.copy(literalExpression).wrap()
        }

        override fun visitThisReceiverExpression(thisReceiverExpression: FirThisReceiverExpression, data: Nothing?): FirEvaluatorResult {
            val classSymbol = thisReceiverExpression.calleeReference.boundSymbol as? FirClassSymbol
            if (classSymbol?.classKind == ClassKind.OBJECT) return thisReceiverExpression.wrap()
            return NotConst(thisReceiverExpression.source)
        }

        override fun visitQualifiedAccessExpression(
            qualifiedAccessExpression: FirQualifiedAccessExpression, data: Nothing?,
        ): FirEvaluatorResult {
            val expressionType = qualifiedAccessExpression.getExpandedType()
            if (expressionType.isReflectFunctionType(session) || expressionType.isKProperty(session) || expressionType.isKMutableProperty(session)) {
                // Ignore the result of evaluation, it will not be used. We just want to check that the receiver is a constant expression.
                qualifiedAccessExpression.dispatchReceiver?.let { receiver -> evaluateOr<FirElement>(receiver) { return it } }
            }

            return qualifiedAccessExpression.calleeReference.resolved.wrap()
        }

        override fun visitCallableReferenceAccess(callableReferenceAccess: FirCallableReferenceAccess, data: Nothing?): FirEvaluatorResult {
            return visitQualifiedAccessExpression(callableReferenceAccess, data)
        }

        override fun visitResolvedNamedReference(resolvedNamedReference: FirResolvedNamedReference, data: Nothing?): FirEvaluatorResult {
            return resolvedNamedReference.wrap()
        }

        override fun visitResolvedQualifier(resolvedQualifier: FirResolvedQualifier, data: Nothing?): FirEvaluatorResult {
            return resolvedQualifier.wrap()
        }

        override fun visitErrorResolvedQualifier(errorResolvedQualifier: FirErrorResolvedQualifier, data: Nothing?): FirEvaluatorResult {
            return errorResolvedQualifier.wrap()
        }

        override fun visitWhenExpression(whenExpression: FirWhenExpression, data: Nothing?): FirEvaluatorResult {
            return ControlFlowNotSupportedError(whenExpression.source)
        }

        override fun visitGetClassCall(getClassCall: FirGetClassCall, data: Nothing?): FirEvaluatorResult {
            val argument = getClassCall.argument
            var coneType = argument.getExpandedType()

            val argumentIsError = coneType is ConeErrorType

            if (!argumentIsError) {
                while (coneType.classId == StandardClassIds.Array)
                    coneType = (coneType.lowerBoundIfFlexible().typeArguments.first() as? ConeKotlinTypeProjection)?.type ?: break
            }

            return when {
                coneType is ConeTypeParameterType -> KClassLiteralOfTypeParameterError(getClassCall.source)

                // The last condition is not only to avoid reporting of ARGUMENT_IS_NOT_CONST when there is
                //  already UNRESOLVED_REFERENCE, but actually required for KAPT to work on unresolved
                //  class literals.
                argument is FirResolvedQualifier || argument is FirClassReferenceExpression || argumentIsError -> getClassCall.wrap()
                else -> NotKClassLiteral(getClassCall.source)
            }
        }

        override fun visitArgumentList(argumentList: FirArgumentList, data: Nothing?): FirEvaluatorResult {
            return when (argumentList) {
                is FirResolvedArgumentList -> buildResolvedArgumentList(
                    argumentList.originalArgumentList,
                    argumentList.mapping.mapKeysTo(LinkedHashMap()) { evaluateOr(it.key) { return it } },
                )
                else -> buildArgumentList {
                    source = argumentList.source
                    arguments.addAll(argumentList.arguments.map { evaluateOr(it) { return it } })
                }
            }.wrap()
        }

        override fun visitNamedArgumentExpression(namedArgumentExpression: FirNamedArgumentExpression, data: Nothing?): FirEvaluatorResult {
            return buildNamedArgumentExpression {
                source = namedArgumentExpression.source
                annotations.addAll(namedArgumentExpression.annotations)
                expression = evaluateOr<FirExpression>(namedArgumentExpression.expression) { return it }
                isSpread = namedArgumentExpression.isSpread
                name = namedArgumentExpression.name
            }.wrap()
        }

        @OptIn(UnresolvedExpressionTypeAccess::class)
        override fun visitCollectionLiteral(collectionLiteral: FirCollectionLiteral, data: Nothing?): FirEvaluatorResult {
            return buildCollectionLiteral {
                source = collectionLiteral.source
                coneTypeOrNull = collectionLiteral.coneTypeOrNull
                annotations.addAll(collectionLiteral.annotations)
                argumentList = buildArgumentList {
                    arguments.addAll(evaluateVarargOr(collectionLiteral.argumentList.arguments) { return it })
                }
            }.wrap()
        }

        @OptIn(UnresolvedExpressionTypeAccess::class)
        override fun visitVarargArgumentsExpression(varargArgumentsExpression: FirVarargArgumentsExpression, data: Nothing?): FirEvaluatorResult {
            return buildVarargArgumentsExpression {
                source = varargArgumentsExpression.source
                coneTypeOrNull = varargArgumentsExpression.coneTypeOrNull
                annotations.addAll(varargArgumentsExpression.annotations)
                arguments.addAll(evaluateVarargOr(varargArgumentsExpression.arguments) { return it })
                coneElementTypeOrNull = varargArgumentsExpression.coneElementTypeOrNull
            }.wrap()
        }

        override fun visitSpreadArgumentExpression(spreadArgumentExpression: FirSpreadArgumentExpression, data: Nothing?): FirEvaluatorResult {
            return buildSpreadArgumentExpression {
                source = spreadArgumentExpression.source
                annotations.addAll(spreadArgumentExpression.annotations)
                expression = evaluateOr(spreadArgumentExpression.expression) { return it }
            }.wrap()
        }

        override fun visitPropertyAccessExpression(propertyAccessExpression: FirPropertyAccessExpression, data: Nothing?): FirEvaluatorResult {
            val propertySymbol = propertyAccessExpression.calleeReference.toResolvedCallableSymbol()
            // Null symbol means some error occurred.
            // We use the same logic as in `visitErrorExpression`.
            // Better to report "UNRESOLVED_REFERENCE" later than some "NOT_CONST" diagnostic right now.
                ?: return ResolutionError(propertyAccessExpression.source)

            if (propertySymbol.wasVisited()) {
                return RecursionInInitializer(propertyAccessExpression.source)
            }

            fun evaluateWithSourceCopy(initializer: FirExpression?): FirEvaluatorResult = propertySymbol.visit {
                // We need a copy here to copy a source of the original expression
                if (initializer is FirLiteralExpression) {
                    initializer.copy(propertyAccessExpression).wrap()
                } else {
                    val evaluatedResult = evaluateOr<FirLiteralExpression>(initializer) {
                        // Additional copy is required to set a proper source if the result is an error
                        return it.copy(propertyAccessExpression)
                    }
                    evaluatedResult.copy(propertyAccessExpression).wrap()
                }
            }

            return when (propertySymbol) {
                is FirPropertySymbol -> {
                    val validation = validate(propertySymbol, propertyAccessExpression)
                    if (validation != null) return validation

                    val isConstWithoutInitializer = propertySymbol.isCompileTimeBuiltinProperty()

                    when {
                        isConstWithoutInitializer -> when {
                            propertySymbol.callableId?.isStringLength == true || propertySymbol.callableId?.isCharCode == true -> {
                                val unaryArg = evaluateOr<FirExpression>(propertyAccessExpression.explicitReceiver) { return it }
                                val argType = propertySymbol.receiverType() ?: return NotConst(propertyAccessExpression.source)
                                evaluateUnary(unaryArg, argType, propertySymbol.callableId!!, propertyAccessExpression.source)
                                    .adjustTypeAndConvertToResult(propertyAccessExpression)
                            }

                            // The `name` property will be evaluated only for `Enum` and `KCallable` objects.
                            // All other objects receive the default treatment.
                            propertySymbol.callableId?.callableName == StandardNames.NAME -> {
                                val result = evaluateOr<FirElement>(propertyAccessExpression.explicitReceiver) { return it }
                                fun evaluateName(symbol: FirBasedSymbol<*>?): FirEvaluatorResult {
                                    val name = when (symbol) {
                                        is FirConstructorSymbol -> SpecialNames.INIT.asString()
                                        is FirCallableSymbol<*> -> symbol.name.asString()
                                        else -> return NotConst(propertyAccessExpression.source)
                                    }
                                    return name.toConstExpression(ConstantValueKind.String, propertyAccessExpression).wrap()
                                }

                                when (result) {
                                    is FirPropertyAccessExpression -> evaluateName(result.calleeReference.symbol)
                                    is FirResolvedCallableReference -> evaluateName(result.resolvedSymbol)
                                    else -> NotConst(propertyAccessExpression.source)
                                }
                            }
                            else -> NotConst(propertyAccessExpression.source)
                        }
                        propertySymbol.isConst -> {
                            // Return only Evaluated value. For errors, we want to do it again to make it more precise.
                            propertySymbol.fir.evaluatedInitializer
                                ?.takeIf { it is Evaluated || !calledOnCheckerStage }
                                ?.copy(propertyAccessExpression)
                                ?.let { return it }
                            evaluateWithSourceCopy(propertySymbol.resolvedInitializer)
                        }
                        else -> NotConst(propertyAccessExpression.source)
                    }
                }
                is FirFieldSymbol -> {
                    if (!propertySymbol.isStatic || propertySymbol.modality != Modality.FINAL || !propertySymbol.hasConstantInitializer) {
                        return NotConst(propertyAccessExpression.source)
                    }
                    evaluateWithSourceCopy(propertySymbol.resolvedInitializer).apply {
                        session.inlineConstTracker.report(propertySymbol.fir, firFile, this)
                    }
                }
                is FirEnumEntrySymbol -> propertyAccessExpression.wrap()
                else -> NotConst(propertyAccessExpression.source)
            }
        }

        private fun validate(propertySymbol: FirPropertySymbol, propertyAccessExpression: FirPropertyAccessExpression): NotEvaluated? {
            // Check for the resolved type. In case of cyclic resolution error, we will get an exception from `getReferencedClassSymbol`.
            if (propertySymbol.fir.returnTypeRef !is FirResolvedTypeRef) return NotConst(propertyAccessExpression.source)

            val classKindOfParent = (propertySymbol.getReferencedClassSymbol(session) as? FirRegularClassSymbol)?.classKind
            if (classKindOfParent == ClassKind.ENUM_CLASS) return EnumNotConst(propertyAccessExpression.source)

            val isConstWithoutInitializer = propertySymbol.isCompileTimeBuiltinProperty()

            return when {
                propertySymbol is FirLocalPropertySymbol -> NotConstValInConstExpression(propertyAccessExpression.source)
                propertyAccessExpression.getExpandedType().classId == StandardClassIds.KClass -> NotKClassLiteral(propertyAccessExpression.source)
                isConstWithoutInitializer -> when {
                    propertySymbol.callableId?.isStringLength == true || propertySymbol.callableId?.isCharCode == true -> null
                    propertySymbol.callableId?.callableName == StandardNames.NAME -> null
                    else -> NotConst(propertyAccessExpression.source)
                }
                propertySymbol.isConst -> {
                    // even if called on CONSTANT_EVALUATION, it's safe to call resolvedInitializer, as intializers of const vals
                    // are resolved at previous IMPLICIT_TYPES_BODY_RESOLVE phase
                    if (propertySymbol.resolvedInitializer == null) return ResolutionError(propertyAccessExpression.source)

                    val receivers = listOf(propertyAccessExpression.dispatchReceiver, propertyAccessExpression.extensionReceiver)
                    if (receivers.count { it != null } == 2) return NotConst(propertyAccessExpression.source)

                    // We are not interested in the result, but we must check the receivers anyway
                    receivers.filterNotNull().forEach { receiver -> evaluateOr<FirElement>(receiver) { return it } }

                    null
                }
                !calledOnCheckerStage -> NotConst(propertyAccessExpression.source)
                // if it called at checkers stage it's safe to call resolvedInitializer
                // even if it will trigger BODY_RESOLVE phase, we don't violate phase contracts
                propertySymbol.resolvedInitializer is FirLiteralExpression -> when {
                    propertySymbol.isVal -> NotConstValInConstExpression(propertyAccessExpression.source)
                    else -> NotConst(propertyAccessExpression.source)
                }
                propertySymbol.resolvedInitializer is FirGetClassCall -> NotKClassLiteral(propertyAccessExpression.source)
                else -> NotConst(propertyAccessExpression.source)
            }
        }

        override fun visitFunctionCall(functionCall: FirFunctionCall, data: Nothing?): FirEvaluatorResult {
            val calleeReference = functionCall.calleeReference
            if (calleeReference !is FirResolvedNamedReference) return NotConst(functionCall.source)
            if (functionCall.getExpandedType().classId == StandardClassIds.KClass) return NotKClassLiteral(functionCall.source)

            return when (val symbol = calleeReference.resolvedSymbol) {
                is FirNamedFunctionSymbol -> visitNamedFunction(functionCall, symbol)
                is FirConstructorSymbol -> visitConstructorCall(functionCall)
                else -> NotConst(functionCall.source)
            }
        }

        /**
         * When [LanguageFeature.CollectionLiteralsBasedAnnotationResolution] is used,
         * it is a task of constant evaluator to transform `arrayOf` family to collection literals.
         */
        private fun visitArrayOfCall(functionCall: FirFunctionCall): FirEvaluatorResult {
            if (useArrayLiteralResolution()) return NotConst(functionCall.source)

            // vararg argument needs to be flattened
            val flatArguments = functionCall.unwrapArgumentsOfArrayOfCall()
            return buildCollectionLiteral {
                source = functionCall.source
                coneTypeOrNull = functionCall.resolvedType
                annotations.addAll(functionCall.annotations)
                argumentList = buildArgumentList {
                    arguments.addAll(evaluateVarargOr(flatArguments) { return it })
                }
            }.wrap()
        }

        private fun visitNamedFunction(functionCall: FirFunctionCall, symbol: FirNamedFunctionSymbol): FirEvaluatorResult {
            if (symbol.isArrayOfOrArrayDotOfFunction()) return visitArrayOfCall(functionCall)
            if (!functionCall.isCompileTimeBuiltinCall()) return NotConst(functionCall.source)

            val receivers = listOfNotNull(functionCall.dispatchReceiver, functionCall.extensionReceiver)
            val evaluatedArgs = receivers.plus(functionCall.arguments).map {
                if (!it.hasAllowedCompileTimeType()) return NotConst(it.source)
                evaluateOr<FirLiteralExpression>(it) { return it }
            }

            return when (evaluatedArgs.size) {
                1 -> {
                    val argType = symbol.receiverType()
                        ?: symbol.firstValueParameterType()
                        ?: return NotConst(functionCall.source)
                    evaluateUnary(evaluatedArgs[0], argType, symbol.callableId, functionCall.source)
                        .adjustTypeAndConvertToResult(functionCall)
                }
                2 -> {
                    val leftType = symbol.receiverType() ?: return NotConst(functionCall.source)
                    val rightType = symbol.firstValueParameterType() ?: return NotConst(functionCall.source)
                    evaluateBinary(evaluatedArgs[0], leftType, symbol.callableId, evaluatedArgs[1], rightType, functionCall.source)
                        .adjustTypeAndConvertToResult(functionCall)
                }
                else -> NotConst(functionCall.source)
            }
        }

        @OptIn(UnresolvedExpressionTypeAccess::class)
        private fun visitConstructorCall(constructorCall: FirFunctionCall): FirEvaluatorResult {
            val type = constructorCall.resolvedType.fullyExpandedType().lowerBoundIfFlexible()
            when {
                type.toRegularClassSymbol()?.classKind == ClassKind.ANNOTATION_CLASS -> {
                    val evaluatedArgs = evaluateOr<FirResolvedArgumentList>(constructorCall.argumentList) { return it }
                    return buildFunctionCall {
                        coneTypeOrNull = constructorCall.coneTypeOrNull
                        annotations.addAll(constructorCall.annotations)
                        typeArguments.addAll(constructorCall.typeArguments)
                        source = constructorCall.source
                        nonFatalDiagnostics.addAll(constructorCall.nonFatalDiagnostics)
                        argumentList = evaluatedArgs
                        calleeReference = constructorCall.calleeReference
                        origin = constructorCall.origin
                    }.wrap()
                }
                type.isUnsignedType -> {
                    val valueArg = constructorCall.arguments.singleOrNull() ?: return NotConst(constructorCall.source)
                    val argument = (evaluateOr<FirLiteralExpression>(valueArg) { return it }).value
                    return argument.adjustTypeAndConvertToResult(constructorCall)
                }
                else -> return NotConst(constructorCall.source)
            }
        }

        override fun visitIntegerLiteralOperatorCall(
            integerLiteralOperatorCall: FirIntegerLiteralOperatorCall,
            data: Nothing?,
        ): FirEvaluatorResult {
            return visitFunctionCall(integerLiteralOperatorCall, data)
        }

        override fun visitComparisonExpression(comparisonExpression: FirComparisonExpression, data: Nothing?): FirEvaluatorResult {
            val compareToCall = comparisonExpression.compareToCall
            val evaluated = evaluateOr<FirLiteralExpression>(compareToCall) { return it }
            val floatingPointOperands = evaluateFloatingPointOperandsOrNull(compareToCall)
            val compareToResult = if (floatingPointOperands != null) {
                val (left, right) = floatingPointOperands
                when (comparisonExpression.operation) {
                    FirOperation.LT -> left < right
                    FirOperation.LT_EQ -> left <= right
                    FirOperation.GT -> left > right
                    FirOperation.GT_EQ -> left >= right
                    else -> return NotConst(comparisonExpression.source)
                }
            } else {
                val intResult = evaluated.value as? Int ?: return NotConst(comparisonExpression.source)
                when (comparisonExpression.operation) {
                    FirOperation.LT -> intResult < 0
                    FirOperation.LT_EQ -> intResult <= 0
                    FirOperation.GT -> intResult > 0
                    FirOperation.GT_EQ -> intResult >= 0
                    else -> return NotConst(comparisonExpression.source)
                }
            }
            return compareToResult.toConstExpression(ConstantValueKind.Boolean, comparisonExpression).wrap()
        }

        /**
         * `compareTo` of `Float` and `Double` uses total order, where `NaN` is greater than any other value and `-0.0` is less
         * than `0.0`, while comparison operators on these types follow IEEE 754.
         *
         * If at least one operand of [compareToCall] is floating-point, returns the values of both operands converted to `Double`
         * (which preserves the result of IEEE 754 comparison for `Float` operands), so the caller can compare them directly.
         * Otherwise, returns `null`.
         */
        private fun evaluateFloatingPointOperandsOrNull(compareToCall: FirFunctionCall): Pair<Double, Double>? {
            val receiver = compareToCall.dispatchReceiver ?: return null
            val argument = compareToCall.arguments.singleOrNull() ?: return null
            if (!receiver.hasFloatingPointType() && !argument.hasFloatingPointType()) return null
            val left = evaluateOr<FirLiteralExpression>(receiver) { return null }.value as? Number ?: return null
            val right = evaluateOr<FirLiteralExpression>(argument) { return null }.value as? Number ?: return null
            return left.toDouble() to right.toDouble()
        }

        override fun visitEqualityOperatorCall(equalityOperatorCall: FirEqualityOperatorCall, data: Nothing?): FirEvaluatorResult {
            if (equalityOperatorCall.operation == FirOperation.IDENTITY || equalityOperatorCall.operation == FirOperation.NOT_IDENTITY) {
                return NotConst(equalityOperatorCall.source)
            }

            val evaluatedArgs = equalityOperatorCall.arguments.map {
                if (!it.hasAllowedCompileTimeType() || (!intrinsicConstEvaluationEnabled && it.getExpandedType().isUnsignedType)) {
                    return NotConst(it.source)
                }
                evaluateOr<FirLiteralExpression>(it) { return it }
            }
            if (evaluatedArgs.size != 2) return NotConst(equalityOperatorCall.source)
            val opr1 = evaluatedArgs[0]
            val opr2 = evaluatedArgs[1]

            val result = when (equalityOperatorCall.operation) {
                FirOperation.EQ -> constantValuesEqual(opr1.value, opr2.value)
                FirOperation.NOT_EQ -> !constantValuesEqual(opr1.value, opr2.value)
                else -> return NotConst(equalityOperatorCall.source)
            }

            return result.toConstExpression(ConstantValueKind.Boolean, equalityOperatorCall).wrap()
        }

        override fun visitBooleanOperatorExpression(booleanOperatorExpression: FirBooleanOperatorExpression, data: Nothing?): FirEvaluatorResult {
            if (!booleanOperatorExpression.leftOperand.resolvedType.isBoolean) {
                return NotConst(booleanOperatorExpression.leftOperand.source)
            }

            if (!booleanOperatorExpression.rightOperand.resolvedType.isBoolean) {
                return NotConst(booleanOperatorExpression.rightOperand.source)
            }

            val left = evaluateOr<FirLiteralExpression>(booleanOperatorExpression.leftOperand) { return it }
            val right = evaluateOr<FirLiteralExpression>(booleanOperatorExpression.rightOperand) { return it }

            val leftBoolean = left.value as? Boolean ?: return NotConst(left.source)
            val rightBoolean = right.value as? Boolean ?: return NotConst(right.source)
            val result = when (booleanOperatorExpression.kind) {
                LogicOperationKind.AND -> leftBoolean && rightBoolean
                LogicOperationKind.OR -> leftBoolean || rightBoolean
            }

            return result.toConstExpression(ConstantValueKind.Boolean, booleanOperatorExpression).wrap()
        }

        override fun visitStringConcatenationCall(stringConcatenationCall: FirStringConcatenationCall, data: Nothing?): FirEvaluatorResult {
            val strings = stringConcatenationCall.arguments.map {
                // `null` is allowed
                if (!it.isNullLiteral && !it.hasAllowedCompileTimeType()) return NotConst(it.source)
                evaluateOr<FirLiteralExpression>(it) { return it }
            }
            val result = strings.joinToString(separator = "") { it.value.toString() }
            return result.toConstExpression(ConstantValueKind.String, stringConcatenationCall).wrap()
        }

        override fun visitTypeOperatorCall(typeOperatorCall: FirTypeOperatorCall, data: Nothing?): FirEvaluatorResult {
            if (typeOperatorCall.operation != FirOperation.AS) return NotConst(typeOperatorCall.source)
            val result = evaluateOr<FirLiteralExpression>(typeOperatorCall.argument) { return it }
            if (result.resolvedType.isSubtypeOf(typeOperatorCall.resolvedType)) {
                return result.wrap()
            }
            return NotConst(typeOperatorCall.source)
        }

        override fun visitEnumEntryDeserializedAccessExpression(
            enumEntryDeserializedAccessExpression: FirEnumEntryDeserializedAccessExpression,
            data: Nothing?,
        ): FirEvaluatorResult {
            return enumEntryDeserializedAccessExpression.wrap()
        }

        override fun visitClassReferenceExpression(
            classReferenceExpression: FirClassReferenceExpression,
            data: Nothing?,
        ): FirEvaluatorResult {
            return classReferenceExpression.wrap()
        }

        override fun visitAnnotationCall(annotationCall: FirAnnotationCall, data: Nothing?): FirEvaluatorResult {
            return visitAnnotation(annotationCall, data)
        }

        override fun visitAnnotation(annotation: FirAnnotation, data: Nothing?): FirEvaluatorResult {
            val mapping = annotation.argumentMapping.mapping
            if (mapping.isEmpty()) return annotation.wrap()
            val evaluatedMapping = mutableMapOf<Name, FirExpression>()
            for ([name, expression] in mapping) {
                evaluatedMapping[name] = evaluateOr<FirExpression>(expression) { return it }
            }
            return buildAnnotationCopy(annotation) {
                argumentMapping = buildAnnotationArgumentMapping {
                    this.mapping.putAll(evaluatedMapping)
                }
            }.wrap()
        }
    }
}

fun ConeKotlinType.canBeUsedForConstVal(): Boolean = with(lowerBoundIfFlexible()) { isPrimitive || isString || isUnsignedType }

private val compileTimeFunctions = setOf(
    *OperatorNameConventions.SIMPLE_BINARY_OPERATION_NAMES.toTypedArray(),
    *OperatorNameConventions.SIMPLE_UNARY_OPERATION_NAMES.toTypedArray(),
    *OperatorNameConventions.SIMPLE_BITWISE_OPERATION_NAMES.toTypedArray(),
    OperatorNameConventions.COMPARE_TO
)

private val compileTimeExtensionFunctions = listOf("floorDiv", "mod", "code").mapTo(hashSetOf()) { Name.identifier(it) }

context(sessionHolder: SessionHolder)
private val intrinsicConstEvaluationEnabled: Boolean
    get() = sessionHolder.session.languageVersionSettings.supportsFeature(LanguageFeature.IntrinsicConstEvaluation)

context(sessionHolder: SessionHolder)
private val nanNormalizationFeatureEnabled: Boolean
    get() = sessionHolder.session.languageVersionSettings.supportsFeature(LanguageFeature.NormalizeNaNValuesInConstContext)

private fun ConeKotlinType.toCompileTimeType(): CompileTimeType? {
    if (this.classId == StandardClassIds.Any) return CompileTimeType.ANY
    return this.classId?.toConstantValueKind()?.toCompileTimeType()
}

context(sessionHolder: SessionHolder)
private fun FirCallableSymbol<*>.receiverType(): ConeKotlinType? =
    (dispatchReceiverType ?: resolvedReceiverType)?.fullyExpandedType()

context(sessionHolder: SessionHolder)
private fun FirFunctionSymbol<*>.firstValueParameterType(): ConeKotlinType? =
    valueParameterSymbols.firstOrNull()?.resolvedReturnType?.fullyExpandedType()

context(sessionHolder: SessionHolder)
private fun FirExpression.hasAllowedCompileTimeType(): Boolean {
    // See visitErrorExpression for details. Here we count the type as valid and take a decision later.
    if (this is FirErrorExpression) return true

    val expType = resolvedType.unwrapToSimpleTypeUsingLowerBound().fullyExpandedType()
    // TODO, KT-59823: add annotation for allowed constant types
    return expType.classId in StandardClassIds.constantAllowedTypes && !expType.isMarkedNullable
}

context(sessionHolder: SessionHolder)
private fun FirExpression.getExpandedType(): ConeKotlinType = resolvedType.fullyExpandedType()

context(sessionHolder: SessionHolder)
private fun FirFunctionCall.isCompileTimeBuiltinCall(): Boolean {
    val calleeReference = this.calleeReference
    if (calleeReference !is FirResolvedNamedReference) return false

    val name = calleeReference.name
    val symbol = calleeReference.resolvedSymbol as? FirCallableSymbol
    if (!symbol.fromStdlib()) return false

    val receiverClassId = this.dispatchReceiver?.getExpandedType()?.classId

    if (symbol is FirFunctionSymbol<*> && intrinsicConstEvaluationEnabled) {
        val receiverType = symbol.receiverType()
        val firstArgType = symbol.firstValueParameterType()

        return canEvalOp(
            callableId = symbol.callableId,
            typeA = receiverType?.toCompileTimeType(),
            typeB = firstArgType?.toCompileTimeType()
        )
    }

    if (!symbol.fromKotlinPackage()) return false
    if (receiverClassId in StandardClassIds.unsignedTypes) return false

    if (
        name in compileTimeFunctions ||
        name in compileTimeExtensionFunctions ||
        name == OperatorNameConventions.TO_STRING ||
        name in OperatorNameConventions.NUMBER_CONVERSIONS
    ) return true

    if (calleeReference.name == OperatorNameConventions.GET && receiverClassId == StandardClassIds.String) return true

    return false
}

context(sessionHolder: SessionHolder)
private fun FirPropertySymbol.isCompileTimeBuiltinProperty(): Boolean {
    val receiverType = dispatchReceiverType ?: resolvedReceiverTypeRef?.coneTypeSafe<ConeKotlinType>() ?: return false
    val receiverClassId = receiverType.fullyExpandedType().classId ?: return false

    if (intrinsicConstEvaluationEnabled) {
        val callableId = this.unwrapFakeOverrides().callableId ?: return false
        if (callableId.isEnumName || callableId.isKCallableName) return true // Evaluated manually
        val receiverConstType = receiverType.toCompileTimeType() ?: return false
        val inBuiltinMap = canEvalOp(
            callableId = callableId,
            typeA = receiverConstType,
            typeB = null
        )
        return inBuiltinMap
    }

    return when (name.asString()) {
        "length" -> receiverClassId == StandardClassIds.String
        "code" -> receiverClassId == StandardClassIds.Char
        else -> false
    }
}

private fun FirCallableSymbol<*>?.fromStdlib(): Boolean {
    return this?.callableId?.packageName?.startsWith(StandardNames.BUILT_INS_PACKAGE_NAME) == true
}

private fun FirCallableSymbol<*>?.fromKotlinPackage(): Boolean {
    return this?.callableId?.packageName?.asString() == StandardNames.BUILT_INS_PACKAGE_NAME.asString()
}

private fun FirCallableSymbol<*>?.getReferencedClassSymbol(session: FirSession): FirBasedSymbol<*>? =
    this?.resolvedReturnTypeRef?.coneType?.toSymbol(session)

fun ConstantValueKind.toCompileTimeType(): CompileTimeType {
    return when (this) {
        ConstantValueKind.Byte -> CompileTimeType.BYTE
        ConstantValueKind.Short -> CompileTimeType.SHORT
        ConstantValueKind.Int -> CompileTimeType.INT
        ConstantValueKind.Long -> CompileTimeType.LONG
        ConstantValueKind.UnsignedByte -> CompileTimeType.UBYTE
        ConstantValueKind.UnsignedShort -> CompileTimeType.USHORT
        ConstantValueKind.UnsignedInt -> CompileTimeType.UINT
        ConstantValueKind.UnsignedLong -> CompileTimeType.ULONG
        ConstantValueKind.Double -> CompileTimeType.DOUBLE
        ConstantValueKind.Float -> CompileTimeType.FLOAT
        ConstantValueKind.Char -> CompileTimeType.CHAR
        ConstantValueKind.Boolean -> CompileTimeType.BOOLEAN
        ConstantValueKind.String -> CompileTimeType.STRING

        else -> CompileTimeType.ANY
    }
}

// Unary operators
private fun evaluateUnary(
    arg: FirExpression,
    argType: ConeKotlinType,
    callableId: CallableId,
    source: AbstractKtSourceElement?
): Any? {
    if (arg !is FirLiteralExpression || arg.value == null) return null

    val compileTimeType = argType.toCompileTimeType() ?: return null
    val opr = argType.toConstantValueKind()?.convertToGivenKind(arg.value) ?: arg.value as Any
    return try {
        evalUnaryOp(
            callableId.callableName.asString(),
            compileTimeType,
            opr
        )
    } catch (e: Exception) {
        rethrowIntellijPlatformExceptionIfNeeded(e)
        NotConst(source)
    }
}

// Binary operators
private fun evaluateBinary(
    arg1: FirExpression,
    leftType: ConeKotlinType,
    callableId: CallableId,
    arg2: FirExpression,
    rightType: ConeKotlinType,
    source: AbstractKtSourceElement?
): Any? {
    if (arg1 !is FirLiteralExpression || arg1.value == null) return null
    if (arg2 !is FirLiteralExpression || arg2.value == null) return null

    val leftCompileTimeType = leftType.toCompileTimeType() ?: return null
    val rightCompileTimeType = rightType.toCompileTimeType() ?: return null

    val opr1 = leftType.toConstantValueKind()?.convertToGivenKind(arg1.value) ?: arg1.value as Any
    val opr2 = rightType.toConstantValueKind()?.convertToGivenKind(arg2.value) ?: arg2.value as Any

    val functionName = callableId.callableName.asString()

    // Check for division by zero
    if (callableId.isDivisionOperation) {
        if (!leftCompileTimeType.isFloatingPoint() && !rightCompileTimeType.isFloatingPoint() && (arg2.value as? Number)?.toLong() == 0L) {
            // If expression is division by zero, then return the original expression as a result. We will handle on later steps.
            return DivisionByZero(source)
        }
    }

    // Check for trimMargin invalid argument
    if (functionName == "trimMargin" && (arg2.value as? String)?.isBlank() == true) {
        return TrimMarginBlankPrefix(source)
    }

    return try {
        evalBinaryOp(
            functionName,
            leftCompileTimeType,
            opr1,
            rightCompileTimeType,
            opr2
        )
    } catch (e: Exception) {
        rethrowIntellijPlatformExceptionIfNeeded(e)
        NotConst(source)
    }
}

context(sessionHolder: SessionHolder)
private fun Any?.normalize(): Any? {
    if (!nanNormalizationFeatureEnabled) return this
    if (this is Float && this.isNaN()) return java.lang.Float.NaN
    if (this is Double && this.isNaN()) return java.lang.Double.NaN
    return this
}

context(sessionHolder: SessionHolder)
private fun Any?.adjustTypeAndConvertToResult(original: FirExpression, expectedType: ConeKotlinType = original.resolvedType): FirEvaluatorResult {
    if (this == null) return NotConst(original.source)
    if (this is FirEvaluatorResult) return this
    val expectedKind = expectedType.toConstantValueKind() ?: return NotConst(original.source)
    val typeAdjustedValue = expectedKind.convertToGivenKind(this) ?: return NotConst(original.source)
    return typeAdjustedValue.toConstExpression(expectedKind, original).wrap()
}

private val divisions = setOf(
    OperatorNameConventions.DIV, OperatorNameConventions.REM, Name.identifier("mod"), Name.identifier("floorDiv")
)

val CallableId.isDivisionOperation: Boolean
    get() = packageName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME && callableName in divisions

private val CallableId.isStringLength: Boolean
    get() = classId == StandardClassIds.String && callableName.identifierOrNullIfSpecial == "length"

private val CallableId.isCharCode: Boolean
    get() = packageName == StandardClassIds.BASE_KOTLIN_PACKAGE && classId == null && callableName.identifierOrNullIfSpecial == "code"

private val CallableId.isKCallableName: Boolean
    get() = packageName == StandardClassIds.BASE_REFLECT_PACKAGE && classId == StandardClassIds.KCallable && callableName.identifierOrNullIfSpecial == "name"

private val CallableId.isEnumName: Boolean
    get() = packageName == StandardClassIds.BASE_KOTLIN_PACKAGE && classId == StandardClassIds.Enum && callableName.identifierOrNullIfSpecial == "name"

////// KINDS

private fun ConeKotlinType.toConstantValueKind(): ConstantValueKind? =
    when (this) {
        is ConeErrorType -> null
        is ConeLookupTagBasedType -> (lookupTag as? ConeClassLikeLookupTag)?.classId?.toConstantValueKind()
        is ConeFlexibleType -> upperBound.toConstantValueKind()
        is ConeCapturedType -> constructor.lowerType?.toConstantValueKind() ?: constructor.supertypes!!.first().toConstantValueKind()
        is ConeDefinitelyNotNullType -> original.toConstantValueKind()
        is ConeIntersectionType -> intersectedTypes.first().toConstantValueKind()
        is ConeUnionType -> components.first().toConstantValueKind()
        is ConeStubType, is ConeIntegerLiteralType, is ConeTypeVariableType -> null
    }

fun ClassId.toConstantValueKind(): ConstantValueKind? =
    when (this) {
        StandardClassIds.Byte -> ConstantValueKind.Byte
        StandardClassIds.Double -> ConstantValueKind.Double
        StandardClassIds.Float -> ConstantValueKind.Float
        StandardClassIds.Int -> ConstantValueKind.Int
        StandardClassIds.Long -> ConstantValueKind.Long
        StandardClassIds.Short -> ConstantValueKind.Short

        StandardClassIds.Char -> ConstantValueKind.Char
        StandardClassIds.String -> ConstantValueKind.String
        StandardClassIds.Boolean -> ConstantValueKind.Boolean

        StandardClassIds.UByte -> ConstantValueKind.UnsignedByte
        StandardClassIds.UShort -> ConstantValueKind.UnsignedShort
        StandardClassIds.UInt -> ConstantValueKind.UnsignedInt
        StandardClassIds.ULong -> ConstantValueKind.UnsignedLong

        else -> null
    }

private fun ConstantValueKind.convertToGivenKind(value: Any?): Any? {
    if (value == null) {
        return null
    }
    return when (this) {
        ConstantValueKind.Boolean -> value as? Boolean
        ConstantValueKind.Char -> value as? Char
        ConstantValueKind.String -> value as? String
        ConstantValueKind.Byte -> (value as? Number)?.toByte()
        ConstantValueKind.Double -> (value as? Number)?.toDouble()
        ConstantValueKind.Float -> (value as? Number)?.toFloat()
        ConstantValueKind.Int -> (value as? Number)?.toInt()
        ConstantValueKind.Long -> (value as? Number)?.toLong()
        ConstantValueKind.Short -> (value as? Number)?.toShort()
        ConstantValueKind.UnsignedByte -> {
            if (value is UByte) value
            else (value as? Number)?.toLong()?.toUByte()
        }
        ConstantValueKind.UnsignedShort -> {
            if (value is UShort) value
            else (value as? Number)?.toLong()?.toUShort()
        }
        ConstantValueKind.UnsignedInt -> {
            if (value is UInt) value
            else (value as? Number)?.toLong()?.toUInt()
        }
        ConstantValueKind.UnsignedLong -> {
            if (value is ULong) value
            else (value as? Number)?.toLong()?.toULong()
        }
        ConstantValueKind.IntegerLiteral -> {
            (value as? Number)?.toLong()
        }
        ConstantValueKind.UnsignedIntegerLiteral -> {
            when (value) {
                is UInt -> value.toULong()
                is ULong -> value
                else -> (value as? Number)?.toLong()?.toULong()
            }
        }
        else -> null
    }
}

/**
 * Whether a literal of this kind may hold [value].
 *
 * [convertToGivenKind] cannot be used directly for this check, as its `null` result is ambiguous:
 * it stands both for a value which is impossible to convert and for the `null` value itself.
 * `null` belongs to [ConstantValueKind.Null] alone.
 */
private fun ConstantValueKind.canHold(value: Any?): Boolean {
    if (value == null) {
        return this == ConstantValueKind.Null
    }

    return convertToGivenKind(value) != null
}

private fun CompileTimeType.isFloatingPoint(): Boolean = this == CompileTimeType.FLOAT || this == CompileTimeType.DOUBLE

context(sessionHolder: SessionHolder)
private fun FirExpression.hasFloatingPointType(): Boolean = getExpandedType().toCompileTimeType()?.isFloatingPoint() == true

/**
 * `equals` of `Float` and `Double` uses total order, where `NaN` is equal to itself and `-0.0` is not equal to `0.0`,
 * while `==` on these types follows IEEE 754.
 */
private fun constantValuesEqual(left: Any?, right: Any?): Boolean {
    if ((left is Float || left is Double) && (right is Float || right is Double)) {
        val leftDouble: Double = (left as Number).toDouble()
        val rightDouble: Double = (right as Number).toDouble()
        return leftDouble == rightDouble
    }
    return left == right
}

context(sessionHolder: SessionHolder)
private fun Any?.toConstExpression(
    kind: ConstantValueKind,
    originalExpression: FirExpression,
): FirLiteralExpression {
    return buildLiteralExpression(
        originalExpression.source,
        kind,
        kind.convertToGivenKind(this).normalize(),
        originalExpression.annotations.takeIf { it.isNotEmpty() }?.toMutableList(),
        setType = false,
    ).apply { replaceConeTypeOrNull(originalExpression.resolvedType) }
}

context(sessionHolder: SessionHolder)
private fun FirLiteralExpression.copy(originalExpression: FirExpression): FirLiteralExpression {
    // In erroneous code the type of the original expression may contradict the value, as in
    // `const val c: Char = 65`, where every access to `c` is of type `Char`, while the value of
    // the initializer is an `Int`, or in `const val s: String? = null`, where the value is `null`.
    // The kind of the literal itself is used for such values to keep the resulting `kind` and
    // `value` consistent.
    val kind = originalExpression.resolvedType.toConstantValueKind()
        ?.takeIf { it.canHold(value) }
        ?: this.kind

    return this.value.toConstExpression(kind, originalExpression)
}

context(sessionHolder: SessionHolder)
private fun FirEvaluatorResult.copy(originalExpression: FirExpression): FirEvaluatorResult {
    return when (this) {
        is Evaluated -> {
            val unwrappedLiteralResult = result as? FirLiteralExpression ?: return this
            unwrappedLiteralResult.copy(originalExpression).wrap()
        }
        is NotConst, is CompileTimeException -> NotConst(originalExpression.source)
        is ResolutionError -> ResolutionError(originalExpression.source)
        is EnumNotConst -> EnumNotConst(originalExpression.source)
        is NotKClassLiteral -> NotKClassLiteral(originalExpression.source)
        is NotConstValInConstExpression -> NotConstValInConstExpression(originalExpression.source)
        is KClassLiteralOfTypeParameterError -> KClassLiteralOfTypeParameterError(originalExpression.source)
        is ControlFlowNotSupportedError -> ControlFlowNotSupportedError(originalExpression.source)
    }
}

private fun FirElement?.wrap(): FirEvaluatorResult {
    return if (this != null) Evaluated(this) else NotConst(null)
}
