/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.util

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.FirDesignation
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.targets.LLPartialBodyAnalysisState
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.targets.partialBodyAnalysisState
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.withFirDesignationEntry
import org.jetbrains.kotlin.analysis.low.level.api.fir.element.builder.isAutonomousElement
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.FirElementsRecorder.Companion.anchorPsi
import org.jetbrains.kotlin.analysis.low.level.api.fir.file.structure.LLPartialBodyElementMapper
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.llFirResolvableSession
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.llFirSession
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector.Context
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector.ContextKind
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector.FilterResponse
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.SessionAndScopeSessionHolder
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.hasExplicitReturnType
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.utils.isScriptTopLevelDeclaration
import org.jetbrains.kotlin.fir.declarations.utils.memberDeclarationNameOrNull
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.extensions.scriptResolutionHacksComponent
import org.jetbrains.kotlin.fir.isDisabled
import org.jetbrains.kotlin.fir.realPsi
import org.jetbrains.kotlin.fir.references.toResolvedPropertySymbol
import org.jetbrains.kotlin.fir.resolve.SessionHolderImpl
import org.jetbrains.kotlin.fir.resolve.calls.ImplicitValue
import org.jetbrains.kotlin.fir.resolve.dfa.DataFlowAnalyzerContext
import org.jetbrains.kotlin.fir.resolve.dfa.FirLocalVariableAssignmentAnalyzer
import org.jetbrains.kotlin.fir.resolve.dfa.Flow
import org.jetbrains.kotlin.fir.resolve.dfa.RealVariable
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.CFGNode
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.CfgInternals
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.ClassExitNode
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.ControlFlowGraph
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.FunctionCallEnterNode
import org.jetbrains.kotlin.fir.resolve.dfa.computeEffectiveStability
import org.jetbrains.kotlin.fir.resolve.dfa.controlFlowGraph
import org.jetbrains.kotlin.fir.resolve.dfa.smartCastedType
import org.jetbrains.kotlin.fir.resolve.transformers.ReturnTypeCalculatorForFullBodyResolve
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.BodyResolveContext
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.addReceiversFromExtensions
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularPropertySymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.refinedTypeForDataFlowOrSelf
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.fir.utils.exceptions.withFirEntry
import org.jetbrains.kotlin.fir.visitors.FirDefaultVisitorVoid
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.psi.KtClassBody
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import org.jetbrains.kotlin.psi.psiUtil.parentsWithSelf
import org.jetbrains.kotlin.types.SmartcastStability
import org.jetbrains.kotlin.util.PrivateForInline
import org.jetbrains.kotlin.utils.exceptions.errorWithAttachment
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

/**
 * Computes the resolution context at a position in resolved code: the [FirTowerDataContext] with its scopes and implicit receivers,
 * the smart casts available there, and the smart cast stability of the expression at the position.
 *
 * Body resolution doesn't keep this context in FIR, so [ContextCollector] walks the resolved FIR of the declaration containing the
 * position and rebuilds the context as the body resolve transformers do. It takes the smart casts from the control flow graph built by
 * body resolution, and computes their stability by replaying the calls that body resolution makes to
 * [FirLocalVariableAssignmentAnalyzer]. The result should match what the compiler sees at the position.
 *
 * Use [process] with a target element to get the most precise context available for it, or the overload with a filter to collect the
 * contexts of several elements in one pass.
 */
@KaImplementationDetail
object ContextCollector {
    @KaImplementationDetail
    enum class ContextKind {
        /** Represents the context of the declaration itself. */
        SELF,

        /** Represents the context inside the body (of a class, function, block, etc.) */
        BODY
    }

    /**
     * Represents resolution context of a specific place in code (a context).
     *
     * @param towerDataContext a list of tower data elements that may define declaration scopes, implicit receivers,
     * and additional information applicable either to the context element or its semantic parents.
     *
     * @param smartCasts a list of smart-casts (potentially) available to the context element. Note that only smart casts with a
     * [SmartcastStability.STABLE_VALUE] [SmartCast.stability] impact data flow.
     * Check the ["Smart cast sink stability"](https://kotlinlang.org/spec/type-inference.html#smart-cast-sink-stability) in the Kotlin language specification.
     * Unstable smart casts are still provided for more precise checking and diagnosing.
     *
     * @param expressionStability the smart-cast sink stability of the expression corresponding to this context, if the expression can be
     * represented as a real data-flow variable.
     */
    @KaImplementationDetail
    class Context(
        val towerDataContext: FirTowerDataContext,
        val smartCasts: List<SmartCast>,
        val expressionStability: SmartcastStability? = null,
    )

    @KaImplementationDetail
    class SmartCast(
        val realVariable: RealVariable,
        val upperTypes: Set<ConeKotlinType>,
        val stability: SmartcastStability,
    )

    @KaImplementationDetail
    enum class FilterResponse {
        /** Store context for the element and continue the traversal. */
        CONTINUE,

        /** Store context for the element and stop traversal. */
        STOP,

        /** Skip the element and continue the traversal. */
        SKIP
    }

    /**
     * Get the most precise context available for the [targetElement] in the [file].
     *
     * @param resolutionFacade A resolve session accessing the [file].
     * @param file The file to process.
     * @param targetElement The most precise element for which the context is required.
     * @param preferBodyContext Whether a [ContextKind.BODY] context is preferred for the [targetElement].
     * For parents of [targetElement], [ContextKind.BODY] is *never* returned.
     *
     * @return The context of the [targetElement] if available, or of one of its tree parents.
     * Returns `null` if the context was not collected.
     */
    fun process(
        resolutionFacade: LLResolutionFacade,
        file: FirFile,
        targetElement: PsiElement,
        preferBodyContext: Boolean = true,
    ): Context? {
        val designation = computeDesignation(file, targetElement)
        val shouldTriggerBodyAnalysis = !partiallyResolveTargetElementIfPossible(resolutionFacade, designation, targetElement)

        val acceptedElements = targetElement.parentsWithSelf.toSet()

        val contextProvider = process(file, designation, preferBodyContext, shouldTriggerBodyAnalysis) { candidate ->
            when (candidate) {
                targetElement -> FilterResponse.STOP
                in acceptedElements -> FilterResponse.CONTINUE
                else -> FilterResponse.SKIP
            }
        }

        for (acceptedElement in acceptedElements) {
            if (preferBodyContext && acceptedElement === targetElement) {
                val bodyContext = contextProvider[acceptedElement, ContextKind.BODY]
                if (bodyContext != null) {
                    return bodyContext
                }
            }

            val elementContext = contextProvider[acceptedElement, ContextKind.SELF]
            if (elementContext != null) {
                return elementContext
            }
        }

        return null
    }

    private fun partiallyResolveTargetElementIfPossible(
        resolutionFacade: LLResolutionFacade,
        designation: FirDesignation?,
        targetElement: PsiElement,
    ): Boolean {
        val declaration = designation?.target?.realPsi as? KtDeclaration ?: return false

        val resolvedElement = targetElement
            .getParentOfType<KtElement>(strict = false) // In case we got some leaf element
            ?.takeIf { LLPartialBodyElementMapper.isPartiallyAnalyzable(it, declaration) }
            ?: return false

        /** [LLResolutionFacade.getOrBuildFirFor] will run partial body analysis if applicable. */
        return resolutionFacade.getOrBuildFirFor(resolvedElement) != null
    }

