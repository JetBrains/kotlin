/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.dfa

import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.contracts.description.LogicOperationKind
import org.jetbrains.kotlin.contracts.description.canBeRevisited
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.isObject
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.contracts.description.*
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyAccessor
import org.jetbrains.kotlin.fir.declarations.utils.equalityBoundType
import org.jetbrains.kotlin.fir.declarations.utils.isDelegatedProperty
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.declarations.utils.isExternal
import org.jetbrains.kotlin.fir.declarations.utils.isFinal
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.declarations.utils.isReplSnippetDeclaration
import org.jetbrains.kotlin.fir.declarations.utils.lambdaArgumentParent
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.*
import org.jetbrains.kotlin.fir.resolve.*
import org.jetbrains.kotlin.fir.resolve.calls.ImplicitValue
import org.jetbrains.kotlin.fir.resolve.calls.candidate.candidate
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.*
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.chain
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirAbstractBodyResolveTransformer
import org.jetbrains.kotlin.fir.resolve.transformers.unwrapAtoms
import org.jetbrains.kotlin.fir.scopes.impl.contractOwner
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.declarations.utils.equalityBoundTypeOfParameter
import org.jetbrains.kotlin.fir.diagnostics.ConeSmartcastToTypeVariable
import org.jetbrains.kotlin.fir.resolve.transformers.appendNonFatalDiagnostics
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.isSubtypeOf
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.types.SmartcastStability
import org.jetbrains.kotlin.util.ArrayLiteralResolution

class DataFlowAnalyzerContext private constructor(
    private val session: FirSession,
    graphBuilder: ControlFlowGraphBuilder,
    variableAssignmentAnalyzer: FirLocalVariableAssignmentAnalyzer,
    private var assignmentCounter: Int
) {
    constructor(session: FirSession) : this(
        session,
        graphBuilder = ControlFlowGraphBuilder(),
        variableAssignmentAnalyzer = FirLocalVariableAssignmentAnalyzer(),
        assignmentCounter = 0
    )

    /**
     * Builds a deep independent copy of this [DataFlowAnalyzerContext].
     * The copy is not affected by changes in this context.
     *
     * @param [firMapper] A mapper to be applied on all [FirElement]s and [FirBasedSymbol]s referenced in the snapshot.
     */
    @OptIn(CfgInternals::class)
    fun createSnapshot(firMapper: SnapshotFirMapper): DataFlowAnalyzerContextSnapshot {
        val copier = ControlFlowGraphCopier()

        val snapshotContext = DataFlowAnalyzerContext(
            session,
            graphBuilder = graphBuilder.createSnapshot(copier),
            variableAssignmentAnalyzer = variableAssignmentAnalyzer.createSnapshot(firMapper),
            assignmentCounter = assignmentCounter
        )

        copier.finish()

        return DataFlowAnalyzerContextSnapshot(snapshotContext, copier.graphMapping)
    }

    /**
     * Replaces all state of this [DataFlowAnalyzerContext] with those from [source].
     *
     * The method does not perform any deep copying, so the [source] context will be affected by changes in this one.
     * If you need to avoid this, call [createSnapshot] first.
     */
    @OptIn(CfgInternals::class)
    fun resetFrom(source: DataFlowAnalyzerContext) {
        reset()

        graphBuilder = source.graphBuilder
        variableAssignmentAnalyzer = source.variableAssignmentAnalyzer
        assignmentCounter = source.assignmentCounter
    }

    /**
     * Clears all intermediate state of this [DataFlowAnalyzerContext].
     * Are calling [reset], the context is identical to the newly created one.
     */
    @OptIn(CfgInternals::class)
    fun reset() {
        graphBuilder.reset()
        variableAssignmentAnalyzer.reset()
    }

    @CfgInternals
    val currentGraph: ControlFlowGraph
        get() = graphBuilder.currentGraph

    internal var graphBuilder: ControlFlowGraphBuilder = graphBuilder
        private set

    @CfgInternals
    var variableAssignmentAnalyzer: FirLocalVariableAssignmentAnalyzer = variableAssignmentAnalyzer
        private set

    fun newAssignmentIndex(): Int {
        return assignmentCounter++
    }
}

/**
 * Returns the effective stability for the given [RealVariable] that should be used for smart cast possibility checks.
 *
 * The function enriches [RealVariable.getStability] (which can return "default" values for certain declarations such as mutable
 * local variables), using the additional assignment data from the [FirLocalVariableAssignmentAnalyzer].
 */
@CfgInternals
context(holder: SessionHolder, context: DataFlowAnalyzerContext)
fun RealVariable.computeEffectiveStability(flow: Flow, targetTypes: Set<ConeKotlinType>?): SmartcastStability {
    val stability = getStability(flow, holder.session)

    if (stability == SmartcastStability.CAPTURED_VARIABLE) {
        if (!isUnstableLocalVariable(targetTypes)) {
            return SmartcastStability.STABLE_VALUE
        }
    }

    return stability
}

