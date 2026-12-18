/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.collectors.components

import org.jetbrains.kotlin.diagnostics.PendingDiagnosticReporter
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.cfa.util.PropertyInitializationInfoData
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkersComponent
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.FirDoWhileLoop
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.references.toResolvedPropertySymbol
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.ControlFlowGraph
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.isUsedInControlFlowGraph
import org.jetbrains.kotlin.fir.resolve.dfa.controlFlowGraph
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularPropertySymbol
import org.jetbrains.kotlin.fir.visitors.FirDefaultVisitor

class ControlFlowAnalysisDiagnosticComponent(
    session: FirSession,
    reporter: PendingDiagnosticReporter,
    declarationCheckers: DeclarationCheckers,
) : AbstractDiagnosticCollectorComponent(session, reporter) {
    constructor(session: FirSession, reporter: PendingDiagnosticReporter, mppKind: MppCheckerKind) : this(
        session,
        reporter,
        when (mppKind) {
            MppCheckerKind.Common -> session.checkersComponent.commonDeclarationCheckers
            MppCheckerKind.Platform -> session.checkersComponent.platformDeclarationCheckers
        }
    )

    private val cfaCheckers = declarationCheckers.controlFlowAnalyserCheckers
    private val variableAssignmentCheckers = declarationCheckers.variableAssignmentCfaBasedCheckers

    internal val hasCheckers: Boolean
        get() = cfaCheckers.isNotEmpty() || variableAssignmentCheckers.isNotEmpty()

    private fun analyze(declaration: FirControlFlowGraphOwner, context: CheckerContext) {
        analyze(declaration, declaration.controlFlowGraphReference?.controlFlowGraph, kind = null, context)
    }

    private fun analyze(
        declaration: FirControlFlowGraphOwner,
        graph: ControlFlowGraph?,
        kind: ControlFlowGraph.Kind?,
        context: CheckerContext,
    ) {
        if (graph == null) return
        if (graph.isSubGraph) return
        val container = context.containingDeclarations.lastOrNull()
        if (container != null && declaration.isUsedInControlFlowGraph(container, kind)) return

        context(context, reporter) {
            cfaCheckers.forEach { it.analyze(graph) }

            if (variableAssignmentCheckers.isEmpty()) return
            val collector = LocalPropertyCollector().apply { declaration.acceptChildren(this, graph) }
            val properties = collector.properties
            if (properties.isNotEmpty()) {
                val data = PropertyInitializationInfoData(properties, collector.conditionallyInitializedProperties, receiver = null, graph)
                variableAssignmentCheckers.forEach { it.analyze(data) }
            }
        }
    }

    // ------------------------------- File -------------------------------

    override fun visitFile(file: FirFile, data: CheckerContext) {
        analyze(file, data)
    }

    // ------------------------------- File -------------------------------

    override fun visitScript(script: FirScript, data: CheckerContext) {
        analyze(script, data)
    }

    // ------------------------------- Class initializer -------------------------------

    override fun visitRegularClass(regularClass: FirRegularClass, data: CheckerContext) {
        analyze(regularClass, regularClass.controlFlowGraphReference?.controlFlowGraph, kind = ControlFlowGraph.Kind.Class, data)
        analyze(regularClass, regularClass.staticControlFlowGraphReference?.controlFlowGraph, kind = ControlFlowGraph.Kind.Static, data)
    }

    override fun visitAnonymousObject(anonymousObject: FirAnonymousObject, data: CheckerContext) {
        analyze(anonymousObject, data)
    }

    // ------------------------------- Property initializer -------------------------------

    override fun visitProperty(property: FirProperty, data: CheckerContext) {
        analyze(property, data)
    }

    // ------------------------------- Function -------------------------------

    override fun visitFunction(function: FirFunction, data: CheckerContext) {
        analyze(function, data)
    }

    override fun visitNamedFunction(namedFunction: FirNamedFunction, data: CheckerContext) {
        analyze(namedFunction, data)
    }

    override fun visitPropertyAccessor(propertyAccessor: FirPropertyAccessor, data: CheckerContext) {
        analyze(propertyAccessor, data)
    }

    override fun visitConstructor(constructor: FirConstructor, data: CheckerContext) {
        analyze(constructor, data)
    }

    /**
     * Attempts to traverse an [FirElement] like a [ControlFlowGraph]. The data of this visitor represents the allowed
     * [ControlFlowGraph.subGraphs] which can be entered. This allows limiting the visited elements to those which are part of the original
     * [ControlFlowGraph].
     *
     * ```kotlin
     * val element: FirControlFlowGraphOwner = ...
     * val graph = element.controlFlowGraphReference?.controlFlowGraph ?: ...
     * LocalPropertyCollector().apply { element.acceptChildren(this, graph.subGraphs.toSet()) }
     * ```
     */
    private class LocalPropertyCollector : FirDefaultVisitor<Unit, ControlFlowGraph>() {
        val properties = mutableSetOf<FirPropertySymbol>()

        // Properties which may not be initialized when accessed, even if they have an initializer.
        val conditionallyInitializedProperties = mutableSetOf<FirPropertySymbol>()

        // Properties defined within do-while loops, and used within the condition of that same do-while loop, are considered conditionally
        // initialized. It is possible they may not even be defined by the loop condition due to a `continue` in the do-while loop. Track
        // do-while loop properties so those used in the condition can be recorded.
        private val doWhileLoopProperties = ArrayDeque<Pair<FirLoop, MutableSet<FirPropertySymbol>>>()
        private val insideDoWhileConditions = mutableSetOf<FirLoop>()

        override fun visitElement(element: FirElement, data: ControlFlowGraph) {
            when (element) {
                is FirControlFlowGraphOwner -> {
                    // When visiting an element which can have a CFG, check it is used by the containing graph before recursing.
                    // Recusing to a CFG-independent element is a navigation violation in the Analysis API.
                    if (element.isUsedInControlFlowGraph(container = data)) {
                        val container = element.controlFlowGraphReference?.controlFlowGraph ?: data
                        element.acceptChildren(this, container)
                    }
                }

                // If an element is not a CFG owner, it is always used by the containing graph and should be visited.
                else -> element.acceptChildren(this, data)
            }
        }

        override fun visitProperty(property: FirProperty, data: ControlFlowGraph) {
            if (
                property.symbol is FirRegularPropertySymbol ||
                property.origin == FirDeclarationOrigin.ScriptCustomization.Parameter ||
                property.origin == FirDeclarationOrigin.ScriptCustomization.ParameterFromBaseClass
            ) return visitElement(property, data)

            val symbol = property.symbol
            properties.add(symbol)
            doWhileLoopProperties.lastOrNull()?.second?.add(symbol)

            visitElement(property, data)
        }

        override fun visitQualifiedAccessExpression(qualifiedAccessExpression: FirQualifiedAccessExpression, data: ControlFlowGraph) {
            if (insideDoWhileConditions.isNotEmpty()) {
                val symbol = qualifiedAccessExpression.calleeReference.toResolvedPropertySymbol() ?: return

                // It is possible to nest do-while loops within do-while loop conditions via in-place lambda functions. Make sure to check
                // all properties for all loop conditions.
                if (doWhileLoopProperties.any { it.first in insideDoWhileConditions && symbol in it.second }) {
                    conditionallyInitializedProperties.add(symbol)
                }
            }

            visitElement(qualifiedAccessExpression, data)
        }

        override fun visitDoWhileLoop(doWhileLoop: FirDoWhileLoop, data: ControlFlowGraph) {
            doWhileLoopProperties.addLast(doWhileLoop to mutableSetOf())

            // Manually navigate children of do-while loop, so it is known when the loop condition is being navigated.
            // Navigation of the annotations and label is not needed.
            doWhileLoop.block.accept(this, data)

            insideDoWhileConditions.add(doWhileLoop)
            doWhileLoop.condition.accept(this, data)
            insideDoWhileConditions.remove(doWhileLoop)

            doWhileLoopProperties.removeLast()
        }
    }
}