    private fun computeDesignation(file: FirFile, targetElement: PsiElement): FirDesignation? {
        val nonLocalContainerCache = file.llFirResolvableSession?.moduleComponents?.nonLocalContainerCache
            ?: errorWithFirSpecificEntries("The file does not belong to a resolvable session", fir = file)
        val contextKtDeclaration = nonLocalContainerCache.getNonLocalContainingOrThisElement(targetElement, ::isValidTarget) as? KtDeclaration
        if (contextKtDeclaration != null) {
            val designationPath = FirElementFinder.collectDesignationPath(file, contextKtDeclaration)
            if (designationPath != null) {
                return designationPath
            }
        }

        return null
    }

    /**
     * Dangling modifier lists are skipped, so the containing declaration is processed for them.
     */
    private fun isValidTarget(element: KtElement): Boolean =
        element is KtDeclaration && element.isAutonomousElement

    /**
     * Processes the [FirFile], collecting contexts for elements matching the [filter].
     *
     * @param file The file to process.
     * @param targetElement The element whose non-local containing declaration is processed.
     *     If there is no such declaration, all declarations in the [file] are processed.
     * @param preferBodyContext If `true`, [ContextKind.BODY] is collected where available.
     * @param filter The filter predicate. Context is collected only for [PsiElement]s for which the [filter] returns
     *     [FilterResponse.CONTINUE] or [FilterResponse.STOP].
     */
    fun process(
        file: FirFile,
        targetElement: PsiElement,
        preferBodyContext: Boolean,
        shouldTriggerBodyAnalysis: Boolean,
        filter: (PsiElement) -> FilterResponse,
    ): ContextProvider {
        val designation = computeDesignation(file, targetElement)
        return process(file, designation, preferBodyContext, shouldTriggerBodyAnalysis, filter)
    }

    /**
     * Processes the [FirFile], collecting contexts for elements matching the [filter].
     *
     * @param file The file to process.
     * @param designation The declaration to process. If `null`, all declarations in the [file] are processed.
     * @param preferBodyContext If `true`, [ContextKind.BODY] is collected where available.
     * @param filter The filter predicate. Context is collected only for [PsiElement]s for which the [filter] returns
     *     [FilterResponse.CONTINUE] or [FilterResponse.STOP].
     */
    private fun process(
        file: FirFile,
        designation: FirDesignation?,
        preferBodyContext: Boolean,
        shouldTriggerBodyAnalysis: Boolean,
        filter: (PsiElement) -> FilterResponse,
    ): ContextProvider {
        val fileSession = file.llFirSession
        val holder = SessionHolderImpl(fileSession, fileSession.getScopeSession())

        val interceptor = designation?.let(::DesignationInterceptor)

        val visitor = ContextCollectorVisitor(holder, preferBodyContext, shouldTriggerBodyAnalysis, filter, interceptor)
        visitor.collect(file)

        return ContextProvider { element, kind -> visitor[element, kind] }
    }

    @KaImplementationDetail
    fun interface ContextProvider {
        operator fun get(element: PsiElement, kind: ContextKind): Context?
    }
}

private class DesignationInterceptor(val designation: FirDesignation) : () -> FirElement? {
    private val targetIterator = iterator {
        yieldAll(designation.path)
        yield(designation.target)
    }

    override fun invoke(): FirElement? = if (targetIterator.hasNext()) targetIterator.next() else null
}

/**
 * A visitor collecting the [Context] for elements.
 *
 * @param shouldCollectBodyContext Whether the visitor needs to accumulate [ContextKind.BODY] contexts.
 *     If `false`, might stop processing elements if a [FilterResponse.STOP] match is found.
 * @param shouldTriggerBodyAnalysis Whether the visitor forces complete body resolution for traversed declarations.
 *     Can be `false` if the caller guarantees to pass already (partially or fully) resolved body.
 * @param filter The filter predicate. Context is collected only for [PsiElement]s for which the [filter] returns
 *     [FilterResponse.CONTINUE] or [FilterResponse.STOP].
 * @param designationPathInterceptor An interceptor helping to skip unrelated parts of a [FirFile] if a designation is known.
 */