/**
 * Checks if smart casts are allowed for given mutable [RealVariable] in the current context
 * of the [DataFlowAnalyzerContext.variableAssignmentAnalyzer].
 *
 * `var`s are normally stable because flows track assignments, but they can be captured by blocks that will be evaluated
 * later (namely local functions, lambdas without "callsInPlace" contracts, and classes). In that case they become unstable
 * if there are any assignments that could execute while these blocks are accessible, which is tracked by
 * [FirLocalVariableAssignmentAnalyzer].
 *
 * ```
 * var x = ...
 * /* x is stable here */
 * if (p) {
 *     val lambda = { /* x is unstable here - assignment below could execute before the lambda is called */ }
 *     x = ...
 * } else if (p2) {
 *     val lambda = { /* x is stable here - the assignments above and below cannot affect this lambda */ }
 * } else {
 *     x = ...
 * }
 *  ```
 *
 * When [types] are provided, these assignments are additionally filtered by whether they invalidate this type information:
 * if the assigned value is known to be a subtype of all provided types, then it actually doesn't matter if the assignment
 * executed or not -- the smartcast is correct either way, despite the instability.
 *
 * When [types] are **not** provided, **any** assignments cause the variable to be considered unstable.
 */
@CfgInternals
context(holder: SessionHolder, context: DataFlowAnalyzerContext)
private fun RealVariable.isUnstableLocalVariable(types: Set<ConeKotlinType>?): Boolean {
    return context.variableAssignmentAnalyzer.isUnstableInCurrentScope(symbol.fir, types, holder.session)
            || dispatchReceiver?.isUnstableLocalVariable(types = null) == true
}

/**
 * A mapper for elements and symbols referenced in the control flow graph snapshot.
 *
 * Once created, the snapshot may be applied to a different tree of [FirElement]s.
 * The mapper allows patching references to corresponding elements in the new tree.
 */
@CfgInternals
interface SnapshotFirMapper {
    fun <T : FirBasedSymbol<*>> mapSymbol(symbol: T): T
    fun <T : FirElement> mapElement(element: T): T
}

/**
 * A deep independent snapshot of the DataFlowAnalyzerContext.
 *
 * @param context The snapshot itself.
 * @param graphMapping A mapping between graphs in the original context and in the snapshot.
 */
class DataFlowAnalyzerContextSnapshot(
    val context: DataFlowAnalyzerContext,
    val graphMapping: Map<ControlFlowGraph, ControlFlowGraph>
)

@OptIn(CfgInternals::class, DfaInternals::class)
abstract class FirDataFlowAnalyzer(
    protected val components: FirAbstractBodyResolveTransformer.BodyResolveTransformerComponents,
    private val context: DataFlowAnalyzerContext,
) : SessionHolder {
    companion object {
        fun createFirDataFlowAnalyzer(
            components: FirAbstractBodyResolveTransformer.BodyResolveTransformerComponents,
            dataFlowAnalyzerContext: DataFlowAnalyzerContext,
        ): FirDataFlowAnalyzer =
            object : FirDataFlowAnalyzer(components, dataFlowAnalyzerContext) {
                override val receiverStack: ImplicitValueStorage
                    get() = components.implicitValueStorage

                private val visibilityChecker = components.session.visibilityChecker
                private val typeContext = components.session.typeContext

                @OptIn(ImplicitValue.ImplicitValueInternals::class)
                override fun implicitUpdated(info: TypeStatement) {
                    val dataFlowVariable = info.variable as? RealVariable ?: error("Not a real variable: ${info.variable}")
                    receiverStack.replaceImplicitValueType(dataFlowVariable.symbol, info.smartCastedType(typeContext))
                }

                override val logicSystem: LogicSystem =
                    object : LogicSystem(components.session.typeContext) {
                        override fun ConeKotlinType.isAcceptableForSmartcast(): Boolean {
                            if (this.isNullableNothing) return false
                            return when (this) {
                                is ConeClassLikeType -> {
                                    val expandedType = fullyExpandedType()
                                    // A type alias may expand to a union type
                                    if (expandedType is ConeUnionType) return expandedType.isAcceptableForSmartcast()
                                    val symbol = expandedType.classLikeLookupTagIfAny?.toSymbol() ?: return false
                                    val declaration = symbol.fir as? FirRegularClass ?: return true
                                    visibilityChecker.isClassLikeVisible(
                                        declaration,
                                        components.session,
                                        components.context.file,
                                        components.context.containers,
                                    )
                                }
                                is ConeTypeParameterType -> toTypeParameterSymbol(session)?.resolvedBounds
                                    ?.all { it.coneType.isAcceptableForSmartcast() } == true
                                is ConeFlexibleType -> lowerBound.isAcceptableForSmartcast() && upperBound.isAcceptableForSmartcast()
                                is ConeIntersectionType -> intersectedTypes.all { it.isAcceptableForSmartcast() }
                                is ConeUnionType -> this.components.all { it.isAcceptableForSmartcast() }
                                is ConeDefinitelyNotNullType -> original.isAcceptableForSmartcast()

                                is ConeCapturedType -> constructor.supertypes?.all { it.isAcceptableForSmartcast() } == true
                                is ConeIntegerLiteralType -> true

                                is ConeStubType,
                                is ConeTypeVariableType,
                                    -> false
                            }
                        }
                    }
            }
    }

    override val session: FirSession
        get() = components.session

    protected abstract val logicSystem: LogicSystem
    protected abstract val receiverStack: ImplicitValueStorage
    protected abstract fun implicitUpdated(info: TypeStatement)

    private val graphBuilder get() = context.graphBuilder

    // ----------------------------------- Requests -----------------------------------

    private fun DataFlowVariable.getStability(flow: Flow, targetTypes: Set<ConeKotlinType>?): SmartcastStability {
        return if (this is RealVariable) {
            context(context) {
                computeEffectiveStability(flow, targetTypes)
            }
        } else {
            SmartcastStability.STABLE_VALUE
        }
    }

    /**
     * Retrieve smartcast type information [FirDataFlowAnalyzer] may have for the specified variable access expression. Type information
     * is **stateful** and changes as the FIR tree is navigated by [FirDataFlowAnalyzer].
     *
     * @param expression The variable access expression.
     */
    inline fun getTypeUsingSmartcastInfo(
        expression: FirExpression,
        augmentTypeStatement: (DataFlowVariable, TypeStatement?) -> TypeStatement? = { _, statement -> statement },
    ): SmartCastStatement? {
        val flow = currentSmartCastPosition ?: return null
        var variable: DataFlowVariable = SyntheticVariable(expression)
        val typeStatement = augmentTypeStatement(variable, extractTypeStatementFrom(flow, variable))?.takeIf { it.isNotEmpty }
            ?: run {
                // Can have an unstable alias to a stable variable, so don't resolve aliases here.
                variable = flow.getKnownVariableWithoutUnwrappingAlias(expression) ?: return null
                augmentTypeStatement(variable, extractTypeStatementFrom(flow, variable))?.takeIf { it.isNotEmpty }
            }
        return buildSmartCastStatement(flow, variable, typeStatement)
    }

    open fun extractTypeStatementFrom(flow: Flow, variable: DataFlowVariable): TypeStatement? = flow.getTypeStatementWithOneWayData(variable)

    fun buildSmartCastStatement(
        flow: Flow,
        variable: DataFlowVariable,
        typeStatement: TypeStatement?,
    ): SmartCastStatement? {
        val upperTypes = typeStatement?.upperTypes
        val upperTypesStability = when {
            upperTypes != null -> variable.getStability(flow, targetTypes = upperTypes)
            else -> SmartcastStability.STABLE_VALUE
        }
        // If there are any assignments to local variables, we can no longer guarantee
        // that the lower type bound is correct.
        val stabilityWithNoTargetTypes = variable.getStability(flow, targetTypes = null)
        val lowerTypes = typeStatement?.lowerTypes
        val lowerTypesFromVariable = when (val unwrapped = flow.unwrapVariable(variable)) {
            variable -> null // Stay conservative and don't infer anything for literal accesses to enums - only to variables aliasing them
            else -> inferLowerTypesFromVariable(unwrapped)
        }
        return if (
            upperTypes?.isNotEmpty() == true ||
            lowerTypes?.isNotEmpty() == true ||
            lowerTypesFromVariable?.isNotEmpty() == true
        ) {
            SmartCastStatement(
                upperTypes.orEmpty(), upperTypesStability,
                lowerTypes.orEmpty() + lowerTypesFromVariable.orEmpty(), stabilityWithNoTargetTypes,
            )
        } else {
            null
        }
    }

    private fun inferLowerTypesFromVariable(variable: DataFlowVariable): Set<DfaType>? {
        val symbol = (variable as? RealVariable)?.symbol as? FirEnumEntrySymbol ?: return null
        return inferLowerTypesFromSymbol(symbol)
    }

    private fun inferLowerTypesFromSymbol(symbol: FirEnumEntrySymbol): Set<DfaType>? =
        with(components) { symbol.getEnumSiblings() }
            ?.takeIf { it.isNotEmpty() }
            ?.mapTo(mutableSetOf(), DfaType::Symbol)

    data class SmartCastStatement(
        val upperTypes: Set<ConeKotlinType>,
        val upperTypesStability: SmartcastStability,
        val lowerTypes: Set<DfaType>,
        val lowerTypesStability: SmartcastStability,
    )

    fun returnExpressionsOfAnonymousFunction(function: FirAnonymousFunction): Collection<FirAnonymousFunctionReturnExpressionInfo> =
        graphBuilder.returnExpressionsOfAnonymousFunction(function) ?: error("anonymous function ${function.render()} not analyzed")

    // ----------------------------------- Named function -----------------------------------

    fun enterFunction(function: FirFunction) {
        if (function is FirDefaultPropertyAccessor) return

        val assignedInside = context.variableAssignmentAnalyzer.enterFunction(function)

        val [localFunctionNode, functionEnterNode] = if (function is FirAnonymousFunction) {
            null to graphBuilder.enterAnonymousFunction(function)
        } else {
            graphBuilder.enterFunction(function)
        }
        localFunctionNode?.mergeIncomingFlow()
        functionEnterNode.mergeIncomingFlow { _, flow ->
            if (function is FirAnonymousFunction) {
                /*
             * Anonymous functions which can be revisited, either in-place or not in-place, are treated as repeatable statements. This
             * causes any assignments to local variables within the anonymous function body to clear type statements for those local
             * variables.
             */
                if (function.invocationKind?.canBeRevisited() != false) {
                    enterRepeatableStatement(flow, assignedInside)
                }
                function.lambdaArgumentParent?.let {
                    processConditionalContract(flow, it, null, targetLambdaArgument = function)
                }
            }
        }
    }

    fun exitFunction(function: FirFunction): FirControlFlowGraphReference? {
        if (function is FirDefaultPropertyAccessor) return null

        context.variableAssignmentAnalyzer.exitFunction()

        val [node, graph] = graphBuilder.exitFunction(function)
        node.mergeIncomingFlow()
        resetSmartCastPosition()
        return FirControlFlowGraphReferenceImpl(graph)
    }

    // ----------------------------------- Anonymous function -----------------------------------

    fun enterAnonymousFunctionExpression(anonymousFunctionExpression: FirAnonymousFunctionExpression) {
        val [expressionNode, captureNode] = graphBuilder.enterAnonymousFunctionExpression(anonymousFunctionExpression)
        captureNode?.mergeIncomingFlow()
        expressionNode?.mergeIncomingFlow()
    }

    // ----------------------------------- Files ------------------------------------------

    fun enterFile(file: FirFile, buildGraph: Boolean) {
        graphBuilder.enterFile(file, buildGraph)?.mergeIncomingFlow()
    }

    fun exitFile(): ControlFlowGraph? {
        val [node, graph] = graphBuilder.exitFile()
        if (node != null) {
            node.mergeIncomingFlow()
        } else {
            resetSmartCastPosition()
        }
        return graph
    }

    // ----------------------------------- Classes -----------------------------------

    fun enterClass(klass: FirClass, buildGraph: Boolean) {
        val [outerNode, enterNode] = graphBuilder.enterClass(klass, buildGraph)
        outerNode?.mergeIncomingFlow()
        enterNode?.mergeIncomingFlow()
        context.variableAssignmentAnalyzer.enterClass(klass)
    }

    fun exitClass(): CfgExitClassResult? {
        context.variableAssignmentAnalyzer.exitClass()
        val result = graphBuilder.exitClass()
        val staticGraph = result?.staticGraph
        val memberGraph = result?.memberGraph

        staticGraph?.enterNode?.mergeIncomingFlow()
        staticGraph?.exitNode?.mergeIncomingFlow()
        memberGraph?.exitNode?.mergeIncomingFlow()

        if (memberGraph == null || !memberGraph.exitNode.isUnion) {
            resetSmartCastPosition() // to state before class initialization
        }
        return result
    }

    fun enterEnumEntry(klass: FirEnumEntry) {
        val node = graphBuilder.enterEnumEntry(klass)
        node.mergeIncomingFlow()
    }

    fun exitEnumEntry(): ControlFlowGraph {
        val [node, graph] = graphBuilder.exitEnumEntry()
        node.mergeIncomingFlow()
        return graph
    }

    fun exitAnonymousObjectExpression(anonymousObjectExpression: FirAnonymousObjectExpression) {
        graphBuilder.exitAnonymousObjectExpression(anonymousObjectExpression)?.mergeIncomingFlow()
    }

    // ----------------------------------- Scripts ------------------------------------------

    fun enterScript(script: FirScript, buildGraph: Boolean) {
        graphBuilder.enterScript(script, buildGraph)?.mergeIncomingFlow()
    }

    fun exitScript(): ControlFlowGraph? {
        val [node, graph] = graphBuilder.exitScript()
        node?.mergeIncomingFlow()
        return graph
    }

    // ----------------------------------- Code Fragment ------------------------------------------

    fun enterCodeFragment(codeFragment: FirCodeFragment) {
        context.variableAssignmentAnalyzer.enterCodeFragment(codeFragment)
        graphBuilder.enterCodeFragment(codeFragment).mergeIncomingFlow { _, flow ->
            val smartCasts = codeFragment.codeFragmentContext?.smartCasts.orEmpty()
            for ([realVariable, exactTypes] in smartCasts) {
                flow.addTypeStatement(
                    PersistentTypeStatement(
                        flow.remember(realVariable),
                        upperTypes = exactTypes.toPersistentSet(),
                        lowerTypes = persistentSetOf(),
                    )
                )
            }
        }
    }

    fun exitCodeFragment(codeFragment: FirCodeFragment): ControlFlowGraph {
        context.variableAssignmentAnalyzer.exitCodeFragment(codeFragment)
        val [node, graph] = graphBuilder.exitCodeFragment()
        node.mergeIncomingFlow()
        return graph
    }

    // ----------------------------------- Value parameters (and it's defaults) -----------------------------------

    fun enterValueParameter(valueParameter: FirValueParameter) {
        val [outerNode, innerNode] = graphBuilder.enterValueParameter(valueParameter) ?: return
        outerNode.mergeIncomingFlow()
        innerNode.mergeIncomingFlow()
    }

    fun exitValueParameter(valueParameter: FirValueParameter): ControlFlowGraph? {
        val [innerNode, outerNode, graph] = graphBuilder.exitValueParameter(valueParameter) ?: return null
        innerNode.mergeIncomingFlow()
        outerNode.mergeIncomingFlow()
        return graph
    }

    // ----------------------------------- Property -----------------------------------

    fun enterProperty(property: FirProperty) {
        graphBuilder.enterProperty(property)?.mergeIncomingFlow()
    }

    fun exitProperty(property: FirProperty): ControlFlowGraph? {
        val [node, graph] = graphBuilder.exitProperty(property) ?: return null
        node.mergeIncomingFlow()
        return graph
    }

    // ----------------------------------- Field -----------------------------------

    fun enterField(field: FirField) {
        graphBuilder.enterField(field)?.mergeIncomingFlow()
    }

    fun exitField(field: FirField): ControlFlowGraph? {
        val [node, graph] = graphBuilder.exitField(field) ?: return null
        node.mergeIncomingFlow()
        return graph
    }

    // ----------------------------------- Delegate -----------------------------------

    fun enterDelegateExpression() {
        graphBuilder.enterDelegateExpression()
    }

    fun exitDelegateExpression(fir: FirExpression) {
        val (lambdaExitNodes, exitNode = value) = graphBuilder.exitDelegateExpression(fir)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        exitNode.mergeIncomingFlow()
    }

    // ----------------------------------- Block -----------------------------------

    fun enterBlock(block: FirBlock) {
        graphBuilder.enterBlock(block).mergeIncomingFlow()
    }

    fun exitBlock(block: FirBlock) {
        graphBuilder.exitBlock(block).mergeIncomingFlow()
    }

    // ----------------------------------- Operator call -----------------------------------

    fun exitTypeOperatorCall(typeOperatorCall: FirTypeOperatorCall) {
        graphBuilder.exitTypeOperatorCall(typeOperatorCall).mergeIncomingFlow { _, flow ->
            if (typeOperatorCall.operation !in FirOperation.TYPES) return@mergeIncomingFlow
            addTypeOperatorStatements(flow, typeOperatorCall)
        }
    }

    private fun addTypeOperatorStatements(flow: MutableFlow, typeOperatorCall: FirTypeOperatorCall) {
        val type = typeOperatorCall.conversionTypeRef.coneType
        val operandVariable = flow.rememberVariableIfUsedOrReal(typeOperatorCall.argument) ?: return
        val siblings = typeOperatorCall.conversionTypeRef.coneType
            .toRegularClassSymbol()?.getSealedSiblings()?.takeIf { it.isNotEmpty() }
        val expressionVariable = SyntheticVariable(typeOperatorCall)
        when (val operation = typeOperatorCall.operation) {
            FirOperation.IS, FirOperation.NOT_IS -> {
                val isType = operation == FirOperation.IS
                when (type) {
                    // x is Nothing? <=> x == null
                    StandardTypes.NullableNothing -> processEqNull(flow, typeOperatorCall, typeOperatorCall.argument, isType)
                    // x is Any <=> x != null
                    StandardTypes.Any -> processEqNull(flow, typeOperatorCall, typeOperatorCall.argument, !isType)
                    else -> {
                        val variableIsTypeStatement = expressionVariable eq isType
                        val variableNotIsTypeStatement = expressionVariable eq !isType

                        if (operandVariable.isReal()) {
                            flow.addImplication(variableIsTypeStatement implies (operandVariable typeEq type))
                            flow.addImplication(variableNotIsTypeStatement implies (operandVariable typeNotEq type))

                            if (type.classId == StandardClassIds.RichError) {
                                flow.addImplication(
                                    variableNotIsTypeStatement implies
                                            (operandVariable typeEq StandardTypes.NullableNonError)
                                )
                                flow.addImplication(variableNotIsTypeStatement implies operandVariable.isNullableNonError())
                            } else {
                                if (type.classId == StandardClassIds.NonError) {
                                    flow.addImplication(
                                        variableNotIsTypeStatement implies
                                                (operandVariable typeEq StandardTypes.richError(isMarkedNullable = !type.isMarkedNullable))
                                    )
                                }

                                if (operandVariable.originalType.isUnsafeUnion() &&
                                    type.isSubtypeOf(StandardTypes.NullableNonError)
                                ) {
                                    flow.addImplication(variableIsTypeStatement implies operandVariable.isNullableNonError())
                                }
                            }

                            if (siblings != null) {
                                flow.addImplication(variableIsTypeStatement implies (operandVariable valueNotEq siblings))
                            }
                        }

                        if (!type.canBeNull()) {
                            // x is (T & Any) => x != null
                            flow.addImplication(variableIsTypeStatement implies (operandVariable notEq null))
                        } else if (type.isMarkedNullable) {
                            // x !is T? => x != null
                            flow.addImplication(variableNotIsTypeStatement implies (operandVariable notEq null))
                        } // else probably a type parameter, so which implication is correct depends on instantiation
                    }
                }
            }

            FirOperation.AS -> {
                if (operandVariable.isReal()) {
                    flow.addTypeStatement(operandVariable typeEq type)

                    if (siblings != null) {
                        flow.addTypeStatement(operandVariable valueNotEq siblings)
                    }

                    if (operandVariable.originalType.isUnsafeUnion() &&
                        type.isSubtypeOf(StandardTypes.NullableNonError)
                    ) {
                        flow.commitOperationStatement(operandVariable.isNullableNonError())
                    }
                }
                if (!type.canBeNull()) {
                    flow.commitOperationStatement(operandVariable notEq null)
                } else {
                    val expressionVariable = expressionVariable
                    flow.addImplication((expressionVariable notEq null) implies (operandVariable notEq null))
                    flow.addImplication((expressionVariable eq null) implies (operandVariable eq null))
                }
            }

            FirOperation.SAFE_AS -> {
                val variableNotEqNull = expressionVariable notEq null

                flow.addImplication(variableNotEqNull implies (operandVariable notEq null))
                if (operandVariable.isReal()) {
                    flow.addImplication(variableNotEqNull implies (operandVariable typeEq type))

                    if (type.classId == StandardClassIds.RichError) {
                        flow.addImplication(expressionVariable eq null implies operandVariable.isNullableNonError())
                    } else {
                        if (operandVariable.originalType.isUnsafeUnion() &&
                            type.isSubtypeOf(StandardTypes.NullableNonError)
                        ) {
                            flow.addImplication(variableNotEqNull implies operandVariable.isNullableNonError())
                        }
                    }

                    if (siblings != null) {
                        flow.addImplication(variableNotEqNull implies (operandVariable valueNotEq siblings))
                    }
                }
            }

            else -> throw IllegalStateException()
        }
    }

    fun exitComparisonExpressionCall(comparisonExpression: FirComparisonExpression) {
        graphBuilder.exitComparisonExpression(comparisonExpression).mergeIncomingFlow()
    }

    fun enterEqualityOperatorCall() {
        graphBuilder.enterCall()
    }

    fun exitEqualityOperatorLhs() {
        graphBuilder.exitEqualityOperatorLhs()
    }

    fun exitEqualityOperatorCall(equalityOperatorCall: FirEqualityOperatorCall, callCompleted: Boolean) {
        val (lambdaExitNodes, pair = value) = graphBuilder.exitEqualityOperatorCall(equalityOperatorCall, callCompleted)
        val [lhsExitNode, node] = pair
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }

        val operation = equalityOperatorCall.operation
        val leftOperand = equalityOperatorCall.arguments[0]
        val rightOperand = equalityOperatorCall.arguments[1]

        /*
         * This unwrapping is needed for cases like
         * when (true) {
         *     s != null -> s.length
         * }
         *
         * FirWhenSubjectExpression may be only in the lhs of equality operator call
         *   by how is FIR for when branches is built, so there is no need to unwrap
         *   right argument
         */
        val leftConst = when (leftOperand) {
            is FirWhenSubjectExpression -> leftOperand.whenSubject
            else -> leftOperand
        } as? FirLiteralExpression
        val rightConst = rightOperand as? FirLiteralExpression
        val leftIsNullConst = leftConst?.kind == ConstantValueKind.Null
        val rightIsNullConst = rightConst?.kind == ConstantValueKind.Null
        val leftIsNull = leftIsNullConst || leftOperand.resolvedType.isNullableNothing && !rightIsNullConst
        val rightIsNull = rightIsNullConst || rightOperand.resolvedType.isNullableNothing && !leftIsNullConst

        node.mergeIncomingFlow { _, flow ->
            if (leftIsNull || leftConst != null || rightIsNull || rightConst != null) {
                when {
                    leftIsNull -> processEqNull(flow, equalityOperatorCall, rightOperand, operation.isEq(), lhsExitNode.flow)
                    leftConst != null -> processEqConst(flow, equalityOperatorCall, rightOperand, leftConst, operation.isEq())
                }
                when {
                    rightIsNull -> processEqNull(flow, equalityOperatorCall, leftOperand, operation.isEq(), lhsExitNode.flow)
                    rightConst != null -> processEqConst(flow, equalityOperatorCall, leftOperand, rightConst, operation.isEq())
                }
            } else {
                processEq(flow, lhsExitNode.flow, equalityOperatorCall, leftOperand, rightOperand, operation)
            }
        }
    }

    private fun processEqConst(
        flow: MutableFlow,
        expression: FirEqualityOperatorCall,
        operand: FirExpression,
        const: FirLiteralExpression,
        isEq: Boolean,
    ) {
        if (const.kind == ConstantValueKind.Null) {
            return processEqNull(flow, expression, operand, isEq)
        }

        val operandVariable = flow.rememberVariableIfUsedOrReal(operand) ?: return
        val expressionVariable = SyntheticVariable(expression)

        if (const.kind == ConstantValueKind.Boolean &&
            operand.resolvedType.let { it.isBooleanOrNullableBoolean || it is ConeUnionType && it.components.first().isBooleanOrNullableBoolean }
        ) {
            val expected = (const.value as Boolean)
            flow.addImplication((expressionVariable eq isEq) implies (operandVariable eq expected))
            if (operand.resolvedType.isBoolean) {
                flow.addImplication((expressionVariable eq !isEq) implies (operandVariable eq !expected))
            }

            if (operandVariable is RealVariable) {
                flow.addImplication((expressionVariable eq !isEq) implies (operandVariable valueNotEq expected))
            }
        } else {
            // expression == non-null const -> expression != null
            flow.addImplication((expressionVariable eq isEq) implies (operandVariable notEq null))
        }

        // We can imply type information if the constant is the left operand and is a supported primitive type.
        if (operandVariable is RealVariable && const == expression.arguments[0] && isSmartcastPrimitive(const.resolvedType.classId)) {
            flow.addImplication((expressionVariable eq isEq) implies (operandVariable typeEq const.resolvedType))
        }
    }

    private fun processEqNull(
        flow: MutableFlow,
        expression: FirExpression,
        operand: FirExpression,
        isEq: Boolean,
        lhsExitFlow: PersistentFlow? = null,
    ) {
        val operandVariable = flow.rememberVariableIfUsedOrReal(operand) ?: return
        if (operandVariable is RealVariable && lhsExitFlow != null &&
            !logicSystem.isSameValueIn(lhsExitFlow, flow, operandVariable)
        ) return

        val expressionVariable = SyntheticVariable(expression)
        flow.addImplication((expressionVariable eq isEq) implies (operandVariable eq null))
        flow.addImplication((expressionVariable eq !isEq) implies (operandVariable notEq null))
    }

    private fun processEq(
        flow: MutableFlow,
        lhsExitFlow: PersistentFlow,
        expression: FirEqualityOperatorCall,
        leftOperand: FirExpression,
        rightOperand: FirExpression,
        operation: FirOperation,
    ) {
        // Only consider the LHS variable if it has not been reassigned in the RHS.
        val leftOperandVariable = flow.rememberVariableIfUsedOrReal(leftOperand)
            .takeIf { isSameValueIn(lhsExitFlow, leftOperand, flow) }
        val rightOperandVariable = flow.rememberVariableIfUsedOrReal(rightOperand)
        if (leftOperandVariable == null && rightOperandVariable == null) return
        val expressionVariable = SyntheticVariable(expression)

        val context = ProcessEqContext(
            flow, leftOperand, rightOperand, leftOperandVariable, rightOperandVariable, expressionVariable, operation,
        )

        context.processEqNotNullContracts()
        context.processEqContractsBasedOnPrimitiveEquals()
        context.processEqContractBasedOnEqualityBound()
        context.processEqContractsForExhaustiveness()
    }

    /**
     * - LHS can't be null => RHS != null
     * - RHS can't be null => LHS != null
     *
     * Applies for both `===` and `==`.
     */
    private fun ProcessEqContext.processEqNotNullContracts() {
        fun ConeKotlinType.canBeNullConsideringLegacy(): Boolean {
            return when {
                isMarkedNullable -> true
                !canBeNull() -> false
                this is ConeFlexibleType && !lowerBound.canBeNull() ->
                    LanguageFeature.ProhibitNotNullSmartCastsBasedOnFlexibleComponentsInEqualities.isEnabled()
                else -> LanguageFeature.ProhibitIllegalNotNullSmartCastsInEqualities.isEnabled()
            }
        }

        val leftIsNullable = leftOperand.resolvedType.canBeNullConsideringLegacy()
        val rightIsNullable = rightOperand.resolvedType.canBeNullConsideringLegacy()

        // The logic system is not complex enough for second level implications when both are nullable:
        // if either `== null` then this creates the same implications as a constant null comparison,
        // otherwise the same as if the corresponding `...IsNullable` is false.
        if (leftIsNullable xor rightIsNullable) {
            val nullableOperand = if (leftIsNullable) leftOperandVariable else rightOperandVariable
            if (nullableOperand != null) {
                flow.addImplication((expressionVariable eq isEq) implies (nullableOperand notEq null))
            }
        }
    }

    /**
     * When equality is known to be primitive (identity-like):
     *  - RHS is typeOf(LHS)
     *  - LHS it typeOf(RHS)
     *
     * Equality is primitive if it is identity (`===`) or `equals` implementation is known to come from:
     *  - `Any` (final classes that don't override `equals`)
     *  - `String`
     *  - `Enum` (enum classes)
     */
    private fun ProcessEqContext.processEqContractsBasedOnPrimitiveEquals() {
        // TODO: this check should not be here (KT-87406)
        if (leftOperand.resolvedType.isMarkedNullable && rightOperand.resolvedType.isMarkedNullable) return

        fun check(aOperand: FirExpression, aOperandVariable: DataFlowVariable?, bOperandType: ConeKotlinType) {
            if (aOperandVariable !is RealVariable || equalsContract != EqualsOverrideContract.SAFE_FOR_SMART_CAST) return

            if (!bOperandType.contains { it is ConeTypeVariableType }) {
                flow.addImplication((expressionVariable eq isEq) implies (aOperandVariable typeEq bOperandType))
                return
            }

            when (val correspondingQualifiedAccess = aOperand.unwrapSmartcastExpression()) {
                is FirQualifiedAccessExpression -> correspondingQualifiedAccess.appendNonFatalDiagnostics(ConeSmartcastToTypeVariable)
                is FirResolvedQualifier -> correspondingQualifiedAccess.appendNonFatalDiagnostics(ConeSmartcastToTypeVariable)
                else -> error("Unexpected smartcast expression: ${correspondingQualifiedAccess::class.simpleName}")
            }
        }

        check(leftOperand, leftOperandVariable, rightOperand.resolvedType)
        check(rightOperand, rightOperandVariable, leftOperand.resolvedType)
    }

    /**
     * Suppose one of the operands is enum entry / object access. Then
     *  - if `==` / `===`, the other operand is not any of the "complementary" entries / classes
     *  - if `!=` / `!==`, the other operand is not this enum entry / object
     */
    private fun ProcessEqContext.processEqContractsForExhaustiveness() {
        fun FirBasedSymbol<*>.isSingleton(): Boolean = this is FirEnumEntrySymbol
                // If the object has a problematic `equals()`, it will be reported during `when` exhaustiveness analysis.
                || this is FirRegularClassSymbol && classKind.isObject

        fun addEqualityImplications(variable: DataFlowVariable?, otherOperand: FirExpression) {
            if (variable !is RealVariable) return

            val symbol = when (val other = otherOperand.unwrapSmartcastExpression()) {
                is FirPropertyAccessExpression -> other.calleeReference.toResolvedBaseSymbol()?.takeIf { it.isSingleton() }
                is FirResolvedQualifier -> other.accessedObjectSymbol?.takeIf { it.isSingleton() }
                else -> null
            }
            if (symbol == null) return
            flow.addImplication((expressionVariable eq !isEq) implies (variable valueNotEq symbol))
            val siblings = when (symbol) {
                is FirEnumEntrySymbol -> context(components) { symbol.getEnumSiblings() }
                is FirRegularClassSymbol if symbol.classKind.isObject -> context(components) { symbol.getSealedSiblings() }
                else -> null
            }
            if (!siblings.isNullOrEmpty()) {
                flow.addImplication((expressionVariable eq isEq) implies (variable valueNotEq siblings))
            }
        }

        addEqualityImplications(leftOperandVariable, rightOperand)
        addEqualityImplications(rightOperandVariable, leftOperand)
    }

    private fun ProcessEqContext.processEqContractBasedOnEqualityBound() {
        if (LanguageFeature.StrictEquals.isDisabled()) return
        if (rightOperandVariable !is RealVariable) return
        val boundForRhs = leftOperand.resolvedType.calculateEqualityBoundType(holder = components)
        if (boundForRhs != null) {
            flow.addImplication((expressionVariable eq isEq) implies (rightOperandVariable typeEq boundForRhs))
        }
    }

    private fun processDirectEqualsCall(flow: MutableFlow, expression: FirFunctionCall, callee: FirNamedFunction) {
        callee.equalityBoundTypeOfParameter?.let { boundType ->
            val argument = expression.arguments.singleOrNull() ?: return
            val argumentVariable = flow.rememberVariableIfUsedOrReal(argument)
            if (argumentVariable !is RealVariable) return
            val expressionVariable = SyntheticVariable(expression)
            flow.addImplication((expressionVariable eq true) implies (argumentVariable typeEq boundType))
        }
    }

    private inner class ProcessEqContext(
        val flow: MutableFlow,
        val leftOperand: FirExpression,
        val rightOperand: FirExpression,
        val leftOperandVariable: DataFlowVariable?,
        val rightOperandVariable: DataFlowVariable?,
        val expressionVariable: SyntheticVariable,
        val operation: FirOperation,
    ) {
        val equalsContract by lazy(LazyThreadSafetyMode.NONE) {
            when {
                operation != FirOperation.EQ && operation != FirOperation.NOT_EQ -> EqualsOverrideContract.SAFE_FOR_SMART_CAST
                else -> components.equalsOverrideContractCalculator.computeFor(leftOperand.resolvedType)
            }
        }
    }

    private val ProcessEqContext.isEq: Boolean
        get() = operation.isEq()

    // ----------------------------------- Jump -----------------------------------

    fun enterJump(jump: FirJump<*>) {
        graphBuilder.enterJump(jump)
    }

    fun exitJump(jump: FirJump<*>) {
        graphBuilder.exitJump(jump).mergeIncomingFlow()
    }

    // ----------------------------------- Check not null call -----------------------------------

    fun enterCheckNotNullCall() {
        graphBuilder.enterCall()
    }

    fun exitCheckNotNullCall(checkNotNullCall: FirCheckNotNullCall, callCompleted: Boolean) {
        val (lambdaExitNodes, exitNode = value) = graphBuilder.exitCheckNotNullCall(checkNotNullCall, callCompleted)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        exitNode.mergeIncomingFlow { _, flow ->
            @OptIn(UnresolvedExpressionTypeAccess::class) // Lambdas can have unresolved type here, similar to KT-61837
            if (checkNotNullCall.argument.coneTypeOrNull is ConeDynamicType) return@mergeIncomingFlow
            val argumentVariable = flow.rememberVariableIfUsedOrReal(checkNotNullCall.argument) ?: return@mergeIncomingFlow
            flow.commitOperationStatement(argumentVariable notEq null)
        }
    }

    // ----------------------------------- When -----------------------------------

    fun enterWhenExpression(whenExpression: FirWhenExpression) {
        graphBuilder.enterWhenExpression(whenExpression).mergeIncomingFlow()
    }

    fun enterWhenBranchCondition(whenBranch: FirWhenBranch) {
        graphBuilder.enterWhenBranchCondition(whenBranch).mergeWhenBranchEntryFlow()
    }

    private fun CFGNode<*>.mergeWhenBranchEntryFlow(): Unit = mergeIncomingFlow { _, flow ->
        val previousConditionExitNode = previousNodes.singleOrNull() as? WhenBranchConditionExitNode ?: return@mergeIncomingFlow
        val previousCondition = previousConditionExitNode.fir.condition
        if (!previousCondition.resolvedType.isBoolean) return@mergeIncomingFlow
        val previousConditionVariable = flow.getKnownVariableIfUsed(previousCondition) ?: return@mergeIncomingFlow
        flow.commitOperationStatement(previousConditionVariable eq false)
    }

    fun exitWhenBranchCondition(whenBranch: FirWhenBranch) {
        val [conditionExitNode, resultEnterNode] = graphBuilder.exitWhenBranchCondition(whenBranch)
        conditionExitNode.mergeIncomingFlow()
        resultEnterNode.mergeIncomingFlow { _, flow ->
            // If the condition is invalid, don't generate smart casts to Any or Boolean.
            if (whenBranch.condition.resolvedType.isBoolean) {
                val conditionVariable = flow.getKnownVariableIfUsed(whenBranch.condition) ?: return@mergeIncomingFlow
                flow.commitOperationStatement(conditionVariable eq true)
            }
        }
    }

    fun exitWhenBranchResult(whenBranch: FirWhenBranch) {
        graphBuilder.exitWhenBranchResult(whenBranch).mergeIncomingFlow()
    }

    fun exitWhenExpression(whenExpression: FirWhenExpression, callCompleted: Boolean) {
        val (lambdaExitNodes, pair = value) = graphBuilder.exitWhenExpression(whenExpression, callCompleted)
        val [whenExitNode, syntheticElseNode] = pair
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        syntheticElseNode?.mergeWhenBranchEntryFlow()
        whenExitNode.mergeIncomingFlow()
    }

    fun exitWhenSubjectExpression(expression: FirWhenSubjectExpression) {
        graphBuilder.exitWhenSubjectExpression(expression).mergeIncomingFlow()
    }

    // ----------------------------------- While Loop -----------------------------------

    fun enterWhileLoop(loop: FirLoop) {
        val assignedInside = context.variableAssignmentAnalyzer.enterLoop(loop)
        val [loopEnterNode, loopConditionEnterNode] = graphBuilder.enterWhileLoop(loop)
        loopEnterNode.mergeIncomingFlow()
        loopConditionEnterNode.mergeIncomingFlow { _, flow -> enterRepeatableStatement(flow, assignedInside) }
    }

    fun exitWhileLoopCondition(loop: FirLoop) {
        val [loopConditionExitNode, loopBlockEnterNode] = graphBuilder.exitWhileLoopCondition(loop)
        loopConditionExitNode.mergeIncomingFlow()
        loopBlockEnterNode.mergeIncomingFlow { _, flow ->
            if (loop.condition.resolvedType.isBoolean) {
                val conditionVariable = flow.getKnownVariableIfUsed(loop.condition) ?: return@mergeIncomingFlow
                flow.commitOperationStatement(conditionVariable eq true)
            }
        }
    }

    fun exitWhileLoop(loop: FirLoop) {
        val assignedInside = context.variableAssignmentAnalyzer.exitLoop()
        val [conditionEnterNode, blockExitNode, exitNode] = graphBuilder.exitWhileLoop(loop)
        blockExitNode.mergeIncomingFlow()
        exitNode.mergeIncomingFlow { path, flow ->
            processWhileLoopExit(path, flow, exitNode, conditionEnterNode, assignedInside)
            processLoopExit(flow, exitNode, exitNode.firstPreviousNode as LoopConditionExitNode)
        }
    }

    private fun processWhileLoopExit(
        path: FlowPath,
        flow: MutableFlow,
        node: LoopExitNode,
        conditionEnterNode: LoopConditionEnterNode,
        reassigned: Set<FirPropertySymbol>,
    ) {
        if (reassigned.isEmpty()) return
        // While analyzing the loop we might have added some backwards jumps to `conditionEnterNode` which weren't
        // there at the time its flow was computed - which is why we erased all information about `possiblyChangedVariables`
        // from it. Now that we have those edges, we can restore type information for the code after the loop.
        val conditionEnterFlow = conditionEnterNode.getFlow(path)
        val loopEnterAndContinueFlows = conditionEnterNode.previousLiveNodes.map { it.getFlow(path) }
        val conditionExitAndBreakFlows = node.previousLiveNodes.map { it.getFlow(path) }
        reassigned.forEach { symbol ->
            val variable = flow.getLocal(symbol, create = false) ?: return@forEach
            // The statement about `variable` in `conditionEnterFlow` should be empty, so to obtain the new statement
            // we can simply add the now-known input to whatever was inferred from nothing so long as the value is the same.
            val toAdd = logicSystem.or(loopEnterAndContinueFlows.map { it.getTypeStatement(variable) ?: return@forEach })
                ?.takeIf { it.isNotEmpty } ?: return@forEach
            val newStatement = logicSystem.or(conditionExitAndBreakFlows.map {
                val atExit = it.getTypeStatement(variable)
                if (logicSystem.isSameValueIn(conditionEnterFlow, it, variable)) {
                    logicSystem.and(atExit, toAdd)
                } else {
                    atExit ?: return@forEach
                }
            }) ?: return@forEach
            flow.addTypeStatement(newStatement)
        }
    }

    private fun processLoopExit(flow: MutableFlow, node: LoopExitNode, conditionExitNode: LoopConditionExitNode) {
        if (conditionExitNode.isDead || node.previousNodes.count { !it.isDead } > 1) return
        if (conditionExitNode.fir.resolvedType.isBoolean) {
            val variable = flow.getKnownVariableIfUsed(conditionExitNode.fir) ?: return
            flow.commitOperationStatement(variable eq false)
        }
    }

    private fun enterRepeatableStatement(flow: MutableFlow, reassigned: Set<FirPropertySymbol>) {
        for (symbol in reassigned) {
            val variable = flow.getLocal(symbol, create = false) ?: continue
            logicSystem.recordNewAssignment(flow, variable, context.newAssignmentIndex())
        }
    }

    // ----------------------------------- Do while Loop -----------------------------------

    fun enterDoWhileLoop(loop: FirLoop) {
        val assignedInside = context.variableAssignmentAnalyzer.enterLoop(loop)
        val [loopEnterNode, loopBlockEnterNode] = graphBuilder.enterDoWhileLoop(loop)
        loopEnterNode.mergeIncomingFlow { _, flow -> enterRepeatableStatement(flow, assignedInside) }
        loopBlockEnterNode.mergeIncomingFlow()
    }

    fun enterDoWhileLoopCondition(loop: FirLoop) {
        val [loopBlockExitNode, loopConditionEnterNode] = graphBuilder.enterDoWhileLoopCondition(loop)
        loopBlockExitNode.mergeIncomingFlow()
        loopConditionEnterNode.mergeIncomingFlow()
    }

    fun exitDoWhileLoop(loop: FirLoop) {
        context.variableAssignmentAnalyzer.exitLoop()
        val [loopConditionExitNode, loopExitNode] = graphBuilder.exitDoWhileLoop(loop)
        loopConditionExitNode.mergeIncomingFlow()
        loopExitNode.mergeIncomingFlow { _, flow ->
            processLoopExit(flow, loopExitNode, loopConditionExitNode)
        }
    }

    // ----------------------------------- Try-catch-finally -----------------------------------

    fun enterTryExpression(tryExpression: FirTryExpression) {
        val [tryExpressionEnterNode, tryMainBlockEnterNode] = graphBuilder.enterTryExpression(tryExpression)
        tryExpressionEnterNode.mergeIncomingFlow()
        tryMainBlockEnterNode.mergeIncomingFlow()
    }

    fun exitTryMainBlock() {
        graphBuilder.exitTryMainBlock().mergeIncomingFlow()
    }

    fun enterCatchClause(catch: FirCatch) {
        graphBuilder.enterCatchClause(catch).mergeIncomingFlow()
    }

    fun exitCatchClause(catch: FirCatch) {
        graphBuilder.exitCatchClause(catch).mergeIncomingFlow()
    }

    fun enterFinallyBlock() {
        val node = graphBuilder.enterFinallyBlock()
        node.mergeIncomingFlow()
        node.createAlternateFlows()
    }

    fun exitFinallyBlock() {
        graphBuilder.exitFinallyBlock().mergeIncomingFlow()
    }

    fun exitTryExpression(callCompleted: Boolean) {
        val (lambdaExitNodes, exitNode = value) = graphBuilder.exitTryExpression(callCompleted)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        exitNode.mergeIncomingFlow()
    }

    // ----------------------------------- Resolvable call -----------------------------------

    fun exitQualifiedAccessExpression(qualifiedAccessExpression: FirQualifiedAccessExpression) {
        graphBuilder.exitQualifiedAccessExpression(qualifiedAccessExpression).mergeIncomingFlow { _, flow ->
            processConditionalContract(flow, qualifiedAccessExpression, callArgsExit = null)
            processBackingFieldAccess(flow, qualifiedAccessExpression)
            processEqualsParameterAccess(flow, qualifiedAccessExpression)
        }
    }

    fun exitSmartCastExpression(smartCastExpression: FirSmartCastExpression) {
        graphBuilder.exitSmartCastExpression(smartCastExpression).mergeIncomingFlow()
    }

    fun enterSafeCallAfterNullCheck(safeCall: FirSafeCallExpression) {
        graphBuilder.enterSafeCall(safeCall).mergeIncomingFlow { _, flow ->
            val receiverVariable = flow.rememberVariableIfUsedOrReal(safeCall.receiver) ?: return@mergeIncomingFlow
            flow.commitOperationStatement(safeCall.toOperationStatement(receiverVariable))
        }
    }

    fun exitSafeCall(safeCall: FirSafeCallExpression) {
        val (lambdaExitNodes, node = value) = graphBuilder.exitSafeCall()
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow { path, flow ->
            // If there is only 1 previous node, then this is LHS of `a?.b ?: c`; then the null-case
            // edge from `a` goes directly to `c` and this node's flow already assumes `b` executed.
            if (node.previousNodes.size < 2) return@mergeIncomingFlow
            // Otherwise if the result is non-null, then `b` executed, which implies `a` is not null
            // and every statement from `b` holds.
            val expressionVariable = flow.rememberVariable(safeCall) ?: return@mergeIncomingFlow
            val previousFlow = node.lastPreviousNode.getFlow(path)

            flow.addAllConditionally(safeCall.toOperationStatement(expressionVariable), previousFlow)

            /**
             * If we have some implication about rhs of safe call in the previous flow, then we can expand them to the whole
             *   safe call variable
             *
             * a?.foo() // original call
             * subj.foo() // rhs of safe call
             *
             * previousFlow:
             *  - subj.foo() == True -> X_1
             *  - subj.foo() == False -> X_2
             *  - subj.foo() != Null -> X_3
             *  - subj.foo() == Null -> X_4
             *  - subj.foo() is NonError? -> X_5 (currently there is no returnsNonError contract but there might be in the future)
             *
             * flow:
             *  - a{|?}.foo() == True -> X_1
             *  - a{|?}.foo() == False -> X_2
             *  - a{|?}.foo() != Null -> X_3
             *  - a|.foo() == Null -> X_4
             *  - a{|?}.foo() is NonError? -> X_5 (currently there is no returnsNonError contract but there might be in the future)
             *
             * Note that for null-safe calls (?.) we don't pass implication with 'subj.foo() == Null' in the condition
             * because there are two different ways why `a?.foo()` may be `null` --
             * it's either `a` is `null` or `subj.foo()` is `null`, and we can't differentiate between them.
             * However, for error-safe calls (|.) it's unambiguous.
             */
            previousFlow.getImplications(expressionVariable)?.forEach {
                if (it.condition.operation != Operation.EqNull || safeCall.kind != NullSafe) {
                    flow.addImplication(it)
                }
            }
        }
    }

    private fun FirSafeCallExpression.toOperationStatement(receiverVariable: DataFlowVariable): OperationStatement {
        return when (kind) {
            NullSafe -> receiverVariable notEq null
            ErrorSafe -> receiverVariable.isNullableNonError()
        }
    }

    fun exitResolvedQualifierNode(resolvedQualifier: FirResolvedQualifier) {
        graphBuilder.exitResolvedQualifierNode(resolvedQualifier).mergeIncomingFlow()
    }

    fun enterCallArguments(call: FirStatement, arguments: List<FirExpression>) {
        val lambdas = arguments.mapNotNull { it.unwrapAnonymousFunctionExpression() }
        graphBuilder.enterCall(lambdas.mapTo(mutableSetOf()) { it.symbol })
        context.variableAssignmentAnalyzer.enterFunctionCall(lambdas)
        graphBuilder.enterCallArguments(call, lambdas)?.mergeIncomingFlow()
    }

    fun exitCallArguments() {
        val [splitNode, exitNode] = graphBuilder.exitCallArguments()
        splitNode?.mergeIncomingFlow()

        if (exitNode != null) {
            exitNode.mergeIncomingFlow()

            // Reset implicit receivers back to their state *before* call arguments but after explicit receiver
            // as tower resolve will use receiver types to lookup functions after call arguments have been processed.
            // TODO(KT-64094): Consider moving logic to tower resolution instead.
            resetSmartCastPositionTo(exitNode.explicitReceiverExitNode.flow)
        }
    }

    fun exitCallExplicitReceiver() {
        graphBuilder.exitCallExplicitReceiver()
    }

    fun enterFunctionCall(functionCall: FirCall) {
        val enterNode = graphBuilder.enterFunctionCall(functionCall)
        enterNode.mergeIncomingFlow()
    }

    fun exitFunctionCall(functionCall: FirCall, callCompleted: Boolean) {
        context.variableAssignmentAnalyzer.exitFunctionCall(callCompleted)
        val (lambdaExitNodes, node = value) = graphBuilder.exitFunctionCall(functionCall, callCompleted)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow { _, flow ->
            val callArgsExit = node.previousNodes.singleOrNull { it is FunctionCallEnterNode }
            processConditionalContract(flow, functionCall, callArgsExit?.flow)
        }
    }

    @CfgInternals
    fun updateCollectionLiteralNodes(
        collectionLiteral: FirCollectionLiteral,
        updatedFir: FirFunctionCall,
    ) {
        graphBuilder.updateCollectionLiteralNodes(collectionLiteral, updatedFir)
    }

    fun exitDelegatedConstructorCall(call: FirDelegatedConstructorCall, callCompleted: Boolean) {
        context.variableAssignmentAnalyzer.exitFunctionCall(callCompleted)
        val (lambdaExitNodes, node = value) = graphBuilder.exitDelegatedConstructorCall(call, callCompleted)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow()
    }

    fun enterStringConcatenationCall() {
        graphBuilder.enterCall()
    }

    fun exitStringConcatenationCall(call: FirStringConcatenationCall) {
        val (lambdaExitNodes, node = value) = graphBuilder.exitStringConcatenationCall(call)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow()
    }

    /**
     * Receiver, value arguments, context arguments
     */
    private fun FirStatement.orderedArguments(callee: FirFunction): Array<out FirExpression?>? {
        fun FirQualifiedAccessExpression.firstReceiver(): FirExpression? {
            val candidate = candidate()
            // Processing case with a candidate might be necessary for PCLA, because even top-level calls might be not fully completed
            if (candidate != null) {
                return candidate.chosenExtensionReceiverExpression() ?: candidate.dispatchReceiverExpression()
            }
            return extensionReceiver ?: dispatchReceiver
        }

        fun FirQualifiedAccessExpression.addContextArgumentsTo(target: MutableList<FirExpression?>) {
            val candidate = candidate()
            if (candidate != null) {
                candidate.contextArguments?.forEach { target.add(it.expression) }
            } else {
                contextArguments.forEach { target.add(it) }
            }
        }

        return buildList {
            val receiver = when (this@orderedArguments) {
                is FirQualifiedAccessExpression -> firstReceiver()
                is FirVariableAssignment -> (lValue as? FirQualifiedAccessExpression)?.firstReceiver()
                else -> null
            }
            add(receiver)

            if (this@orderedArguments is FirFunctionCall) {
                val argumentToParameter = resolvedArgumentMapping ?: candidate()?.argumentMapping?.unwrapAtoms() ?: return null
                val parameterToArgument = argumentToParameter.entries.associate { it.value to it.key.unwrapArgument() }
                callee.valueParameters.forEach { add(parameterToArgument[it]) }
            }

            if (this@orderedArguments is FirQualifiedAccessExpression) {
                addContextArgumentsTo(this)
            } else if (this@orderedArguments is FirVariableAssignment) {
                val lValue = lValue as? FirQualifiedAccessExpression
                lValue?.addContextArgumentsTo(this)
                add(rValue)
            }
        }.toTypedArray()
    }

    private fun processConditionalContract(
        flow: MutableFlow,
        qualifiedAccess: FirStatement,
        callArgsExit: PersistentFlow?,
        targetLambdaArgument: FirAnonymousFunction? = null, // entering lambda argument where we should process holdsIn contracts only
        // TODO: split or rewrite to simplify the cases, see KT-78107
    ) {
        // contracts has no effect on non-body resolve stages
        if (!components.transformer.baseTransformerPhase.isBodyResolve) return

        val callee: FirFunction = when (qualifiedAccess) {
            is FirFunctionCall -> qualifiedAccess.calleeReference.symbol?.fir as? FirNamedFunction
            is FirQualifiedAccessExpression -> qualifiedAccess.calleeReference.symbol?.let { it.fir as? FirProperty }?.getter
            is FirVariableAssignment -> qualifiedAccess.calleeReference?.symbol?.let { it.fir as? FirProperty }?.setter
            else -> null
        } ?: return

        if (callee.symbol.callableId == StandardClassIds.Callables.not) {
            // Special hardcoded contract for Boolean.not():
            //   returns(true) implies (this == false)
            //   returns(false) implies (this == true)
            return exitBooleanNot(flow, qualifiedAccess as FirFunctionCall)
        }

        if (qualifiedAccess is FirFunctionCall &&
            callee is FirNamedFunction &&
            callee.isEquals(session) &&
            LanguageFeature.StrictEquals.isEnabled()
        ) {
            processDirectEqualsCall(flow, qualifiedAccess, callee)
        }

        val originalFunction = callee.contractOwner().takeIf { it !== callee }
        val contractDescription = (originalFunction?.symbol ?: callee.symbol).resolvedContractDescription ?: return

        val arguments = qualifiedAccess.orderedArguments(callee) ?: return

        var hasAnyContractsToProcess = false
        val conditionalEffects: MutableList<ConeConditionalEffectDeclaration> = mutableListOf()
        val conditionalReturns: MutableList<ConeConditionalReturnsDeclaration> = mutableListOf()
        val conditionalHoldsIn: MutableList<ConeHoldsInEffectDeclaration> = mutableListOf()

        val indexOfLambdaArgument =
            if (targetLambdaArgument == null) -1
            // this is quite fragile, but -1 is because `orderedArguments` adds the receiver to the list
            else arguments.indexOfFirst { (it as? FirAnonymousFunctionExpression)?.anonymousFunction == targetLambdaArgument } - 1

        contractDescription.effects.forEach {
            val effect = it.effect
            when {
                targetLambdaArgument == null && effect is ConeConditionalEffectDeclaration -> {
                    conditionalEffects.add(effect)
                    hasAnyContractsToProcess = true
                }
                targetLambdaArgument == null && effect is ConeConditionalReturnsDeclaration -> {
                    conditionalReturns.add(effect)
                    hasAnyContractsToProcess = true
                }
                targetLambdaArgument != null && effect is ConeHoldsInEffectDeclaration
                        && effect.valueParameterReference.parameterIndex == indexOfLambdaArgument -> {
                    conditionalHoldsIn.add(effect)
                    hasAnyContractsToProcess = true
                }
            }
        }
        if (!hasAnyContractsToProcess) return

        val argumentVariablesForConditionalEffects = Array(arguments.size) { i ->
            arguments[i]?.let { argument -> flow.rememberVariableIfUsedOrReal(argument) }
        }
        val allArgumentVariables = Array(arguments.size) { i ->
            arguments[i]?.let { argument -> flow.rememberVariable(argument) }
        }

        val substitutor = getSubstitutor(callee, qualifiedAccess, originalFunction)

        fun processEffect(condition: ConeBooleanExpression, operation: Operation?) {
            val statements =
                logicSystem.approveContractStatement(condition, argumentVariablesForConditionalEffects, substitutor) {
                    logicSystem.approveOperationStatement(flow, it, removeApprovedOrImpossible = operation == null)
                        .filter { [variable, _] ->
                            // Only approve contract information for variables if it was not reassigned in a lambda.
                            // The exception is 'holdsIn' contracts, which should are applied within the lambda.
                            targetLambdaArgument != null || callArgsExit == null ||
                                    variable !is RealVariable || logicSystem.isSameValueIn(callArgsExit, flow, variable)
                        }
                } ?: return // TODO: do what if the result is known to be false?
            if (operation == null) {
                flow.addAllStatements(statements)
            } else if (qualifiedAccess is FirExpression) {
                val functionCallVariable = flow.rememberVariable(qualifiedAccess)
                if (functionCallVariable != null) {
                    flow.addAllConditionally(OperationStatement(functionCallVariable, operation), statements)
                }
            }
        }

        if (argumentVariablesForConditionalEffects.any { it != null }) {
            if (targetLambdaArgument == null) {
                for (conditionalEffect in conditionalEffects) {
                    val effect = conditionalEffect.effect as? ConeReturnsEffectDeclaration ?: continue
                    val operation = effect.value.toOperation()
                    processEffect(conditionalEffect.condition, operation)
                }
            } else {
                for (conditionHoldsIn in conditionalHoldsIn) {
                    processEffect(conditionHoldsIn.argumentsCondition, null)
                }
            }
        }

        if (targetLambdaArgument == null) {
            if (qualifiedAccess is FirExpression) {
                for (conditionalReturn in conditionalReturns) {
                    val effect = conditionalReturn.returnsEffect as? ConeReturnsEffectDeclaration ?: continue
                    if (effect.value != ConeContractConstantValues.NOT_NULL) continue
                    val statements =
                        logicSystem.approveContractStatement(
                            conditionalReturn.argumentsCondition, allArgumentVariables, substitutor, typesOnlyFromRealVars = false
                        ) {
                            logicSystem.approveOperationStatement(flow, it, removeApprovedOrImpossible = true)
                        }
                    statements?.forEach { [_, statement] ->
                        val approved = logicSystem.approveTypeStatement(flow, statement)
                        if (approved) {
                            val functionReturnCondition = OperationStatement(SyntheticVariable(qualifiedAccess), Operation.NotEqNull)
                            val functionReturnStatements =
                                logicSystem.approveOperationStatement(flow, functionReturnCondition, removeApprovedOrImpossible = true)
                            flow.addAllStatements(functionReturnStatements)
                        }
                    }
                }
            }
        }
    }

    private fun processBackingFieldAccess(flow: MutableFlow, qualifiedAccess: FirQualifiedAccessExpression) {
        val callee = qualifiedAccess.calleeReference as? FirPropertyWithExplicitBackingFieldResolvedNamedReference ?: return
        val fieldSymbol = callee.tryAccessExplicitFieldSymbol(components.context.publicApiInlineFunction?.symbol, session) ?: return
        if (isPrivateToThisInvisibleAccess(qualifiedAccess, session, fieldSymbol)) return
        val variable = flow.rememberVariable(qualifiedAccess) ?: return
        val returnType = components.returnTypeCalculator.tryCalculateReturnType(fieldSymbol).coneType
        flow.addTypeStatement(variable typeEq returnType)
    }

    private fun processEqualsParameterAccess(flow: MutableFlow, qualifiedAccess: FirQualifiedAccessExpression) {
        if (LanguageFeature.StrictEquals.isDisabled()) return
        val callee = qualifiedAccess.calleeReference as? FirResolvedNamedReference ?: return
        val symbol = callee.resolvedSymbol as? FirValueParameterSymbol ?: return
        val boundType = symbol.equalityBoundType ?: return
        val variable = flow.rememberVariable(qualifiedAccess) ?: return
        flow.addTypeStatement(variable typeEq boundType)
    }

    private fun getSubstitutor(
        callee: FirFunction,
        qualifiedAccess: FirStatement,
        originalFunction: FirFunction?,
    ): ConeSubstitutor {
        val typeParameters = when {
            callee is FirPropertyAccessor -> callee.propertySymbol.fir.typeParameters
            else -> callee.typeParameters
        }
        val typeArgumentsSubstitutor = if (typeParameters.isNotEmpty() && qualifiedAccess is FirQualifiedAccessExpression) {
            @Suppress("UNCHECKED_CAST")
            val substitutionFromArguments = typeParameters.zip(qualifiedAccess.typeArguments).map { [typeParameterRef, typeArgument] ->
                typeParameterRef.symbol to typeArgument.toConeTypeProjection().type
            }.filter { it.second != null }.toMap() as Map<FirTypeParameterSymbol, ConeKotlinType>
            substitutorByMap(substitutionFromArguments, components.session)
        } else {
            ConeSubstitutor.Empty
        }
        return if (originalFunction == null) {
            typeArgumentsSubstitutor
        } else {
            val map = originalFunction.symbol.typeParameterSymbols.zip(typeParameters.map { it.symbol.toConeType() }).toMap()
            substitutorByMap(map, components.session).chain(typeArgumentsSubstitutor)
        }
    }

    fun exitLiteralExpression(literalExpression: FirLiteralExpression) {
        if (literalExpression.hasResolvedType) return
        graphBuilder.exitLiteralExpression(literalExpression).mergeIncomingFlow()
    }

    fun enterLocalVariableDeclaration(variable: FirProperty) {
        graphBuilder.enterVariableDeclaration(variable).mergeIncomingFlow()
    }

    fun exitLocalVariableDeclaration(property: FirProperty, hadExplicitType: Boolean) {
        graphBuilder.exitVariableDeclaration(property).mergeIncomingFlow { _, flow ->
            // Create and remember local variable even if it isn't initialized yet.
            val variable = flow.getLocal(property.symbol, create = true) ?: return@mergeIncomingFlow
            val initializer = property.initializer ?: return@mergeIncomingFlow
            exitVariableInitialization(flow, initializer, property, variable, hadExplicitType, isAssignment = false)
        }
    }

    fun exitVariableAssignment(assignment: FirVariableAssignment) {
        val property = assignment.calleeReference?.toResolvedPropertySymbol()?.fir
        if (property != null && property.isEffectivelyLocal) {
            context.variableAssignmentAnalyzer.visitAssignment(property, assignment.rValue.resolvedType.refinedTypeForDataFlowOrSelf)
        }

        graphBuilder.exitVariableAssignment(assignment).mergeIncomingFlow { _, flow ->
            property ?: return@mergeIncomingFlow
            if (property.isEffectivelyLocal || property.isVal) {
                val variable = flow.rememberVariableWithoutUnwrappingAlias(assignment.lValue)
                if (variable is RealVariable) {
                    logicSystem.recordNewAssignment(flow, variable, context.newAssignmentIndex())
                    exitVariableInitialization(flow, assignment.rValue, property, variable, hasExplicitType = false, isAssignment = true)
                }
            } else {
                val variable = flow.getKnownVariableWithoutUnwrappingAlias(assignment.lValue)
                if (variable is RealVariable) {
                    logicSystem.recordNewAssignment(flow, variable, context.newAssignmentIndex())
                }
            }
            processConditionalContract(flow, assignment, callArgsExit = null)
        }
    }

    private fun exitVariableInitialization(
        flow: MutableFlow,
        initializer: FirExpression,
        property: FirProperty,
        propertyVariable: RealVariable,
        hasExplicitType: Boolean,
        isAssignment: Boolean,
    ) {
        var needToAddInitializerStatement = isAssignment

        val stability = propertyVariable.getStability(flow, components.session)
        if (stability == SmartcastStability.STABLE_VALUE || stability == SmartcastStability.CAPTURED_VARIABLE) {
            val initializerVariable = flow.rememberVariableIfUsedOrReal(initializer)
            if (!hasExplicitType && initializerVariable is RealVariable &&
                initializerVariable.getStability(flow, targetTypes = null) == SmartcastStability.STABLE_VALUE
            ) {
                // val a = ...
                // val b = a
                // if (b != null) { /* a != null */ }
                logicSystem.addLocalVariableAlias(flow, propertyVariable, initializerVariable)
            } else if (property.isImplicitWhenSubjectVariable && initializerVariable is RealVariable) {
                // `when (unstableProperty) { is A -> { /* unstableProperty is A */ } }`
                // When that happens, we want to report `unstableProperty.functionOnA()` as
                // `SMARTCAST_IMPOSSIBLE`, rather than `UNRESOLVED_REFERENCE`.
                logicSystem.addOneWayAlias(flow, propertyVariable, initializerVariable)
                logicSystem.copyImplicationsForOneWayAlias(flow, propertyVariable, initializerVariable)
            } else if (initializerVariable != null && (!property.isEffectivelyLocal || !property.isVar)) {
                // Case 1:
                //   val b = x is String // initializer is synthetic, condition is boolean
                //   if (b) { /* x is String */ }
                // Case 2:
                //   val b = x?.foo() // initializer is synthetic, condition is on nullability
                //   if (b != null) { /* x != null */ }
                // Case 3:
                //   val b = x?.foo // if `foo` is mutable, then initializer is real, but unstable
                //   if (b != null) { /* x != null, but re-reading x.foo could produce null */ }
                logicSystem.translateVariableFromConditionInStatements(flow, initializerVariable, propertyVariable) {
                    it
                }
            } else {
                needToAddInitializerStatement = needToAddInitializerStatement ||
                        // required to support REPL property approximation of local types.
                        (property.isReplSnippetDeclaration == true && !hasExplicitType) ||
                        // required for "reverse" implies - returns contracts, see KT-79220
                        (initializer is FirSmartCastExpression &&
                                flow.unwrapVariable(propertyVariable).originalType != initializer.resolvedType)
            }
        }

        if (needToAddInitializerStatement) {
            // `propertyVariable` can be an alias to `initializerVariable`, in which case this will add
            // a redundant type statement which is fine...probably
            flow.addTypeStatement(flow.unwrapVariable(propertyVariable) typeEq initializer.resolvedType)
        }
    }

    fun exitThrowExceptionNode(throwExpression: FirThrowExpression) {
        graphBuilder.exitThrowExceptionNode(throwExpression).mergeIncomingFlow()
    }

    // ----------------------------------- Boolean operators -----------------------------------

    fun enterBooleanOperatorExpression(booleanOperatorExpression: FirBooleanOperatorExpression): BooleanOperatorExitNode? {
        val node = graphBuilder.enterBooleanOperatorExpression(booleanOperatorExpression)
        node.mergeIncomingFlow()
        if (!LanguageFeature.SmartCastsFromAdjacentWhenConditions.isEnabled()) return null
        if (booleanOperatorExpression.kind != LogicOperationKind.AND ||
            (booleanOperatorExpression.leftOperand as? FirTypeOperatorCall)?.operation != FirOperation.IS
        ) return null

        val branchEnter = node.singleLiveNormalPredecessor() as? WhenBranchConditionEnterNode ?: return null
        if (branchEnter.fir.condition !== booleanOperatorExpression) return null
        val previousBranchExit = branchEnter.singleLiveNormalPredecessor() as? WhenBranchConditionExitNode ?: return null
        val previousExit = previousBranchExit.singleLiveNormalPredecessor() as? BooleanOperatorExitNode ?: return null
        if (previousBranchExit.fir.condition !== previousExit.fir || previousExit.fir.kind != LogicOperationKind.AND ||
            (previousExit.fir.leftOperand as? FirTypeOperatorCall)?.operation != FirOperation.IS
        ) return null
        val equality = previousExit.fir.rightOperand as? FirEqualityOperatorCall ?: return null
        if (equality.operation != FirOperation.EQ || equality.arguments.size != 2 ||
            (equality.arguments[1] as? FirLiteralExpression)?.kind != ConstantValueKind.Null
        ) return null
        return previousExit
    }

    private fun CFGNode<*>.singleLiveNormalPredecessor(): CFGNode<*>? {
        val predecessor = previousNodes.singleOrNull() ?: return null
        if (isDead || predecessor.isDead || predecessor.owner !== owner ||
            alternateFlowPaths.isNotEmpty() || predecessor.alternateFlowPaths.isNotEmpty()
        ) return null
        val edge = edgeFrom(predecessor)
        return predecessor.takeIf { edge.kind == EdgeKind.Forward && edge.label == NormalPath }
    }

    fun exitLeftBooleanOperatorExpressionArgument(
        booleanOperatorExpression: FirBooleanOperatorExpression,
        previousConditionExit: BooleanOperatorExitNode?,
    ) {
        val [leftExitNode, rightEnterNode] = graphBuilder.exitLeftBooleanOperatorExpressionArgument(booleanOperatorExpression)
        if (previousConditionExit == null) {
            leftExitNode.mergeIncomingFlow()
        } else {
            leftExitNode.mergeIncomingFlow { path, flow ->
                if (path == FlowPath.Default &&
                    previousConditionExit.owner === leftExitNode.owner &&
                    rightEnterNode.singleLiveNormalPredecessor() === leftExitNode
                ) {
                    val typeNode = leftExitNode.singleLiveNormalPredecessor() as? TypeOperatorCallNode ?: return@mergeIncomingFlow
                    val newTest = typeNode.fir
                    if (booleanOperatorExpression.leftOperand === newTest &&
                        flow.getKnownVariableIfUsed(newTest) == SyntheticVariable(newTest)
                    ) {
                        flow.addAdjacentWhenConditionImplication(previousConditionExit, newTest)
                    }
                }
            }
        }
        rightEnterNode.mergeIncomingFlow { _, flow ->
            val leftOperandVariable = flow.getKnownVariableIfUsed(booleanOperatorExpression.leftOperand) ?: return@mergeIncomingFlow
            val saturatingValue = booleanOperatorExpression.kind != LogicOperationKind.AND
            flow.commitOperationStatement(leftOperandVariable eq !saturatingValue)
        }
    }

    /**
     * The previous branch failed (A && B). If the new test establishes A again, B must
     * have been false for the same stable subject and member. Record that implication
     * before the fork so the usual Boolean commits and translations handle it.
     */
    private fun MutableFlow.addAdjacentWhenConditionImplication(previousExit: BooleanOperatorExitNode, newTest: FirTypeOperatorCall) {
        val oldTest = previousExit.fir.leftOperand as? FirTypeOperatorCall ?: return
        val equality = previousExit.fir.rightOperand as? FirEqualityOperatorCall ?: return
        if (oldTest === newTest || oldTest.operation != FirOperation.IS || newTest.operation != FirOperation.IS ||
            equality.operation != FirOperation.EQ ||
            oldTest.nonFatalDiagnostics.isNotEmpty() || newTest.nonFatalDiagnostics.isNotEmpty() ||
            !previousExit.fir.resolvedType.isBoolean || !oldTest.resolvedType.isBoolean ||
            !newTest.resolvedType.isBoolean || !equality.resolvedType.isBoolean
        ) return
        if (equality.arguments.size != 2 || (equality.arguments[1] as? FirLiteralExpression)?.kind != ConstantValueKind.Null) return

        val oldLeft = previousExit.leftOperandNode as? BooleanOperatorExitLeftOperandNode ?: return
        val oldTypeNode = oldLeft.singleLiveNormalPredecessor() as? TypeOperatorCallNode ?: return
        if (oldTypeNode.fir !== oldTest || oldLeft.fir !== previousExit.fir || oldLeft.owner !== previousExit.owner) return
        val oldRight = previousExit.rightOperandNode as? EqualityOperatorCallNode ?: return
        if (previousExit.previousNodes.size != 2 || oldLeft !in previousExit.previousNodes || oldRight !in previousExit.previousNodes) return
        val leftEdge = previousExit.edgeFrom(oldLeft)
        if (leftEdge.kind != EdgeKind.Forward || leftEdge.label != NormalPath) return
        if (oldRight.fir !== equality || oldRight.owner !== previousExit.owner || oldRight.isDead ||
            !oldRight.flowInitialized || oldRight.alternateFlowPaths.isNotEmpty()
        ) return
        val rightEdge = previousExit.edgeFrom(oldRight)
        if (rightEdge.kind != EdgeKind.Forward || rightEdge.label != NormalPath) return
        val oldFlow = oldRight.flow

        val oldType = oldTest.conversionTypeRef.coneTypeSafe<ConeClassLikeType>() ?: return
        val newType = newTest.conversionTypeRef.coneTypeSafe<ConeClassLikeType>() ?: return
        if (oldType is ConeErrorType || newType is ConeErrorType ||
            oldType.isMarkedNullable || newType.isMarkedNullable ||
            oldType.typeArguments.isNotEmpty() || newType.typeArguments.isNotEmpty() ||
            oldType.abbreviatedType != null || newType.abbreviatedType != null || oldType != newType
        ) return
        val testedClass = oldType.toSymbol() as? FirRegularClassSymbol ?: return
        if (newType.toSymbol() !== testedClass || testedClass.classKind != ClassKind.CLASS ||
            !testedClass.isFinal || testedClass.isExpect || testedClass.isExternal ||
            testedClass.moduleData !== session.moduleData ||
            (testedClass.origin != FirDeclarationOrigin.Source && testedClass.origin != FirDeclarationOrigin.Precompiled)
        ) return

        val memberAccess = equality.arguments[0].directPropertyAccess() ?: return
        if (memberAccess is FirWhenSubjectExpression || memberAccess.extensionReceiver != null ||
            memberAccess.contextArguments.isNotEmpty() || memberAccess.explicitReceiver == null
        ) return
        val dispatch = memberAccess.dispatchReceiver?.directPropertyAccess() ?: return
        val parameter = dispatch.directParameterSymbol() ?: return
        if (memberAccess.explicitReceiver?.directPropertyAccess()?.directParameterSymbol() !== parameter) return
        val memberSymbol = memberAccess.calleeReference.toResolvedPropertySymbol(discardErrorReference = true) ?: return
        val property = memberSymbol.fir
        val getter = property.getter as? FirDefaultPropertyAccessor ?: return
        if (property.moduleData !== session.moduleData || memberSymbol.getContainingClassSymbol() !== testedClass) return
        // Class members loaded from the current module's incremental cache have Library origin.
        // The declaring class has Precompiled origin. Current compiler-produced caches preserve
        // interface delegation forwarding properties as OPEN, excluded by exact member finality below.
        when (testedClass.origin) {
            FirDeclarationOrigin.Source -> if (property.origin != FirDeclarationOrigin.Source) return
            FirDeclarationOrigin.Precompiled -> if (property.origin != FirDeclarationOrigin.Library) return
            else -> return
        }
        if (!property.isVal || !memberSymbol.isFinal || property.isExpect || property.isExternal ||
            getter.isExternal || getter.isInline || getter.visibility != property.visibility ||
            property.isDelegatedProperty || property.delegate != null || property.receiverParameter != null ||
            property.contextParameters.isNotEmpty()
        ) return
        val memberType = memberSymbol.resolvedReturnType as? ConeClassLikeType ?: return
        if (memberType is ConeErrorType || !memberType.isMarkedNullable ||
            memberType.typeArguments.isNotEmpty() || memberType.abbreviatedType != null ||
            memberType.toSymbol() !is FirRegularClassSymbol
        ) return

        val oldSubject = oldTest.argument.directPropertyAccess() ?: return
        val newSubject = newTest.argument.directPropertyAccess() ?: return
        if (oldSubject.dispatchReceiver != null || oldSubject.extensionReceiver != null ||
            newSubject.dispatchReceiver != null || newSubject.extensionReceiver != null ||
            oldSubject.explicitReceiver != null || newSubject.explicitReceiver != null ||
            oldSubject.contextArguments.isNotEmpty() || newSubject.contextArguments.isNotEmpty()
        ) return
        if (oldSubject is FirWhenSubjectExpression || newSubject is FirWhenSubjectExpression) {
            if (oldSubject !is FirWhenSubjectExpression || newSubject !is FirWhenSubjectExpression) return
            val subject = oldSubject.whenSubjectVariable ?: return
            if (newSubject.whenSubjectVariable !== subject || !subject.isImplicitWhenSubjectVariable || !subject.isVal ||
                oldSubject.calleeReference.toResolvedPropertySymbol(discardErrorReference = true) !== subject.symbol ||
                newSubject.calleeReference.toResolvedPropertySymbol(discardErrorReference = true) !== subject.symbol ||
                subject.initializer?.directPropertyAccess()?.directParameterSymbol() !== parameter
            ) return
        } else if (oldSubject.directParameterSymbol() !== parameter || newSubject.directParameterSymbol() !== parameter) {
            return
        }

        val oldParameter = oldFlow.getVariableIfKnown(dispatch) as? RealVariable ?: return
        val currentParameter = getVariableIfKnown(dispatch) as? RealVariable ?: return
        if (oldParameter.symbol !== parameter || oldParameter.isImplicit || oldParameter != currentParameter ||
            oldFlow.unwrapVariable(oldParameter) != oldParameter || unwrapVariable(currentParameter) != currentParameter ||
            oldFlow.getVariableIfKnown(oldSubject)?.let { oldFlow.unwrapVariable(it) } != oldParameter ||
            getVariableIfKnown(newSubject)?.let { unwrapVariable(it) } != currentParameter
        ) return

        val equalityVariable = SyntheticVariable(equality)
        val effect = oldFlow.getImplications(equalityVariable)?.singleOrNull {
            it.condition == (equalityVariable eq false) && (it.effect as? OperationStatement)?.operation == Operation.NotEqNull
        }?.effect ?: return
        val oldMember = effect.variable as? RealVariable ?: return
        if (oldFlow.getVariableIfKnown(memberAccess) != oldMember) return
        val member = getVariableIfKnown(oldMember) ?: return
        if (member.symbol !== memberSymbol || member.isImplicit ||
            member.dispatchReceiver != currentParameter || member.extensionReceiver != null ||
            oldFlow.unwrapVariable(oldMember) != oldMember || unwrapVariable(member) != member ||
            !logicSystem.isSameValueIn(oldFlow, this, oldParameter) || !logicSystem.isSameValueIn(oldFlow, this, member)
        ) return
        if (oldParameter.getStability(oldFlow, targetTypes = null) != SmartcastStability.STABLE_VALUE ||
            currentParameter.getStability(this, targetTypes = null) != SmartcastStability.STABLE_VALUE ||
            oldMember.getStability(oldFlow, targetTypes = null) != SmartcastStability.STABLE_VALUE ||
            member.getStability(this, targetTypes = null) != SmartcastStability.STABLE_VALUE
        ) return

        addImplication(SyntheticVariable(newTest) eq true implies (member typeEq StandardTypes.Any))
    }

    private fun FirExpression.directPropertyAccess(): FirPropertyAccessExpression? {
        val expression = if (this is FirSmartCastExpression) {
            if (!isStable) return null
            originalExpression
        } else this
        return expression as? FirPropertyAccessExpression
    }

    private fun FirPropertyAccessExpression.directParameterSymbol(): FirValueParameterSymbol? {
        if (this is FirWhenSubjectExpression || explicitReceiver != null || dispatchReceiver != null ||
            extensionReceiver != null || contextArguments.isNotEmpty()
        ) return null
        val parameter = calleeReference.toResolvedValueParameterSymbol(discardErrorReference = true) ?: return null
        return parameter.takeIf {
            it.fir.valueParameterKind == FirValueParameterKind.Regular &&
                    it.fir.origin == FirDeclarationOrigin.Source && it.fir.source?.kind is KtRealSourceElementKind
        }
    }

    fun exitBooleanOperatorExpression(booleanOperatorExpression: FirBooleanOperatorExpression) {
        graphBuilder.exitBooleanOperatorExpression(booleanOperatorExpression).mergeBooleanLogicOperatorFlow()
    }

    private fun BooleanOperatorExitNode.mergeBooleanLogicOperatorFlow(): Unit = mergeIncomingFlow { path, flow ->
        val inferMoreImplications =
            LanguageFeature.InferMoreImplicationsFromBooleanExpressions.isEnabled()

        // The saturating value is one that, when returned by any argument, also has to be returned by the entire expression:
        // `true` for `||` and `false` for `&&`.
        val saturatingValue = fir.kind != LogicOperationKind.AND
        val flowFromLeft = leftOperandNode.getFlow(path)
        val flowFromRight = rightOperandNode.getFlow(path)
        // Not checking this variable for reassignments is safe because the only statement we will approve on it is
        // `leftVariable eq saturatingValue`, which implies that the right side, along with any assignments in it,
        // did not execute at all due to short-circuiting.
        val leftVariable = flowFromLeft.takeIf { fir.leftOperand.resolvedType.isBoolean }?.getKnownVariableIfUsed(fir.leftOperand)
        val rightVariable = flowFromRight.takeIf { fir.rightOperand.resolvedType.isBoolean }?.getKnownVariableIfUsed(fir.rightOperand)

        when {
            // If RHS cannot terminate, then LHS *has* to be saturating, otherwise the entire expression won't terminate.
            !isDead && rightOperandNode.isDead -> {
                if (leftVariable != null) {
                    flow.commitOperationStatement(leftVariable eq saturatingValue)
                }
            }

            // Value of the expression = value of the right hand side.
            inferMoreImplications && fir.leftOperand.booleanLiteralValue == !saturatingValue -> {
                if (rightVariable != null) {
                    logicSystem.translateVariableFromConditionInStatements(flow, rightVariable, SyntheticVariable(fir))
                }
            }

            // Value of the expression = value of the left hand side.
            inferMoreImplications && fir.rightOperand.booleanLiteralValue == !saturatingValue -> {
                if (leftVariable != null) {
                    logicSystem.translateVariableFromConditionInStatements(flow, leftVariable, SyntheticVariable(fir))
                }
            }

            else -> {
                val statementsFromRight = flow.getTypeStatementsNotInheritedFrom(flowFromRight)

                // The right argument is only evaluated if the left argument is not saturating, so the statements
                // returned by this function always include those implied by `leftVariable eq !saturatingValue`.
                fun getStatementsWhenRightArgumentIs(value: Boolean) =
                    if (rightVariable != null) logicSystem.andForTypeStatements(
                        statementsFromRight,
                        logicSystem.approveOperationStatement(flowFromRight, rightVariable eq value),
                    ) else statementsFromRight

                // If the result is not saturating, then both sides executed and are not saturating.
                val whenNotSaturating = getStatementsWhenRightArgumentIs(!saturatingValue)
                // If the result is saturating, then either the left side is saturating and the right side did not execute,
                // or both sides executed, the left side is not saturating, and the right side is saturating.
                val whenSaturating = if (leftVariable != null && (rightVariable != null || inferMoreImplications)) {
                    logicSystem.orForTypeStatements(
                        logicSystem.approveOperationStatement(flowFromLeft, leftVariable eq saturatingValue),
                        if (inferMoreImplications) {
                            getStatementsWhenRightArgumentIs(saturatingValue)
                        } else {
                            logicSystem.approveOperationStatement(flowFromRight, rightVariable!! eq saturatingValue)
                        }
                    )
                } else emptyMap()
                if (inferMoreImplications) {
                    // The entire boolean expression has to be true or false, so the `or` of the two is always correct.
                    flow.addAllStatements(logicSystem.orForTypeStatements(whenSaturating, whenNotSaturating))
                }
                val operatorVariable = SyntheticVariable(fir)
                flow.addAllConditionally(operatorVariable eq saturatingValue, whenSaturating)
                flow.addAllConditionally(operatorVariable eq !saturatingValue, whenNotSaturating)
            }
        }
    }

    private fun exitBooleanNot(flow: MutableFlow, expression: FirFunctionCall) {
        // Processing case with a candidate might be necessary for PCLA, because even top-level calls might be not fully completed
        val argument = expression.candidate()?.dispatchReceiverExpression() ?: expression.dispatchReceiver!!
        val argumentVariable = flow.getKnownVariableIfUsed(argument) ?: return
        val expressionVariable = SyntheticVariable(expression)
        // Alternatively: (expression == true => argument == false) && (expression == false => argument == true)
        // Which implementation is faster and/or consumes less memory is an open question.
        logicSystem.translateVariableFromConditionInStatements(flow, argumentVariable, expressionVariable) {
            when (it.condition.operation) {
                Operation.EqTrue -> expressionVariable eq false implies it.effect
                Operation.EqFalse -> expressionVariable eq true implies it.effect
                // `argumentVariable eq/notEq null` shouldn't exist since `argumentVariable` is presumably `Boolean`
                else -> null
            }
        }
    }

    // ----------------------------------- Annotations -----------------------------------

    @ArrayLiteralResolution
    fun enterAnnotation() {
        graphBuilder.enterFakeExpression().mergeIncomingFlow()
    }

    @ArrayLiteralResolution
    fun exitAnnotation() {
        graphBuilder.exitFakeExpression()
        resetSmartCastPosition() // rollback to position before annotation
    }

    fun enterAnnotationCall() {
        graphBuilder.enterFakeExpression().mergeIncomingFlow()
    }

    // See also `exitFunctionCall`
    fun exitAnnotationCall() {
        context.variableAssignmentAnalyzer.exitFunctionCall(callCompleted = true)

        // node is exit node of fake graph
        // this graph will be dropped later as part of `exitAnnotation()` call
        val (lambdaExitNodes, node = value) = graphBuilder.exitAnnotationCall()
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow()

        graphBuilder.exitFakeExpression()
        resetSmartCastPosition() // rollback to position before annotation
    }

    // ----------------------------------- Init block -----------------------------------

    fun enterInitBlock(initBlock: FirAnonymousInitializer) {
        context.variableAssignmentAnalyzer.enterAnonymousInitializer(initBlock)
        graphBuilder.enterInitBlock(initBlock).mergeIncomingFlow()
    }

    fun exitInitBlock(initBlock: FirAnonymousInitializer): ControlFlowGraph {
        context.variableAssignmentAnalyzer.exitAnonymousInitializer(initBlock)
        val [node, controlFlowGraph] = graphBuilder.exitInitBlock()
        node.mergeIncomingFlow()
        return controlFlowGraph
    }

    // ----------------------------------- Contract description -----------------------------------

    fun enterContractDescription() {
        graphBuilder.enterFakeExpression().mergeIncomingFlow()
    }

    fun exitContractDescription() {
        graphBuilder.exitFakeExpression()
    }

    // ----------------------------------- Elvis -----------------------------------

    fun enterElvis(elvisExpression: FirElvisExpression) {
        graphBuilder.enterElvis(elvisExpression)
    }

    fun exitElvisLhs(elvisExpression: FirElvisExpression) {
        val [lhsExitNode, lhsIsNotNullNode, rhsEnterNode] = graphBuilder.exitElvisLhs(elvisExpression)
        lhsExitNode.mergeIncomingFlow()
        lhsIsNotNullNode.mergeIncomingFlow { _, flow ->
            val lhs = flow.rememberVariableIfUsedOrReal(elvisExpression.lhs) ?: return@mergeIncomingFlow
            flow.commitOperationStatement(lhs notEq null)
        }
        rhsEnterNode.mergeIncomingFlow { _, flow ->
            val lhs = flow.rememberVariableIfUsedOrReal(elvisExpression.lhs) ?: return@mergeIncomingFlow
            flow.commitOperationStatement(lhs eq null)
        }
    }

    fun exitElvis(elvisExpression: FirElvisExpression, isLhsNotNull: Boolean, callCompleted: Boolean) {
        val (lambdaExitNodes, node = value) = graphBuilder.exitElvis(isLhsNotNull, callCompleted)
        lambdaExitNodes.forEach { it.mergeIncomingFlow() }
        node.mergeIncomingFlow { path, flow ->
            // If LHS is never null, then the edge from RHS is dead and this node's flow already contains
            // all statements from LHS unconditionally.
            if (isLhsNotNull) return@mergeIncomingFlow

            val elvisVariable = SyntheticVariable(elvisExpression)

            // If (x ?: null) != null then x != null
            @OptIn(UnresolvedExpressionTypeAccess::class) // Lambdas can have unresolved type here, see KT-61837
            if (elvisExpression.rhs.coneTypeOrNull?.isNullableNothing == true) {
                val lhsVariable = flow.rememberVariableIfUsedOrReal(elvisExpression.lhs)
                if (lhsVariable != null) {
                    flow.addImplication((elvisVariable notEq null) implies (lhsVariable notEq null))
                }
            }

            // If (null ?: x) != null then x != null
            @OptIn(UnresolvedExpressionTypeAccess::class) // Lambdas can have unresolved type here, see KT-61837
            if (elvisExpression.lhs.coneTypeOrNull?.isNullableNothing == true) {
                val rhsVariable = flow.rememberVariableIfUsedOrReal(elvisExpression.rhs)
                if (rhsVariable != null) {
                    flow.addImplication((elvisVariable notEq null) implies (rhsVariable notEq null))
                }
            }

            // For any predicate P(x), if P(v) != P(u ?: v) then u != null. In general this requires two levels of
            // implications, but for constant v the logic system can handle some basic cases of P(x).
            val rhs = (elvisExpression.rhs as? FirLiteralExpression)?.value as? Boolean
            if (rhs != null) {
                flow.addAllConditionally(elvisVariable eq !rhs, node.firstPreviousNode.getFlow(path))
            }
        }
    }

    // Callable reference

    fun exitCallableReference(callableReferenceAccess: FirCallableReferenceAccess) {
        graphBuilder.exitCallableReference(callableReferenceAccess).mergeIncomingFlow()
    }

    fun exitGetClassCall(getClassCall: FirGetClassCall) {
        graphBuilder.exitGetClassCall(getClassCall).mergeIncomingFlow()
    }

    // ------------------------------------------------------ Utils ------------------------------------------------------

    // The data flow state from which type statements are taken during expression resolution.
    // Should normally be equal to `graphBuilder.lastNode`, but one exception is between exiting call
    // arguments and exiting the call itself, where smart casting does not use information from the arguments.
    var currentSmartCastPosition: Flow? = null
        private set

    private fun CFGNode<*>.buildDefaultFlow(
        builder: (FlowPath, MutableFlow) -> Unit,
    ): MutableFlow {
        val previousFlows = mutableListOf<PersistentFlow>()
        val statementFlows = mutableListOf<PersistentFlow>()

        for (node in previousNodes) {
            val edge = edgeFrom(node)
            if (!usedInDfa(edge)) continue

            // For CFGNodes that are the end of alternate flows, use the alternate flow associated with the edge label.
            val flow = if (node is FinallyBlockExitNode) {
                val alternatePath = FlowPath.CfgEdge(edge.label, node.fir)
                node.getAlternateFlow(alternatePath) ?: node.flow
            } else {
                node.flow
            }
            previousFlows.add(flow)
            if (edge.label != PostponedPath) {
                statementFlows.add(flow)
            }
        }

        val result = logicSystem.joinFlow(previousFlows, statementFlows, isUnion)

        if (graphBuilder.lastNodeOrNull == this) {
            if (currentSmartCastPosition == null || currentSmartCastPosition != previousFlows.singleOrNull()) {
                // Force-update the receiver stack as merging multiple flows might have changed receivers' type statements.
                resetSmartCastPositionTo(result)
            } else {
                // Receiver stack should already be up-to-date, only need to swap the flow for explicit lookups.
                currentSmartCastPosition = result
            }
        }

        builder(FlowPath.Default, result)
        return result
    }

    private fun CFGNode<*>.buildAlternateFlow(
        path: FlowPath.CfgEdge,
        builder: (FlowPath, MutableFlow) -> Unit,
    ): MutableFlow {
        val alternateFlowStart = this is FinallyBlockEnterNode
        val previousFlows = mutableListOf<PersistentFlow>()
        val statementFlows = mutableListOf<PersistentFlow>()

        for (node in previousNodes) {
            val edge = edgeFrom(node)
            if (!usedInDfa(edge)) continue

            // For CFGNodes that cause alternate flow paths to be created, only edges with matching labels should be merged. However, when
            // an alternate flow is being propagated through one of these CFGNodes - i.e., when the FirElements do not match - only
            // NormalPath edges should be merged.
            if (alternateFlowStart) {
                if (path.fir == this.fir && edge.label != path.label) {
                    continue
                } else if (path.fir != this.fir && edge.label != NormalPath) {
                    continue
                }
            }

            val flow = node.getAlternateFlow(path) ?: node.flow
            previousFlows.add(flow)
            if (edge.label != PostponedPath) {
                statementFlows.add(flow)
            }
        }

        val result = logicSystem.joinFlow(previousFlows, statementFlows, isUnion)
        builder(path, result)
        return result
    }

    // Generally when calling some method on `graphBuilder`, one of the nodes it returns is the new `lastNode`.
    // In that case `mergeIncomingFlow` will automatically ensure consistency once called on that node.
    private fun CFGNode<*>.mergeIncomingFlow(
        builder: (FlowPath, MutableFlow) -> Unit = { _, _ -> },
    ) {
        // Always build the default flow path for all nodes.
        val mutableDefaultFlow = buildDefaultFlow(builder)
        val defaultFlow = mutableDefaultFlow.freeze().also { this.flow = it }
        if (currentSmartCastPosition === mutableDefaultFlow) {
            currentSmartCastPosition = defaultFlow
        }

        // Propagate alternate flows from previous nodes.
        propagateAlternateFlows(builder)
    }

    private fun CFGNode<*>.propagateAlternateFlows(
        builder: (FlowPath, MutableFlow) -> Unit,
    ) {
        val propagatedPaths = mutableSetOf<FlowPath>()
        for (node in previousNodes) {
            if (node.alternateFlowPaths.isEmpty()) continue

            val edge = edgeFrom(node)
            // Only propagate alternate flows which originate along a normal path edge and are used in DFA.
            if (edge.label != NormalPath || !usedInDfa(edge)) continue

            for (path in node.alternateFlowPaths) {
                // If the source node is the end of alternate flows, do not propagate the alternate flows which have ended.
                if (path !is FlowPath.CfgEdge || !graphBuilder.withinFinallyBlock(path.fir)) continue

                if (propagatedPaths.add(path)) {
                    addAlternateFlow(path, buildAlternateFlow(path, builder).freeze())
                }
            }
        }
    }

    private fun CFGNode<*>.createAlternateFlows(
        builder: (FlowPath, MutableFlow) -> Unit = { _, _ -> },
    ) {
        val createdLabels = mutableSetOf<EdgeLabel>()
        for (node in previousNodes) {
            val edge = edgeFrom(node)
            if (edge.label == UncaughtExceptionPath || !usedInDfa(edge)) continue

            if (createdLabels.add(edge.label)) {
                val path = FlowPath.CfgEdge(edge.label, this.fir)
                addAlternateFlow(path, buildAlternateFlow(path, builder).freeze())
            }
        }
    }

    private fun CFGNode<*>.getFlow(path: FlowPath): PersistentFlow {
        return when (path) {
            FlowPath.Default -> flow
            else -> getAlternateFlow(path) ?: error("no alternate flow for $path")
        }
    }

    // In rare cases (like after exiting functions) after adding more nodes `graphBuilder` will revert the current
    // state to a previously created node, so none of the nodes it returned are `lastNode` and `mergeIncomingFlow`
    // will not ensure the smart cast position is auto-advanced. In that case an explicit call to `resetSmartCastPosition`
    // is needed to roll back to that previously created node's state.
    fun resetSmartCastPosition() {
        resetSmartCastPositionTo(graphBuilder.lastNodeOrNull?.flow)
    }

    // This method can be used to change the smart cast state to some node that is not the one at which the graph
    // builder is currently stopped. This is temporary: adding any more nodes to the graph will restart tracking
    // of the current position in the graph.
    private fun resetSmartCastPositionTo(flow: Flow?) {
        val previous = currentSmartCastPosition
        if (previous == flow) return
        receiverStack.implicitValues.forEach {
            val variable = RealVariable.implicit(it.boundSymbol, it.originalType)
            val newStatement = flow?.getTypeStatement(variable)
            if (newStatement != previous?.getTypeStatement(variable)) {
                implicitUpdated(newStatement ?: MutableTypeStatement(variable))
            }
        }
        currentSmartCastPosition = flow
    }

    private fun isSameValueIn(other: Flow, fir: FirExpression, original: Flow): Boolean {
        val variable = other.getKnownVariableWithoutUnwrappingAlias(fir)
        return variable !is RealVariable || logicSystem.isSameValueIn(other, original, variable)
    }

    private fun MutableFlow.addImplication(statement: Implication) {
        logicSystem.addImplication(this, statement)
    }

    private fun MutableFlow.addTypeStatement(info: TypeStatement) {
        val newStatement = logicSystem.addTypeStatement(this, info) ?: return
        val dataFlowVariable = newStatement.variable
        if (dataFlowVariable is RealVariable && dataFlowVariable.isImplicit && this === currentSmartCastPosition) {
            implicitUpdated(newStatement)
        }
    }

    private fun MutableFlow.addAllStatements(statements: TypeStatements) {
        statements.values.forEach { addTypeStatement(it) }
    }

    private fun MutableFlow.addAllConditionally(condition: OperationStatement, statements: TypeStatements) {
        statements.values.forEach { addImplication(condition implies it) }
    }

    private fun MutableFlow.addAllConditionally(condition: OperationStatement, from: Flow) {
        addAllConditionally(condition, getTypeStatementsNotInheritedFrom(from))
    }

    // Merging flow from two nodes can discard type statements. `mergedFlow.getTypeStatementsNotInheritedFrom(parentFlow)`
    // will produce the statements that were discarded (and maybe some that weren't).
    private fun MutableFlow.getTypeStatementsNotInheritedFrom(parent: Flow): TypeStatements =
        buildMap {
            parent.knownVariables.forEach {
                if (unwrapVariable(it) != it) return@forEach // will add a statement for the aliased variable instead
                val statement = parent.getTypeStatement(it)
                if (statement != null && statement != getTypeStatement(it)) put(it, statement)
            }
        }

    private fun MutableFlow.commitOperationStatement(statement: OperationStatement) {
        addAllStatements(logicSystem.approveOperationStatement(this, statement, removeApprovedOrImpossible = true))
    }

    fun Flow.getKnownVariableWithoutUnwrappingAlias(fir: FirExpression): DataFlowVariable? {
        return getVariableIfKnown(fir, unwrapAliasInReceivers = { unwrapVariableIfStable(it) })
    }

    private fun MutableFlow.rememberVariableWithoutUnwrappingAlias(fir: FirExpression): DataFlowVariable? {
        return remember(fir, unwrapAliasInReceivers = { unwrapVariableIfStable(it) })
    }

    // Use this when making non-type statements, such as `variable eq true`.
    // Returns null if the statement would be useless (the variable has not been used in any implications).
    private fun Flow.getKnownVariableIfUsed(fir: FirExpression): DataFlowVariable? {
        return getVariableIfKnown(fir, unwrapAlias = { unwrapVariableIfStable(it) })
            ?.takeIf { !getImplications(it).isNullOrEmpty() }
    }

    // Use this when making type statements, such as `variable typeEq ...` or `variable notEq null`.
    // Returns null if the statement would be useless (the variable is synthetic and has not been used in any implications).
    private fun MutableFlow.rememberVariableIfUsedOrReal(fir: FirExpression): DataFlowVariable? {
        return rememberVariable(fir)
            ?.takeIf { it.isReal() || !getImplications(it).isNullOrEmpty() }
    }

    // Use this for variables on the left side of an implication if `fir` could be a variable access. Most statements
    // that create implications are not variable accesses, in which case `SyntheticVariable` can be created directly.
    // Returns null only if the variable is an unstable alias, and so cannot be used at all.
    private fun MutableFlow.rememberVariable(fir: FirExpression): DataFlowVariable? {
        return remember(fir, unwrapAlias = { unwrapVariableIfStable(it) })
    }

    fun getOrCreateVariable(fir: FirExpression): DataFlowVariable? {
        val flow = currentSmartCastPosition
        return flow?.getVariable(fir, unwrapAlias = { flow.unwrapVariableIfStable(it) })
    }

    private fun Flow.unwrapVariableIfStable(variable: RealVariable): RealVariable? {
        val unwrappedVariable = unwrapVariable(variable)

        if (unwrappedVariable != variable) {
            context(context) {
                return if (variable.isUnstableLocalVariable(types = null)) null else unwrappedVariable
            }
        }

        return unwrappedVariable
    }

    private fun MutableFlow.getLocal(symbol: FirPropertySymbol, create: Boolean): RealVariable? {
        // In the REPL, "local" variables are actually REPL-snippet class-level properties.
        // These properties will have a dispatcher receiver, so they need to be created with a dispatch variable.
        val dispatchReceiver = symbol.dispatchReceiverType?.let { type ->
            RealVariable.implicit(type.toSymbol() ?: return null, type)
            val prototype = RealVariable.implicit(type.toSymbol() ?: return null, type)
            val actual = if (create) prototype else getVariableIfKnown(prototype)
            actual ?: return null
        }

        val prototype = RealVariable(
            symbol = symbol,
            isImplicit = false,
            dispatchReceiver = dispatchReceiver,
            extensionReceiver = null,
            originalType = components.returnTypeCalculator.tryCalculateReturnType(symbol).coneType
        )
        return if (create) remember(prototype) else getVariableIfKnown(prototype)
    }
}