private class ContextCollectorVisitor(
    private val bodyHolder: SessionAndScopeSessionHolder,
    private val shouldCollectBodyContext: Boolean,
    private val shouldTriggerBodyAnalysis: Boolean,
    private val filter: (PsiElement) -> FilterResponse,
    private val designationPathInterceptor: DesignationInterceptor?,
) : FirDefaultVisitorVoid() {
    fun collect(file: FirFile) {
        if (designationPathInterceptor != null) {
            withInterceptor {
                // This code is unreachable in the case of a not empty path
                errorWithAttachment("Designation path is empty") {
                    withFirEntry("file", file)
                    withFirDesignationEntry("designation", designationPathInterceptor.designation)
                }
            }
        } else {
            file.accept(this)
        }
    }

    private data class ContextKey(val element: PsiElement, val kind: ContextKind)

    operator fun get(element: PsiElement, kind: ContextKind): Context? {
        val key = ContextKey(element, kind)
        return result[key]
    }

    private var isActive = true

    private val parents = ArrayList<FirElement>()

    /**
     * Lambda arguments that [visitArgumentList] visits after the other arguments of their call.
     */
    private val lambdaArgumentsToVisitLater = HashSet<FirExpression>()

    private val context = BodyResolveContext(
        returnTypeCalculator = ReturnTypeCalculatorForFullBodyResolve.Default,
        dataFlowAnalyzerContext = DataFlowAnalyzerContext(bodyHolder.session),
        isContextCollectorMode = true,
    )

    private val result = HashMap<ContextKey, Context>()

    private fun getSessionHolder(declaration: FirDeclaration): SessionAndScopeSessionHolder {
        return when (val session = declaration.moduleData.session) {
            bodyHolder.session -> bodyHolder
            else -> SessionHolderImpl(session, bodyHolder.scopeSession)
        }
    }

    override fun visitElement(element: FirElement) {
        dumpContext(element, ContextKind.SELF)

        withParent(element) {
            dumpContext(element, ContextKind.BODY)

            element.acceptChildren(this)
        }
    }

    private fun dumpContext(fir: FirElement, kind: ContextKind, hasBodyContext: Boolean = true) {
        ProgressManager.checkCanceled()

        if (kind == ContextKind.BODY && !shouldCollectBodyContext) {
            return
        }

        val psi = fir.anchorPsi ?: return

        val key = ContextKey(psi, kind)
        if (key in result) {
            return
        }

        val response = filter(psi)
        if (response != FilterResponse.SKIP) {
            result[key] = computeContext(fir, kind)
        }

        if (response == FilterResponse.STOP) {
            // Wait until the body context is also collected if necessary (and available)
            if (kind == ContextKind.BODY || !(hasBodyContext && shouldCollectBodyContext)) {
                isActive = false
            }
        }
    }

    @OptIn(ImplicitValue.ImplicitValueInternals::class, CfgInternals::class)
    private fun computeContext(fir: FirElement, kind: ContextKind): Context {
        val implicitReceiverStack = context.towerDataContext.implicitValueStorage

        val cfgNode = getClosestControlFlowNode(fir, kind)
        val flow = cfgNode?.flow
        val smartCasts = mutableListOf<ContextCollector.SmartCast>()
        val expression = findExpression(fir)
        val expressionStability = if (flow != null && expression != null) {
            computeExpressionStability(expression, flow)
        } else {
            null
        }

        if (flow != null) {
            val realVariables = flow.knownVariables.filterIsInstance<RealVariable>()
                .sortedBy { it.symbol.memberDeclarationNameOrNull?.asString() }

            for (realVariable in realVariables) {
                val typeStatement = flow.getTypeStatement(realVariable) ?: continue

                val stability = context(bodyHolder, context.dataFlowAnalyzerContext) {
                    realVariable.computeEffectiveStability(flow, typeStatement.upperTypes)
                }
                if (stability != SmartcastStability.STABLE_VALUE && stability != SmartcastStability.CAPTURED_VARIABLE) {
                    continue
                }

                val typeStatementVariable = typeStatement.variable
                requireWithAttachment(
                    typeStatementVariable is RealVariable,
                    { "Expecting a ${RealVariable::class.simpleName}, got ${typeStatementVariable::class.simpleName}" },
                ) {
                    withEntry("variable", typeStatementVariable) { it.toString() }
                }

                smartCasts += ContextCollector.SmartCast(
                    realVariable = typeStatementVariable,
                    upperTypes = typeStatement.upperTypes,
                    stability = stability,
                )

                // The compiler pushes smart-cast types for implicit receivers to ease later lookups.
                // Here we emulate such behavior. Unlike the compiler, though, modified types are only reflected in the created snapshot.
                // See other usages of 'replaceReceiverType()' for more information.
                if (realVariable.isImplicit) {
                    val smartCastedType = typeStatement.smartCastedType(bodyHolder.session.typeContext)
                    implicitReceiverStack.replaceImplicitValueType(realVariable.symbol, smartCastedType)
                }
            }
        }

        val towerDataContextSnapshot = context.towerDataContext.createSnapshot(keepMutable = true)

        for (smartCast in smartCasts) {
            val realVariable = smartCast.realVariable
            if (realVariable.isImplicit) {
                implicitReceiverStack.replaceImplicitValueType(realVariable.symbol, realVariable.originalType)
            }
        }

        return Context(towerDataContextSnapshot, smartCasts, expressionStability)
    }

    private fun findExpression(fir: FirElement): FirExpression? {
        if (fir is FirExpression) {
            return fir
        }

        val psi = fir.anchorPsi ?: return null
        return parents.asReversed()
            .filterIsInstance<FirExpression>()
            .firstOrNull { it.anchorPsi == psi }
    }

    @OptIn(CfgInternals::class)
    private fun computeExpressionStability(fir: FirExpression, flow: Flow): SmartcastStability? {
        return context(bodyHolder, context.dataFlowAnalyzerContext) {
            val realVariable = flow.getVariable(fir) as? RealVariable ?: return null
            val targetTypes = flow.getTypeStatement(realVariable)?.upperTypes
            realVariable.computeEffectiveStability(flow, targetTypes)
        }
    }

    private fun getClosestControlFlowNode(fir: FirElement, kind: ContextKind): CFGNode<*>? {
        val selfNode = getControlFlowNode(fir, kind)
        if (selfNode != null) {
            return selfNode
        }

        // For some specific elements, such as types or references, there is usually no associated 'CFGNode'.
        for (parent in parents.asReversed()) {
            val parentNode = getControlFlowNode(parent, kind)
            if (parentNode != null) {
                return parentNode
            }
        }

        return null
    }

    private val nodesCache = HashMap<FirControlFlowGraphOwner, Map<FirElement, CFGNode<*>>>()

    /**
     * Returns the first occurrence of an [element] inside the [ControlFlowGraphData.graph].
     *
     * @param container a [FirControlFlowGraphOwner] where [element] should be searched
     * @param element an [FirElement] to search
     * @param data a [ControlFlowGraphData] from [container], either complete or incomplete.
     */
    private fun findNode(container: FirControlFlowGraphOwner, element: FirElement, data: ControlFlowGraphData): CFGNode<*>? {
        when (data) {
            is ControlFlowGraphData.Complete -> {
                val map = nodesCache.getOrPut(container) { buildDeclarationNodesMapping(data.graph) }
                return map[element]
            }
            is ControlFlowGraphData.Incomplete -> {
                return data.nodes.firstOrNull { isAcceptedControlFlowNode(it) && it.contextElement === element }
            }
        }
    }

    /**
     * @see findNode
     */
    private fun buildDeclarationNodesMapping(
        flow: ControlFlowGraph,
    ): Map<FirElement, CFGNode<*>> = HashMap<FirElement, CFGNode<*>>().apply {
        for (node in flow.nodes) {
            if (isAcceptedControlFlowNode(node)) {
                // We are interested only in the first one
                putIfAbsent(node.contextElement, node)
            }
        }
    }.ifEmpty(::emptyMap)

    private fun getControlFlowNode(fir: FirElement, kind: ContextKind): CFGNode<*>? {
        for (container in context.containers.asReversed()) {
            if (container !is FirControlFlowGraphOwner) {
                continue
            }

            val graphData = getControlFlowGraph(container) ?: continue

            val node = findNode(container, fir, graphData)
            when {
                node != null -> return when (kind) {
                    ContextKind.SELF -> {
                        // For the 'SELF' mode, we need to find the state *before* the 'FirElement'
                        node.previousNodes.singleOrNull()?.takeIf { it in graphData.nodes } ?: node
                    }
                    ContextKind.BODY -> {
                        node
                    }
                }
                !graphData.graph.isSubGraph -> {
                    return null
                }
            }
        }

        return null
    }

    @OptIn(CfgInternals::class)
    private fun getControlFlowGraph(container: FirControlFlowGraphOwner): ControlFlowGraphData? {
        val graph = container.controlFlowGraphReference?.controlFlowGraph
        if (graph != null) {
            return ControlFlowGraphData.Complete(graph)
        }

        if (container is FirDeclaration) {
            /**
             * If a declaration is only partially resolved, the graph is not yet available by using
             * the [FirControlFlowGraphOwner.controlFlowGraphReference]. However, it's still possible to get the finalized part
             * from the [FirDeclaration.partialBodyAnalysisState].
             *
             * A lock on the [container] isn't used here as the [LLPartialBodyAnalysisState], once added, can never disappear.
             * The caller is responsible for resolving the required part of the [container]'s body, so the CFG for all relevant expressions
             * should be there.
             */
            val snapshot = container.partialBodyAnalysisState?.analysisStateSnapshot
            if (snapshot != null) {
                val graph = snapshot.dataFlowAnalyzerContext.currentGraph
                if (graph.declaration == container) {
                    return ControlFlowGraphData.Incomplete(graph, snapshot.controlFlowGraphNodes)
                }
            }
        }

        return null
    }

    private sealed class ControlFlowGraphData(val graph: ControlFlowGraph) {
        abstract val nodes: List<CFGNode<*>>

        class Complete(graph: ControlFlowGraph) : ControlFlowGraphData(graph) {
            override val nodes: List<CFGNode<*>>
                get() = graph.nodes
        }

        class Incomplete(graph: ControlFlowGraph, override val nodes: List<CFGNode<*>>) : ControlFlowGraphData(graph)
    }

    private fun isAcceptedControlFlowNode(node: CFGNode<*>): Boolean = node !is ClassExitNode

    override fun visitScript(script: FirScript) = withProcessor(script) {
        dumpContext(script, ContextKind.SELF)

        processAnnotations(script)

        onActive {
            val holder = getSessionHolder(script)

            context.withScript(script, holder = holder) {
                dumpContext(script, ContextKind.BODY)

                onActive {
                    withInterceptor {
                        processChildren(script)
                    }
                }
            }
        }
    }

    override fun visitFile(file: FirFile) = withProcessor(file) {
        val holder = getSessionHolder(file)

        context.withFile(file, holder = holder) {
            dumpContext(file, ContextKind.SELF, hasBodyContext = false)

            processFileHeader(file)

            onActive {
                withInterceptor {
                    skipUnrelatedDeclarations(file.declarations) { it.parent is KtFile }
                    processChildren(file)
                }
            }
        }
    }

    override fun visitCodeFragment(codeFragment: FirCodeFragment) {
        codeFragment.lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE)

        val holder = getSessionHolder(codeFragment)

        context.withCodeFragment(codeFragment, holder = holder) {
            withLocalVariableHolder(
                onEnter = { enterCodeFragment(codeFragment) },
                onExit = { exitCodeFragment(codeFragment) }
            ) {
                super.visitCodeFragment(codeFragment)
            }
        }
    }

    override fun visitAnnotationCall(annotationCall: FirAnnotationCall) {
        dumpContext(annotationCall, ContextKind.SELF)

        onActive {
            dumpContext(annotationCall, ContextKind.BODY)

            // Technically, annotation arguments might contain arbitrary expressions.
            // However, such cases are very rare, as it's currently forbidden in Kotlin.
            // Here we ignore declarations that might be inside such expressions, avoiding unnecessary tree traversal.
        }
    }

    /**
     * If the whole function call looks like `foo().bar()`, then we want
     * the implicit receivers from extensions generated for the `foo()` call
     * to be available at the `bar()` position.
     *
     * That's why we have to accept the children (i.e., the receivers)
     * and call [addReceiversFromExtensions] on them first, and only then to
     * dump the context for the [functionCall] itself.
     *
     * @see addReceiversFromExtensions
     */
    override fun visitFunctionCall(functionCall: FirFunctionCall) {
        onActive {
            val isCallCompletedOnItsOwn = functionCall.isCompletedOnItsOwn(parents.lastIndex)

            withParent(functionCall) {
                withPostponedLambdas(functionCall, isCallCompletedOnItsOwn) {
                    // The compiler resolves explicit context arguments in the argument list, so visit them only there
                    val visitor = FilteringVisitor(
                        delegate = this,
                        elementsToSkip = functionCall.explicitContextArguments,
                        checkIsActive = false,
                    )
                    functionCall.acceptChildren(visitor)
                }
            }
        }

        dumpContext(functionCall, ContextKind.SELF, hasBodyContext = false)

        context.addReceiversFromExtensions(functionCall, bodyHolder)
    }

    /**
     * Returns `true` if the compiler completes the calls in this element, a child of `parents[parentIndex]`, on their own, and `false`
     * if it completes them only together with a function call or a delegated constructor call whose argument contains this element.
     *
     * Completion is the last step of resolving a call: the compiler infers the type arguments of the call and analyzes its lambda
     * arguments. The compiler doesn't complete a call in an argument on its own, as the outer call may affect its type, but only
     * together with the outer call. Until then, the lambdas of the inner call stay postponed in [FirLocalVariableAssignmentAnalyzer],
     * and their assignments make smart casts in the next arguments unstable.
     *
     * The same holds deeper in an argument, in positions such as an `if` branch or an elvis operand, while a call directly under a
     * cast or in an `if` condition is completed on its own. Positions that the compiler resolves this way outside the arguments of a
     * call, such as an `if` statement in a lambda, aren't handled yet (KT-92098).
     */
    private fun FirElement.isCompletedOnItsOwn(parentIndex: Int): Boolean {
        val parent = parents.getOrNull(parentIndex) ?: return true

        if (parent is FirArgumentList) {
            return when (val call = parents.getOrNull(parentIndex - 1)) {
                is FirFunctionCall, is FirDelegatedConstructorCall -> false
                is FirCheckNotNullCall -> call.isCompletedOnItsOwn(parentIndex - 2)
                is FirEqualityOperatorCall if this === call.arguments.last() -> context(bodyHolder) {
                    LanguageFeature.ResolveEqualsRhsInDependentContextWithCompletion.isDisabled() ||
                            call.isCompletedOnItsOwn(parentIndex - 2)
                }
                else -> true
            }
        }

        val isCompletedWithParent = when (parent) {
            is FirVarargArgumentsExpression, is FirSpreadArgumentExpression, is FirFunctionTypeConversionExpression -> true
            is FirElvisExpression, is FirWhenExpression, is FirCatch, is FirAnonymousObjectExpression -> true
            is FirSafeCallExpression -> this === parent.selector
            is FirWhenBranch -> this === parent.result
            is FirTryExpression -> this !== parent.finallyBlock
            is FirBlock -> this === parent.statements.lastOrNull()
            is FirConstructor -> this === parent.delegatedConstructor
            is FirRegularClass, is FirAnonymousObject -> this is FirRegularClass || this is FirConstructor
            else -> false
        }

        return !isCompletedWithParent || parent.isCompletedOnItsOwn(parentIndex - 1)
    }

    /**
     * Visits the lambda arguments of a function call or a delegated constructor call after its other arguments, in their source order.
     *
     * The compiler analyzes lambda arguments only when it completes the call, so when it analyzes the other arguments,
     * [FirLocalVariableAssignmentAnalyzer] doesn't know the lambdas and their assignments yet. Visiting the arguments in source order
     * would give smart casts in later arguments a different stability.
     */
    override fun visitArgumentList(argumentList: FirArgumentList) {
        val call = parents.lastOrNull()
        if (call !is FirFunctionCall && call !is FirDelegatedConstructorCall) {
            // The compiler resolves the operands of other calls, such as `==`, one by one
            visitElement(argumentList)
            return
        }

        val lambdas = argumentList.lambdaArguments

        lambdaArgumentsToVisitLater += lambdas
        visitElement(argumentList)
        lambdas.forEach(lambdaArgumentsToVisitLater::remove)

        withProcessor(argumentList) {
            processList(lambdas)
        }
    }

    override fun visitAnonymousFunctionExpression(anonymousFunctionExpression: FirAnonymousFunctionExpression) {
        if (anonymousFunctionExpression !in lambdaArgumentsToVisitLater) {
            super.visitAnonymousFunctionExpression(anonymousFunctionExpression)
        }
    }

    override fun visitFunctionTypeConversionExpression(functionTypeConversionExpression: FirFunctionTypeConversionExpression) {
        if (functionTypeConversionExpression !in lambdaArgumentsToVisitLater) {
            super.visitFunctionTypeConversionExpression(functionTypeConversionExpression)
        }
    }

    /**
     * If the whole property access call looks like `foo().baz`, then we want
     * the implicit receivers from extensions generated for the `foo()` call
     * to be available at the `baz` position.
     *
     * That's why we have to accept the children (i.e., the receivers)
     * and call [addReceiversFromExtensions] on them first, and only then to
     * dump the context for the [propertyAccessExpression] itself.
     *
     * N.B. [FirPropertyAccessExpression.acceptChildren] implementation visits [FirPropertyAccessExpression.calleeReference]
     * before it visits the receivers.
     * We want to visit `calleeReference` last so its context contains
     * the implicit receivers generated for the receivers' calls.
     *
     * @see addReceiversFromExtensions
     */
    override fun visitPropertyAccessExpression(propertyAccessExpression: FirPropertyAccessExpression) {
        onActive {
            withParent(propertyAccessExpression) {
                val calleeReference = propertyAccessExpression.calleeReference

                val visitor = FilteringVisitor(this, elementsToSkip = setOf(calleeReference), checkIsActive = true)
                propertyAccessExpression.acceptChildren(visitor)
                calleeReference.accept(this)
            }
        }

        dumpContext(propertyAccessExpression, ContextKind.SELF, hasBodyContext = false)
    }

    override fun visitRegularClass(regularClass: FirRegularClass) = withProcessor(regularClass) {
        dumpContext(regularClass, ContextKind.SELF)

        // Like `runAllPhasesForLocalClassLikeDeclarations`, store a local class before its annotations and header,
        // so that the class is visible in its own annotations, type parameters and supertypes.
        if (regularClass.isLocal) {
            context.storeClassOrTypealiasIfNotNested(regularClass, regularClass.moduleData.session)
        }

        context.withClassHeader(regularClass) {
            processRawAnnotations(regularClass)
        }

        onActive {
            regularClass.lazyResolveToPhase(FirResolvePhase.STATUS)

            context.withContainingClass(regularClass) {
                processClassHeader(regularClass)

                val holder = getSessionHolder(regularClass)

                context.forRegularClassBody(regularClass, holder = holder) {
                    dumpContext(regularClass, ContextKind.BODY)

                    onActive {
                        withLocalVariableHolder(onEnter = { enterClass(regularClass) }, onExit = { exitClass() }) {
                            withInterceptor {
                                skipUnrelatedDeclarations(regularClass.declarations) { it.parent is KtClassBody }
                                processChildren(regularClass)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun visitTypeAlias(typeAlias: FirTypeAlias) {
        context.forTypeAlias(typeAlias) {
            super.visitTypeAlias(typeAlias)
        }

        if (typeAlias.isLocal) {
            context.storeClassOrTypealiasIfNotNested(typeAlias, typeAlias.moduleData.session)
        }
    }

    override fun visitWhileLoop(whileLoop: FirWhileLoop) = withProcessor(whileLoop) {
        dumpContext(whileLoop, ContextKind.SELF)

        onActive {
            dumpContext(whileLoop, ContextKind.BODY)

            withLocalVariableHolder(onEnter = { enterLoop(whileLoop) }, onExit = { exitLoop() }) {
                processChildren(whileLoop)
            }
        }
    }

    override fun visitDoWhileLoop(doWhileLoop: FirDoWhileLoop) = withProcessor(doWhileLoop) {
        dumpContext(doWhileLoop, ContextKind.SELF)

        onActive {
            dumpContext(doWhileLoop, ContextKind.BODY)

            withLocalVariableHolder(onEnter = { enterLoop(doWhileLoop) }, onExit = { exitLoop() }) {
                context.forBlock(bodyHolder.session) {
                    process(doWhileLoop.block) { block ->
                        doVisitBlock(block, isolateBlock = false)
                    }

                    process(doWhileLoop.condition)
                }

                processChildren(doWhileLoop)
            }
        }
    }

    override fun visitWhenExpression(whenExpression: FirWhenExpression) {
        withProcessor(whenExpression) {
            dumpContext(whenExpression, ContextKind.SELF)

            onActive {
                processList(whenExpression.annotations)

                // Like `FirControlFlowStatementsResolveTransformer`, keep the subject variable in a separate scope,
                // so that it isn't visible after the `when`.
                context.withWhenExpression(whenExpression, bodyHolder.session) {
                    dumpContext(whenExpression, ContextKind.BODY)
                    processChildren(whenExpression)
                }
            }
        }
    }

    override fun visitCatch(catch: FirCatch) {
        withProcessor(catch) {
            dumpContext(catch, ContextKind.SELF)

            onActive {
                // Like `FirControlFlowStatementsResolveTransformer`, keep the parameter in a separate scope,
                // so that it isn't visible after the `try` expression.
                context.forBlock(bodyHolder.session) {
                    dumpContext(catch, ContextKind.BODY)
                    processChildren(catch)
                }
            }
        }
    }

    override fun visitVariableAssignment(variableAssignment: FirVariableAssignment) {
        withLocalVariableHolder(
            onEnter = { /* empty */ },
            onExit = exitBlock@{
                val property = variableAssignment.calleeReference?.toResolvedPropertySymbol()?.fir
                if (property != null && property.isEffectivelyLocal) {
                    val type = variableAssignment.rValue.resolvedType.refinedTypeForDataFlowOrSelf
                    this@exitBlock.visitAssignment(variableAssignment, property, type) // Explicit receiver to avoid occasional clashes
                }
            }
        ) {
            super.visitVariableAssignment(variableAssignment)
        }
    }

    /**
     * Process the parts of the class declaration which resolution is not affected
     * by the class own supertypes.
     *
     * Processing those parts before adding the implicit receiver of the class
     * to the [context] allows to not collect incorrect contexts for them later on.
     */
    @OptIn(PrivateForInline::class)
    private fun Processor.processClassHeader(regularClass: FirRegularClass) {
        context.withClassHeader(regularClass) {
            context.withTypeParametersOf(regularClass) {
                processList(regularClass.typeParameters)
                processList(regularClass.superTypeRefs)
            }
        }
    }

    /**
     * Once the designation is exhausted or absent, skips [declarations] that don't contain the target:
     * no context can be collected inside them, but visiting them would trigger their body analysis (KT-76375).
     *
     * Only declarations with a real source declared directly in a class body or a file ([isDirectMember]) are skipped,
     * as FIR might put the target under members with a fake source (e.g., data class generated members) or declared
     * outside the class body (e.g., constructor properties, delegate fields, or the primary constructor with its
     * delegated constructor call). Each declaration is checked by its own PSI, as the FIR tree of such a declaration
     * never leaves its PSI. Script and REPL snippet members are kept, as their statements drive the data flow.
     */
    private fun Processor.skipUnrelatedDeclarations(declarations: List<FirDeclaration>, isDirectMember: (PsiElement) -> Boolean) {
        for (declaration in declarations) {
            val psi = declaration.realPsi ?: continue
            if (isDirectMember(psi) && filter(psi) == FilterResponse.SKIP) {
                skip(declaration)
            }
        }
    }

    private fun Processor.processFileHeader(file: FirFile) {
        process(file.packageDirective)
        processList(file.imports)
        processRawAnnotations(file)
    }

    /**
     * Same as [processClassHeader], but for anonymous objects.
     *
     * N.B. Anonymous classes cannot have their own explicit type parameters, so we do not process them.
     */
    private fun Processor.processAnonymousObjectHeader(anonymousObject: FirAnonymousObject) {
        processList(anonymousObject.superTypeRefs)
    }

    override fun visitErrorPrimaryConstructor(errorPrimaryConstructor: FirErrorPrimaryConstructor) {
        visitConstructor(errorPrimaryConstructor)
    }

    override fun visitConstructor(constructor: FirConstructor) = withProcessor(constructor) {
        dumpContext(constructor, ContextKind.SELF)

        context.forConstructor(constructor) {
            processRawAnnotations(constructor)

            onActive {
                constructor.performBodyAnalysis()

                val holder = getSessionHolder(constructor)
                val containingClass = context.containerIfAny as? FirRegularClass

                context.forConstructorParameters(constructor, containingClass, holder = holder) {
                    processList(constructor.valueParameters)
                }

                withLocalVariableHolder(onEnter = { enterFunction(constructor) }, onExit = { exitFunction() }) {
                    process(constructor.delegatedConstructor)

                    context.forConstructorBody(constructor, holder.session) {
                        processList(constructor.valueParameters)

                        dumpContext(constructor, ContextKind.BODY)
                        processBody(constructor)
                    }
                }

                process(constructor.contractDescription)
            }
        }
    }

    /**
     * Same as [FirExpressionsResolveTransformer.transformDelegatedConstructorCall][org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirExpressionsResolveTransformer.transformDelegatedConstructorCall]:
     * the call itself is resolved with the implicit receiver of the containing class (required for super calls to inner classes),
     * while its children (e.g., arguments) are resolved without it.
     */
    override fun visitDelegatedConstructorCall(delegatedConstructorCall: FirDelegatedConstructorCall) {
        withProcessor(delegatedConstructorCall) {
            val constructor = context.containerIfAny as? FirConstructor
                ?: errorWithAttachment("Delegated constructor call is expected to be inside a constructor") {
                    withFirEntry("delegatedConstructorCall", delegatedConstructorCall)
                }

            context.forDelegatedConstructorCallResolution {
                dumpContext(delegatedConstructorCall, ContextKind.SELF, hasBodyContext = false)
            }

            onActive {
                // `parents` ends with the delegated constructor call itself
                val isCallCompletedOnItsOwn = delegatedConstructorCall.isCompletedOnItsOwn(parents.lastIndex - 1)

                context.forDelegatedConstructorCallChildren(constructor, owningClass = null, holder = getSessionHolder(constructor)) {
                    withPostponedLambdas(delegatedConstructorCall, isCallCompletedOnItsOwn) {
                        processChildren(delegatedConstructorCall)
                    }
                }
            }
        }
    }

    override fun visitMultiDelegatedConstructorCall(multiDelegatedConstructorCall: FirMultiDelegatedConstructorCall) =
        withProcessor(multiDelegatedConstructorCall) {
            // The multi-call shares the source with its last delegated call, so its own context is not dumped
            processChildren(multiDelegatedConstructorCall)
        }

    override fun visitEnumEntry(enumEntry: FirEnumEntry) = withProcessor(enumEntry) {
        dumpContext(enumEntry, ContextKind.SELF)

        onActive {
            // We have to wrap annotation processing into withEnumEntry as well as it provides the correct context
            // Otherwise there will be the enum entry as an implicit receiver
            context.withEnumEntry(enumEntry) {
                processRawAnnotations(enumEntry)

                onActive {
                    enumEntry.performBodyAnalysis()
                    dumpContext(enumEntry, ContextKind.BODY)

                    processChildren(enumEntry)
                }
            }
        }
    }

    override fun visitDanglingModifierList(danglingModifierList: FirDanglingModifierList) = withProcessor(danglingModifierList) {
        dumpContext(danglingModifierList, ContextKind.SELF)

        processAnnotations(danglingModifierList)

        onActive {
            danglingModifierList.lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE)

            context.withDanglingModifierList(danglingModifierList) {
                dumpContext(danglingModifierList, ContextKind.BODY)
                processChildren(danglingModifierList)
            }
        }
    }

    override fun visitNamedFunction(namedFunction: FirNamedFunction) = withProcessor(namedFunction) {
        dumpContext(namedFunction, ContextKind.SELF)

        processAnnotations(namedFunction)

        onActive {
            namedFunction.performBodyAnalysis()

            val holder = getSessionHolder(namedFunction)

            context.withNamedFunction(namedFunction, holder.session) {
                processList(namedFunction.typeParameters)
                process(namedFunction.receiverParameter)

                onActive {
                    context.forFunctionBody(namedFunction, holder = holder) {
                        dumpContext(namedFunction, ContextKind.BODY)

                        withLocalVariableHolder(onEnter = { enterFunction(namedFunction) }, onExit = { exitFunction() }) {
                            processList(namedFunction.contextParameters)
                            processList(namedFunction.valueParameters)
                            processBody(namedFunction)
                        }

                        // Like `FirContractResolveTransformer`, process the contract in the scope of the function body,
                        // so that the parameters are visible in a contract that is declared outside the body.
                        process(namedFunction.contractDescription)
                    }

                    process(namedFunction.returnTypeRef)
                }
            }
        }
    }

    override fun visitErrorProperty(errorProperty: FirErrorProperty) {
        visitProperty(errorProperty)
    }

    override fun visitProperty(property: FirProperty) = withProcessor(property) {
        dumpContext(property, ContextKind.SELF)

        processAnnotations(property)

        onActive {
            property.performBodyAnalysis()

            context.withProperty(property) {
                processList(property.typeParameters)
                process(property.receiverParameter)

                onActive {
                    dumpContext(property, ContextKind.BODY)

                    context.withParameters(property, holder = getSessionHolder(property)) {
                        processList(property.contextParameters)
                    }

                    onActive {
                        context.forPropertyInitializerIfNonLocal(property) {
                            process(property.initializer)
                            process(property.delegate)
                            process(property.backingField)
                        }

                        processChildren(property)
                    }
                }
            }
        }

        if (property.symbol is FirLocalPropertySymbol) {
            context.storeVariable(property, property.moduleData.session)
        }
    }

    /**
     * Executes [f] wrapped with [BodyResolveContext.forPropertyInitializer] if the [property] is not local.
     * Note that [BodyResolveContext.forPropertyInitializer] performs the tower data cleanup in the [BodyResolveContext], unless
     * the `skipCleanup` is set to `true`.
     *
     * Otherwise, just calls [f] with no cleanup.
     *
     * We need to disable the context cleanup for local properties
     * to preserve the implicit receivers introduced by the [addReceiversFromExtensions].
     */
    private fun BodyResolveContext.forPropertyInitializerIfNonLocal(property: FirProperty, f: () -> Unit) {
        if (property.symbol is FirRegularPropertySymbol) {
            // TODO: the [skipCleanup] hack should be reverted on fixing KT-79107
            val skipCleanup = property.isScriptTopLevelDeclaration == true &&
                    getSessionHolder(property).session.scriptResolutionHacksComponent?.skipTowerDataCleanupForTopLevelInitializers == true
            forPropertyInitializer(skipCleanup, f)
        } else {
            f()
        }
    }

    private fun FirExpression.unwrap(): FirExpression? {
        return when (this) {
            is FirCheckNotNullCall -> argument.unwrap()
            is FirSafeCallExpression -> (selector as? FirExpression)?.unwrap()
            else -> this
        }
    }

    /**
     * We visit fields to properly handle supertypes delegation:
     *
     * ```kt
     * class Foo : Bar by baz
     * ```
     *
     * In the code above, `baz` expression is saved into a separate synthetic field.
     * It's not accessible from the delegated constructor, it's just added to the
     * `Foo` class body.
     */
    override fun visitField(field: FirField) = withProcessor(field) {
        dumpContext(field, ContextKind.SELF)

        processAnnotations(field)

        onActive {
            field.performBodyAnalysis()

            context.withField(field) {
                dumpContext(field, ContextKind.BODY)
                process(field.initializer)
            }
        }
    }

    override fun visitPropertyAccessor(propertyAccessor: FirPropertyAccessor) = withProcessor(propertyAccessor) {
        dumpContext(propertyAccessor, ContextKind.SELF)

        processAnnotations(propertyAccessor)

        onActive {
            val holder = getSessionHolder(propertyAccessor)

            context.withPropertyAccessor(
                property = propertyAccessor.propertySymbol.fir,
                accessor = propertyAccessor,
                // `FirDeclarationsResolveTransformer` resolves a getter that provides the property type while that
                // type is still implicit, so without the backing field.
                hideBackingField = propertyAccessor.providesPropertyType,
                holder = holder,
            ) {
                dumpContext(propertyAccessor, ContextKind.BODY)
                processChildren(propertyAccessor)
            }
        }
    }

    override fun visitValueParameter(valueParameter: FirValueParameter) = withProcessor(valueParameter) {
        dumpContext(valueParameter, ContextKind.SELF)

        processAnnotations(valueParameter)

        onActive {
            context.withValueParameter(valueParameter, valueParameter.moduleData.session) {
                dumpContext(valueParameter, ContextKind.BODY)
                processChildren(valueParameter)
            }
        }
    }

    override fun visitAnonymousInitializer(anonymousInitializer: FirAnonymousInitializer) = withProcessor(anonymousInitializer) {
        dumpContext(anonymousInitializer, ContextKind.SELF)

        processAnnotations(anonymousInitializer)

        onActive {
            context.withAnonymousInitializer(anonymousInitializer, anonymousInitializer.moduleData.session) {
                dumpContext(anonymousInitializer, ContextKind.BODY)

                onActive {
                    anonymousInitializer.performBodyAnalysis()
                    withLocalVariableHolder(
                        onEnter = { enterAnonymousInitializer(anonymousInitializer) },
                        onExit = { exitAnonymousInitializer(anonymousInitializer) }
                    ) {
                        processBody(anonymousInitializer)
                    }
                }
            }
        }
    }

    override fun visitAnonymousFunction(anonymousFunction: FirAnonymousFunction) = withProcessor(anonymousFunction) {
        dumpContext(anonymousFunction, ContextKind.SELF)

        processAnnotations(anonymousFunction)

        onActive {
            @OptIn(PrivateForInline::class)
            context.withTypeParametersOf(anonymousFunction) {
                processList(anonymousFunction.typeParameters)
                process(anonymousFunction.receiverParameter)

                onActive {
                    withLocalVariableHolder(onEnter = { enterFunction(anonymousFunction) }, onExit = { exitFunction() }) {
                        context.withAnonymousFunction(anonymousFunction, holder = bodyHolder) {
                            for (contextParameter in anonymousFunction.contextParameters) {
                                context.storeValueParameterIfNeeded(contextParameter, bodyHolder.session)
                            }

                            for (valueParameter in anonymousFunction.valueParameters) {
                                context.storeValueParameterIfNeeded(valueParameter, bodyHolder.session)
                            }

                            dumpContext(anonymousFunction, ContextKind.BODY)

                            processList(anonymousFunction.contextParameters)
                            processList(anonymousFunction.valueParameters)
                            process(anonymousFunction.body)
                        }

                        processChildren(anonymousFunction)
                    }
                }
            }
        }
    }

    override fun visitAnonymousObject(anonymousObject: FirAnonymousObject) = withProcessor(anonymousObject) {
        dumpContext(anonymousObject, ContextKind.SELF)

        processAnnotations(anonymousObject)

        onActive {
            context.withContainingClass(anonymousObject) {
                processAnonymousObjectHeader(anonymousObject)

                context.withAnonymousObject(anonymousObject, holder = bodyHolder) {
                    dumpContext(anonymousObject, ContextKind.BODY)
                    withLocalVariableHolder(onEnter = { enterClass(anonymousObject) }, onExit = { exitClass() }) {
                        processChildren(anonymousObject)
                    }
                }
            }
        }
    }

    override fun visitBlock(block: FirBlock) {
        doVisitBlock(block)
    }

    /**
     * @param isolateBlock whether to wrap the block into a [BodyResolveContext.forBlock]
     */
    private fun doVisitBlock(block: FirBlock, isolateBlock: Boolean = true) = withProcessor(block) {
        dumpContext(block, ContextKind.SELF)

        onActive {
            if (isolateBlock) {
                context.forBlock(bodyHolder.session) {
                    processBlockBody(block)
                }
            } else {
                processBlockBody(block)
            }
        }
    }

    private fun Processor.processBlockBody(block: FirBlock) {
        // Process all children so we can dump the body context
        processChildren(block, checkIsActive = false)
        dumpContext(block, ContextKind.BODY)
    }

    /**
     * Iterates directly through annotations without any [context] adjustments.
     *
     * This function is needed in the case if special modification of [context] is required.
     * In this case such adjustments have to be done before this function.
     *
     * [processAnnotations] should be used by default.
     *
     * @see processAnnotations
     */
    private fun Processor.processRawAnnotations(declaration: FirDeclaration) {
        for (annotation in declaration.annotations) {
            process(annotation)
        }
    }

    /**
     * Processes [FirDeclaration.annotations] in the context of [declaration].
     *
     * @see org.jetbrains.kotlin.fir.resolve.transformers.plugin.FirAnnotationArgumentsTransformer
     */
    private fun Processor.processAnnotations(declaration: FirDeclaration) {
        @OptIn(PrivateForInline::class)
        context.withContainer(declaration) {
            processRawAnnotations(declaration)
        }
    }

    private inline fun withProcessor(parent: FirElement, block: Processor.() -> Unit) {
        withParent(parent) {
            Processor(this).block()
        }
    }

    private inner class Processor(private val delegate: FirVisitorVoid) {
        private val elementsToSkip = HashSet<FirElement>()

        fun process(element: FirElement?) {
            if (isActive && element != null) {
                element.accept(delegate)
                elementsToSkip += element
            }
        }

        fun <T : FirElement?> process(element: T?, customVisit: (T & Any) -> Unit) {
            if (element != null) {
                customVisit(element)
                elementsToSkip += element
            }
        }

        fun processList(elements: Collection<FirElement>) {
            for (element in elements) {
                if (!isActive) {
                    break
                }
                process(element)
                elementsToSkip += element
            }
        }

        fun skip(element: FirElement) {
            elementsToSkip += element
        }

        fun processChildren(element: FirElement, checkIsActive: Boolean = true) {
            if (checkIsActive && !isActive) {
                return
            }
            val visitor = FilteringVisitor(delegate, elementsToSkip, checkIsActive)
            element.acceptChildren(visitor)
        }
    }

    private inner class FilteringVisitor(
        val delegate: FirVisitorVoid,
        val elementsToSkip: Set<FirElement>,
        val checkIsActive: Boolean,
    ) : FirVisitorVoid() {
        override fun visitElement(element: FirElement) {
            if (checkIsActive && !isActive) {
                return
            }

            if (element !in elementsToSkip) {
                element.accept(delegate)
            }
        }
    }

    /**
     * Analyze the body of the given declaration, unless the caller asked to avoid it by setting [shouldTriggerBodyAnalysis], and
     * we can verify that at least some part of the declaration's body is already analyzed.
     */
    private fun FirDeclaration.performBodyAnalysis() {
        if (!shouldTriggerBodyAnalysis && partialBodyAnalysisState != null) {
            // The declaration body is partially resolved as the caller guaranteed. The check is optimistic.
            return
        }

        lazyResolveToPhase(FirResolvePhase.BODY_RESOLVE)
    }

    /**
     * Visit the already resolved parts of the body.
     */
    @OptIn(CfgInternals::class)
    private fun Processor.processBody(declaration: FirDeclaration) {
        if (!isActive) {
            return
        }

        val snapshot = declaration.partialBodyAnalysisState?.analysisStateSnapshot
        if (snapshot != null) {
            context.forBlock(bodyHolder.session) {
                context.dataFlowAnalyzerContext.variableAssignmentAnalyzer
                    .initializeForContextCollectionOnPartiallyResolvedBody(snapshot.dataFlowAnalyzerContext.variableAssignmentAnalyzer)

                for (statement in snapshot.result.statements) {
                    statement.accept(this@ContextCollectorVisitor)
                    if (!isActive) {
                        break
                    }
                }
            }

            return
        }

        process(declaration.body)
    }

    /**
     * Runs [block] with the lambda arguments of [call] postponed in [FirLocalVariableAssignmentAnalyzer]. Unless
     * [isCallCompletedOnItsOwn], the lambdas stay postponed until the enclosing call exits.
     */
    private inline fun withPostponedLambdas(call: FirCall, isCallCompletedOnItsOwn: Boolean, block: () -> Unit) {
        withLocalVariableHolder(
            onEnter = {
                // Unlike the compiler, which enters the call before resolving it, `ContextCollector` sees resolved arguments: the
                // lambdas passed to a `vararg` parameter are grouped, and the converted ones are wrapped. Unwrap them, so that the
                // analyzer gets the same lambdas as in the compiler
                val lambdas = call.argumentList.lambdaArguments.mapNotNull { it.unwrapLambdaArgument() }
                enterFunctionCall(lambdas)
            },
            onExit = { exitFunctionCall(callCompleted = isCallCompletedOnItsOwn) },
            block = block,
        )
    }

    @OptIn(CfgInternals::class)
    private inline fun withLocalVariableHolder(
        onEnter: FirLocalVariableAssignmentAnalyzer.() -> Unit,
        onExit: FirLocalVariableAssignmentAnalyzer.() -> Unit,
        block: () -> Unit
    ) {
        onEnter(context.dataFlowAnalyzerContext.variableAssignmentAnalyzer)
        try {
            block()
        } finally {
            onExit(context.dataFlowAnalyzerContext.variableAssignmentAnalyzer)
        }
    }

    /**
     * Ensures that the visitor is going through the path specified by the initial [FirDesignation].
     *
     * If the designation is over, then allows the [block] code to take control.
     */
    private fun withInterceptor(block: () -> Unit) {
        val target = designationPathInterceptor?.invoke()
        if (target != null) {
            target.accept(this)
        } else {
            block()
        }
    }

    private inline fun withParent(parent: FirElement, block: () -> Unit) {
        parents.add(parent)
        try {
            block()
        } finally {
            parents.removeLast()
        }
    }

    private inline fun onActive(block: () -> Unit) {
        if (isActive) {
            block()
        }
    }
}

/**
 * Whether the type of the property is inferred from this accessor.
 */
private val FirPropertyAccessor.providesPropertyType: Boolean
    get() = isGetter && propertySymbol.fir.initializer == null && !propertySymbol.hasExplicitReturnType

/**
 * The element whose context comes from this node.
 *
 * The compiler resolves the callee of a call after its receivers and arguments, so the context of the callee comes from the node that
 * enters the call. The call itself starts with the node that enters its arguments.
 */
private val CFGNode<*>.contextElement: FirElement
    get() = when (this) {
        is FunctionCallEnterNode -> (fir as? FirResolvable)?.calleeReference ?: fir
        else -> fir
    }

/**
 * Returns the lambda passed as this argument, also one that the compiler converts to a SAM interface or another function type.
 */
private fun FirExpression.unwrapLambdaArgument(): FirAnonymousFunction? =
    ((this as? FirFunctionTypeConversionExpression)?.expression ?: this).unwrapAnonymousFunctionExpression()

private fun FirExpression.isLambda(): Boolean = unwrapLambdaArgument() != null

/**
 * The lambda arguments in this list, also the ones passed to a `vararg` parameter, in their source order.
 */
private val FirArgumentList.lambdaArguments: List<FirExpression>
    get() = arguments
        .flatMap { argument -> (argument as? FirVarargArgumentsExpression)?.arguments ?: listOf(argument) }
        .filter(FirExpression::isLambda)

/**
 * The context arguments of this call that are passed explicitly, and so are also in its argument list.
 */
private val FirFunctionCall.explicitContextArguments: Set<FirExpression>
    get() {
        val argumentMapping = resolvedArgumentMappingIncludingContextArguments
        if (contextArguments.isEmpty() || argumentMapping == null) return emptySet()
        return contextArguments.filterTo(HashSet()) { it in argumentMapping }
    }
