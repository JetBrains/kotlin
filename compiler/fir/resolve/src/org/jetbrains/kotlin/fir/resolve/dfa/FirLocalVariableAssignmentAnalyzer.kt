/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.dfa

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.contracts.description.isInPlace
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.references.FirNamedReference
import org.jetbrains.kotlin.fir.references.FirReference
import org.jetbrains.kotlin.fir.resolve.dfa.cfg.CfgInternals
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirLocalPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularPropertySymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.typeContext
import org.jetbrains.kotlin.fir.visitors.FirVisitor
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.AbstractTypeChecker
import java.util.IdentityHashMap

/**
 *  Helper that checks if an access to a local variable access is stable.
 *
 *  To determine the stability of an access, call [isUnstableInCurrentScope]. Note that the class contains mutable states. So
 *  [isUnstableInCurrentScope] only works for an access during the natural FIR tree traversal. This class will not work if one
 *  queries after the traversal is done.
 **/
class FirLocalVariableAssignmentAnalyzer private constructor(
    /**
     * Symbol of a topmost declaration containing a code block which is under analysis
     */
    private var rootSymbol: FirBasedSymbol<*>?,
    private var assignedLocalVariablesByDeclaration: Map<Any /* FirBasedSymbol<*> | FirLoop */, Fork>?,
    private var variableAssignments: Map<FirProperty, List<Assignment>>?,

    private val scopes: Stack<Pair<Fork?, VariableAssignments>>,

    // Example of control-flow-postponed lambdas: callBoth({ a.x }, { a = null })
    // Lambdas are called in an unknown order, so control flow edges to both of them go from before the call.
    // However, the assignment in the second lambda should invalidate the smart cast in the first.
    //
    // Example of data-flow-postponed lambdas: genericFunction(run { a = null }, a.x)
    // Although in control flow the first lambda always executes before the second argument, in order to determine
    // the type arguments to `run` - and thus resolve its argument lambda - we may have to resolve `a.x` first.
    // Because smart casts can only get information from statements that have previously been resolved, data flows
    // from the result of `run` to the result of `genericFunction` so smart casts should be prohibited in `a.x`.
    //
    // This mirrors `ControlFlowGraphBuilder.postponedLambdaExits`.
    private val postponedLambdas: Stack<MutableMap<Fork, Boolean /* data-flow only */>>
) {
    constructor() : this(
        rootSymbol = null,
        assignedLocalVariablesByDeclaration = null,
        variableAssignments = null,
        scopes = stackOf(),
        postponedLambdas = stackOf(),
    )

    /**
     * Builds a deep independent copy of this [FirLocalVariableAssignmentAnalyzer].
     * The copy is not affected by changes in this storage, and this storage is not affected by changes in the copy.
     *
     * @param [firMapper] A mapper to be applied on all [FirElement]s and [FirBasedSymbol]s referenced in the snapshot.
     */
    @CfgInternals
    internal fun createSnapshot(firMapper: SnapshotFirMapper): FirLocalVariableAssignmentAnalyzer {
        val copy = assignmentCopier(withTypes = true)

        /** Clones the [value] together with applying the [firMapper] on all [FirElement]s inside. */
        fun <T> clone(value: T): T {
            /** This includes values of all typed mentioned in instance properties of [FirLocalVariableAssignmentAnalyzer]. */
            @Suppress("UNCHECKED_CAST")
            return when (value) {
                is FirBasedSymbol<*> -> firMapper.mapSymbol(value)
                is FirElement -> firMapper.mapElement(value)
                is Fork -> value.createSnapshot(firMapper, copy) as T
                is VariableAssignments -> value.createSnapshot(firMapper, copy) as T
                is Pair<*, *> -> Pair(clone(value.first), clone(value.second)) as T
                is List<*> -> value.map { clone(it) } as T
                is Map<*, *> -> buildMap {
                    value.forEach { [k, v] -> put(clone(k), clone(v)) }
                } as T
                is Stack<*> -> value.createSnapshot { clone(it) } as T
                is Assignment -> copy(value) as T
                is Boolean, null -> value
                else -> error("Unexpected key type: ${value::class.simpleName}")
            }
        }

        return FirLocalVariableAssignmentAnalyzer(
            rootSymbol,
            assignedLocalVariablesByDeclaration = clone(assignedLocalVariablesByDeclaration),
            variableAssignments = clone(variableAssignments),
            scopes = clone(scopes),
            postponedLambdas = clone(postponedLambdas)
        )
    }

    private fun assignmentCopier(withTypes: Boolean): (Assignment) -> Assignment {
        val copies = IdentityHashMap<Assignment, Assignment>()
        return { assignment ->
            copies.getOrPut(assignment) {
                Assignment(assignment.operatorAssignment, assignment.anchor, assignment.type.takeIf { withTypes })
            }
        }
    }

    fun reset() {
        rootSymbol = null
        assignedLocalVariablesByDeclaration = null
        variableAssignments = null
        postponedLambdas.reset()
        scopes.reset()
    }

    /**
     * Copies the fixed state of a [rootSymbol] from the provided [snapshot].
     *
     * Only state provided by the [MiniCfgBuilder] is transferred.
     * Scope information still needs to be provided by calling `enter...()` and `exit...()` functions.
     *
     * The function is used by the `ContextCollector` from the Analysis API, bringing local variable information from the snapshot of
     * a partial body analysis. It's not possible to run the [MiniCfgBuilder] on the root element directly, as usual, because its
     * body may be in inconsistent state due to a concurrent [FirResolvePhase.BODY_RESOLVE] phase run.
     *
     * As an alternative, analyzed statements from the snapshot may be directly fed to the [MiniCfgBuilder].
     * The current approach with [initializeForContextCollectionOnPartiallyResolvedBody] avoid duplicate computation. It also assumes that
     * if no data is present in the snapshot, no assignments happen in the analyzed part of the body. Properties are assigned `emptyMap()`
     * for bullet-proof reasons ([buildInfoForRoot] must never run for a partially resolved body).
     *
     * Assignments are copied without their types. `ContextCollector` records the types on its own by calling [visitAssignment], and it
     * must not change the assignments of the [snapshot], as the body resolution continues with them.
     *
     * Check the `org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector` class in the Analysis API.
     */
    @CfgInternals
    fun initializeForContextCollectionOnPartiallyResolvedBody(snapshot: FirLocalVariableAssignmentAnalyzer) {
        require(rootSymbol == snapshot.rootSymbol)

        val copy = assignmentCopier(withTypes = false)

        assignedLocalVariablesByDeclaration = snapshot.assignedLocalVariablesByDeclaration
            ?.mapValues { [_, fork] -> fork.createSnapshot(IdentitySnapshotFirMapper, copy) }
            .orEmpty()

        variableAssignments = snapshot.variableAssignments
            ?.mapValues { [_, assignments] -> assignments.map(copy) }
            .orEmpty()
    }

    /** Checks whether the given access is an unstable access to a local variable at this moment. */
    fun isUnstableInCurrentScope(declaration: FirDeclaration, types: Set<ConeKotlinType>?, session: FirSession): Boolean {
        // Only captured local vars can be stable/unstable depending on scope; everything else has the same stability everywhere.
        if (assignedLocalVariablesByDeclaration == null) return false
        if (declaration !is FirProperty || !declaration.isEffectivelyLocal || !declaration.isVar) return false
        return !allAssignmentsPreserveType(scopes.top().second[declaration], types, session) || postponedLambdas.all().any { lambdas ->
            // Control-flow-postponed lambdas' assignments should be in `functionScopes.top()`.
            // The reason we can't check them here is that one of the entries may be the lambda
            // that is currently being analyzed, and assignments in it are, in fact, totally fine.
            lambdas.any { [lambda, dataFlowOnly] -> dataFlowOnly && declaration in lambda.assignedInside }
        }
    }

    // Variables are only stable for smart casting if there are no assignments that could make the smart
    // cast incorrect by assigning a value that is not of the smart casted type. This includes assignments
    // that are not resolved yet, as their type is unknown. For aliasing, variables are always unstable
    // if there are any assignments; in that case, `types` is null.
    private fun allAssignmentsPreserveType(assignments: Set<Assignment>?, types: Set<ConeKotlinType>?, session: FirSession): Boolean =
        assignments.isNullOrEmpty() || (types != null &&
                assignments.all { it.type != null } &&
                assignments.all { assignment -> types.all { AbstractTypeChecker.isSubtypeOf(session.typeContext, assignment.type!!, it) } })

    private fun getInfoForDeclaration(symbol: Any): Fork? {
        val root = rootSymbol ?: return null
        if (root == symbol) return null
        val cachedMap = buildInfoForRoot(root)
        return cachedMap[symbol]
    }

    private fun buildInfoForRoot(root: FirBasedSymbol<*>): Map<Any, Fork> {
        assignedLocalVariablesByDeclaration?.let { return it }

        val data = MiniCfgBuilder.MiniCfgData()
        MiniCfgBuilder().visitElement(root.fir, data)

        assignedLocalVariablesByDeclaration = data.forks
        variableAssignments = data.assignments

        return data.forks
    }

    private fun enterScope(
        symbol: Any,
        evaluatedInPlace: Boolean,
    ): Pair<Fork?, VariableAssignments> {
        val currentInfo = getInfoForDeclaration(symbol)
        val prohibitInThisScope = scopes.top().second.copy()
        scopes.push(currentInfo to prohibitInThisScope)
        if (!evaluatedInPlace) {
            for ([outerInfo, prohibitInOuterScope] in scopes.all()) {
                // The callable may be stored and then called later
                // => any access of the variables it touches is no longer smartcastable ever,
                // including within the callable itself (can recurse).
                //
                // TODO: this incorrectly affects separate branches that are visited after this one:
                //    if (p is Something) {
                //        if (condition)) {
                //            foo { p = whatever }
                //            p.memberOfSomething // Bad
                //        } else {
                //            p.memberOfSomething // Marked as an error, but actually OK
                //        }
                //        p.memberOfSomething // Bad
                //    }
                //   FE1.0 has the same behavior.
                //   KT-59692
                prohibitInOuterScope.merge(currentInfo?.assignedInside)
                // => any write to a variable outside the callable invalidates smart casts inside it
                prohibitInThisScope.merge(outerInfo?.assignedLater)
            }
        }
        return scopes.top()
    }

    /**
     * Enters an [FirFunction] and returns all [FirPropertySymbol]s which are defined before the function that will be modified within the
     * function.
     */
    fun enterFunction(function: FirFunction): Set<FirPropertySymbol> {
        if (rootSymbol == null) {
            rootSymbol = function.symbol
            scopes.push(null to VariableAssignments())
            return emptySet()
        }
        val [info, prohibitSmartCasts] =
            enterScope(function.symbol, function is FirAnonymousFunction && function.invocationKind.isInPlace)
        for (concurrentLambdas in postponedLambdas.all()) {
            for ([otherLambda, dataFlowOnly] in concurrentLambdas) {
                if (!dataFlowOnly && otherLambda != info) {
                    prohibitSmartCasts.merge(otherLambda.assignedInside)
                }
            }
        }
        return scopes.top().first?.assignedInside?.getAssignedProperties().orEmpty()
    }

    fun exitFunction() {
        scopes.pop()
        if (scopes.isEmpty) {
            rootSymbol = null
            assignedLocalVariablesByDeclaration = null
            variableAssignments = null
        }
    }

    fun enterAnonymousInitializer(anonymousInitializer: FirAnonymousInitializer) {
        enterNewTopLevelScopeIfNeeded(anonymousInitializer)
    }

    fun exitAnonymousInitializer(anonymousInitializer: FirAnonymousInitializer) {
        exitNewTopLevelScopeIfNeeded(anonymousInitializer)
    }

    fun enterCodeFragment(anonymousInitializer: FirCodeFragment) {
        enterNewTopLevelScopeIfNeeded(anonymousInitializer)
    }

    fun exitCodeFragment(anonymousInitializer: FirCodeFragment) {
        exitNewTopLevelScopeIfNeeded(anonymousInitializer)
    }

    private fun enterNewTopLevelScopeIfNeeded(declaration: FirDeclaration) {
        if (rootSymbol != null) return
        rootSymbol = declaration.symbol
        scopes.push(null to VariableAssignments())
    }

    private fun exitNewTopLevelScopeIfNeeded(declaration: FirDeclaration) {
        if (rootSymbol == declaration.symbol) {
            rootSymbol = null
            scopes.pop()
            assignedLocalVariablesByDeclaration = null
            variableAssignments = null
        }
    }

    fun enterClass(klass: FirClass) {
        if (rootSymbol == null) return
        val [info, prohibitSmartCasts] = enterScope(klass.symbol, klass is FirAnonymousObject)
        if (klass is FirAnonymousObject && info != null) {
            // Assignments in initializers and methods invalidate smart casts in other members.
            prohibitSmartCasts.merge(info.assignedInside)
        }
    }

    fun exitClass() {
        if (rootSymbol == null) return
        scopes.pop()
    }

    fun enterFunctionCall(lambdaArgs: Collection<FirAnonymousFunction>) {
        // If not inside a function at all, then there is no concept of a local and nothing to track.
        if (rootSymbol == null) return
        postponedLambdas.push(lambdaArgs.mapNotNull { getInfoForDeclaration(it.symbol) }.associateWithTo(mutableMapOf()) { false })
    }

    fun exitFunctionCall(callCompleted: Boolean) {
        if (rootSymbol == null) return
        val lambdasInCall = postponedLambdas.pop()
        if (!callCompleted) {
            // TODO: this has the same problem as above:
            //   if (p is Something) {
            //       foo(
            //           if (condition)
            //               someNotCompletedCall { p = whatever }
            //           else
            //               someNotCompletedCall { p.memberOfSomething }, // Marked as an error, but actually OK
            //           someCall { p.memberOfSomething } // Bad
            //       )
            //   }
            //  And also as above, FE1.0 produces the same error.
            //
            // TODO: this should never return null. Also somehow throwing an exception here leads to weird effects:
            //  apparently the compiler attempts to continue somewhere...
            lambdasInCall.keys.associateWithTo(postponedLambdas.topOrNull() ?: return) { true }
        }
    }

    /**
     * Enters an [FirLoop] and returns all [FirPropertySymbol]s which are defined before the loop that will be modified within the loop.
     */
    fun enterLoop(loop: FirLoop): Set<FirPropertySymbol> {
        if (rootSymbol == null) return emptySet()
        val [info, _] = enterScope(loop, evaluatedInPlace = true)
        return info?.assignedInside?.getAssignedProperties().orEmpty()
    }

    /**
     * Exits an [FirLoop] and returns all [FirPropertySymbol]s which were defined before the loop that were modified within the loop.
     */
    fun exitLoop(): Set<FirPropertySymbol> {
        if (rootSymbol == null) return emptySet()
        val [info, _] = scopes.pop()
        return info?.assignedInside?.getAssignedProperties().orEmpty()
    }

    /**
     * Records the [type] that the assignment [element] gives to the [property].
     *
     * The assignment is matched by its [AssignmentAnchor], so the order in which the assignments are visited doesn't matter.
     * If the [MiniCfgBuilder] recorded no assignment with this anchor, the [type] goes to the first assignment without a recorded type.
     */
    fun visitAssignment(element: FirVariableAssignment, property: FirProperty, type: ConeKotlinType) {
        buildInfoForRoot(rootSymbol ?: return)
        val assignments = variableAssignments?.get(property) ?: return
        val anchor = AssignmentAnchor.of(element)
        val assignment = assignments.firstOrNull { it.anchor == anchor }
            ?: assignments.firstOrNull { it.type == null }
            ?: return
        assignment.type = type
    }

    /**
     * Computes assigned local variables in each execution path. This analyzer runs before BODY_RESOLVE. Hence, it works on
     * syntactical information only.
     *
     * # Note on implementation detail
     *
     * The analyzer constructs a mini control flow graph that captures forking of execution path. The only information it cares about,
     * though, is which variables are assigned in a given node or any transitive successor; thus nodes which add no extra information
     * and have only one predecessor are elided from the resulting graph.
     *
     * For example, consider the following code.
     *
     * ```
     * fun test() {
     *   var x: Int = 0
     *   var y: Int = 0
     *   var z: Int = 0
     *   if (true) {
     *     run {
     *       x = 1
     *       var a = 1
     *       a = 2
     *     }
     *   } else {
     *     x = 2
     *     y = 2
     *   }
     *   z = 3
     * }
     * ```
     *
     * The generated mini CFG looks like the following, with assigned local variables annotated after each node in curly brackets.
     *
     *     ┌───────┐
     *     │ entry │ {x y z}
     *     └─┬─┬─┬─┘
     *       │ │ │ fallback
     *       │ │ └─────────────────────────────┐
     *       │ │ false                         │
     *       │ └─────────────────────────┐     │
     *       │ true                      │     │
     *     ┌ ┴ ─ ─ ┐                 ┌ ─ ┴ ─ ┐ │
     *     │ then  │                 │ else  │ │
     *     └ ┬ ─ ┬ ┘                 └ ─ ┬ ─ ┘ │
     *       │   │ normal execution      │     │
     *       │   └─────────────┐         │     │
     *       │ lambda arg      │         │     │
     *     ┌─┴──────┐      ┌───┴───┐     │     │
     *     │ lambda │ {x}  │ empty │ {z} │     │
     *     └────────┘      └───┬───┘     │     │
     *       ┌─────────────────┘         │     │
     *       │ ┌─────────────────────────┘     │
     *       │ │ ┌─────────────────────────────┘
     *     ┌─┴─┴─┴─┐
     *     │ after │ {z}
     *     │  if   │
     *     └───────┘
     *
     * Some notes on why each node contains what it contains:
     * - the nodes with the dashed outline and no associated set, "then" and "else", are elided, as they are neither merge points
     *   nor do they have any useful information - we will never need to know which variables are assigned to after entering the
     *   "else" branch, for example, because that code path will encounter no lambdas. Instead, any assignments done in elided
     *   blocks are immediately propagated to the parents, which is why the "entry" node contains `y`.
     *
     * - the "lambda" and "empty" nodes are not merge points, but they are what the CFG is for: if the lambda is not called-in-place,
     *   then all variables it assigns to cannot be smartcasted in "empty" or its successors and vice versa, as the body of the lambda
     *   can be executed at arbitrary points on that path.
     *
     * - changes to `z` is captured and back-propagated to all earlier nodes as desired.
     *
     * - `a` is not recorded anywhere because it's declared inside the lambda, and no statement needed a new block after
     *   the declaration.
     *
     * Because names are not resolved at this point, we manually track local variable declarations and resolve them along the way
     * so that shadowed names are handled correctly. This works because local variables at any scope have higher priority
     * than members on implicit receivers, even if the implicit receiver is introduced by a later scope.
     */
    private class Fork(
        val assignedLater: VariableAssignments,
        val assignedInside: VariableAssignments,
    ) {
        @CfgInternals
        fun createSnapshot(firMapper: SnapshotFirMapper, copyAssignment: (Assignment) -> Assignment): Fork {
            return Fork(
                assignedLater.createSnapshot(firMapper, copyAssignment),
                assignedInside.createSnapshot(firMapper, copyAssignment),
            )
        }
    }

    private class Assignment(
        val operatorAssignment: Boolean,
        val anchor: AssignmentAnchor,
        var type: ConeKotlinType? = null,
    )

    /**
     * Identifies an assignment across the resolution of its body:
     * by its real source, which a desugared assignment shares with its original,
     * or, for an assignment without a source, by the identity of its FIR node.
     */
    private sealed class AssignmentAnchor {
        private data class Source(val source: KtSourceElement) : AssignmentAnchor()

        private class Element(val element: FirStatement) : AssignmentAnchor() {
            override fun equals(other: Any?): Boolean = other is Element && element === other.element
            override fun hashCode(): Int = System.identityHashCode(element)
        }

        companion object {
            fun of(element: FirStatement): AssignmentAnchor =
                element.source?.realElement()?.let(::Source) ?: Element(element)
        }
    }

    private class VariableAssignments {
        private val assignments: MutableMap<FirProperty, MutableSet<Assignment>> = mutableMapOf()

        operator fun get(property: FirProperty): Set<Assignment>? {
            return assignments[property]
        }

        operator fun contains(property: FirProperty): Boolean {
            return property in assignments
        }

        fun add(property: FirProperty, assignment: Assignment): Boolean {
            return assignments.getOrPut(property) { mutableSetOf() }.add(assignment)
        }

        @CfgInternals
        fun createSnapshot(firMapper: SnapshotFirMapper, copyAssignment: (Assignment) -> Assignment): VariableAssignments {
            val copy = VariableAssignments()
            for ([key, value] in assignments) {
                copy.assignments[firMapper.mapElement(key)] = value.mapTo(mutableSetOf(), copyAssignment)
            }
            return copy
        }

        fun copy(): VariableAssignments {
            val copy = VariableAssignments()
            copy.assignments += this.assignments
            return copy
        }

        fun merge(other: VariableAssignments?): Boolean {
            if (other == null || other.assignments.isEmpty()) return false

            var modified = false
            for ([property, values] in other.assignments) {
                modified = modified or assignments.getOrPut(property) { mutableSetOf() }.addAll(values)
            }
            return modified
        }

        fun retain(properties: Set<FirProperty>) {
            assignments.keys.retainAll(properties)
        }

        fun getAssignedProperties(): Set<FirPropertySymbol> {
            return assignments.entries
                // TODO(KT-57563): Operator assignments should be treated just like any other assignment.
                .filter { [_, v] -> v.any { !it.operatorAssignment } }
                .mapTo(mutableSetOf()) { [k, _] -> k.symbol }
        }
    }

    private class MiniFlow(val parents: Set<MiniFlow>) {
        val assignedLater = VariableAssignments()

        fun fork(): MiniFlow = MiniFlow(setOf(this))

        companion object {
            fun start(): MiniFlow = MiniFlow(emptySet())
        }
    }

    private class MiniCfgBuilder : FirVisitor<Unit, MiniCfgBuilder.MiniCfgData>() {
        override fun visitElement(element: FirElement, data: MiniCfgData) {
            element.acceptChildren(this, data)
        }

        private fun visitElementWithLexicalScope(element: FirElement, data: MiniCfgData): VariableAssignments {
            // Detach the flow so that variables declared inside the structure do not leak into the outside.
            val flow = MiniFlow.start()
            val freeVariables = data.variableDeclarations.flatMapTo(mutableSetOf()) { it.values }
            data.flow = flow
            element.acceptChildren(this, data)
            return flow.assignedLater.apply { retain(freeVariables) }
        }

        override fun visitAnonymousInitializer(anonymousInitializer: FirAnonymousInitializer, data: MiniCfgData) {
            visitLocalDeclaration(anonymousInitializer, data)
        }

        override fun visitAnonymousFunction(anonymousFunction: FirAnonymousFunction, data: MiniCfgData): Unit =
            visitLocalDeclaration(anonymousFunction, data)

        override fun visitNamedFunction(namedFunction: FirNamedFunction, data: MiniCfgData): Unit =
            visitLocalDeclaration(namedFunction, data)

        override fun visitRegularClass(regularClass: FirRegularClass, data: MiniCfgData): Unit =
            visitLocalDeclaration(regularClass, data)

        override fun visitAnonymousObject(anonymousObject: FirAnonymousObject, data: MiniCfgData): Unit =
            visitLocalDeclaration(anonymousObject, data)

        private fun visitLocalDeclaration(declaration: FirDeclaration, data: MiniCfgData) {
            val flow = data.flow
            val assignedInside = visitElementWithLexicalScope(declaration, data)
            // Now that the inner variables have been discarded, the rest can be propagated to prevent smartcasts
            // in declarations that came before this one.
            flow.recordAssignments(assignedInside)
            data.flow = flow.fork()
            data.forks[declaration.symbol] = Fork(data.flow.assignedLater, assignedInside)
        }

        override fun visitWhenExpression(whenExpression: FirWhenExpression, data: MiniCfgData) {
            whenExpression.subjectVariable?.accept(this, data)
            val flow = data.flow
            // Also collect `flow` here for the case when none of the branches execute.
            data.flow = whenExpression.branches.mapTo(mutableSetOf(flow)) {
                // No need to create a fork - it'll not be observed anywhere anyway.
                data.flow = flow
                it.accept(this, data)
                data.flow
            }.join()
        }

        override fun visitTryExpression(tryExpression: FirTryExpression, data: MiniCfgData) {
            tryExpression.tryBlock.accept(this, data)
            val flow = data.flow
            data.flow = tryExpression.catches.mapTo(mutableSetOf(flow)) {
                data.flow = flow
                it.accept(this, data)
                data.flow
            }.join()
            tryExpression.finallyBlock?.accept(this, data)
        }

        private fun Set<MiniFlow>.join(): MiniFlow =
            singleOrNull() ?: MiniFlow(this)

        override fun visitLoop(loop: FirLoop, data: MiniCfgData) {
            val entry = data.flow
            val assignedInside = visitElementWithLexicalScope(loop, data)
            // Now that the inner variables have been discarded, the rest can be propagated to prevent smartcasts
            // in declarations that came before this loop.
            entry.recordAssignments(assignedInside)
            // All forks in the loop should have the same set of variables assigned later, equal to the set
            // at the start of the loop.
            data.flow.recordAssignments(assignedInside)
            data.flow = entry.fork()
            data.forks[loop] = Fork(data.flow.assignedLater, assignedInside)
        }

        override fun visitWhileLoop(whileLoop: FirWhileLoop, data: MiniCfgData): Unit =
            visitLoop(whileLoop, data)

        override fun visitDoWhileLoop(doWhileLoop: FirDoWhileLoop, data: MiniCfgData): Unit =
            visitLoop(doWhileLoop, data)

        // TODO: liveness analysis - return/throw/break/continue terminate the flow.
        //   This is somewhat problematic though because try-catch and loops can restore it.
        //   It is not possible to implement liveness analysis partially - otherwise combinations of
        //   control flow structures can cause incorrect smartcasts. KT-59691

        override fun visitFunctionCall(functionCall: FirFunctionCall, data: MiniCfgData) {
            functionCall.explicitReceiver?.accept(this, data)
            if (functionCall.dispatchReceiver !== functionCall.explicitReceiver) {
                functionCall.dispatchReceiver?.accept(this, data)
            }
            if (functionCall.extensionReceiver !== functionCall.explicitReceiver && functionCall.extensionReceiver !== functionCall.dispatchReceiver) {
                functionCall.extensionReceiver?.accept(this, data)
            }
            // Delay processing of lambda args because lambda body are evaluated after all arguments have been evaluated.
            // TODO: this is not entirely correct (the lambda might be nested deep inside an expression), but also this
            //  entire override should be unnecessary as long as the full CFG builder visits everything in the right order. KT-59691
            val [postponedFunctionArgs, normalArgs] = functionCall.argumentList.arguments.partition { it is FirAnonymousFunctionExpression }
            normalArgs.forEach { it.accept(this, data) }
            postponedFunctionArgs.forEach { it.accept(this, data) }
            functionCall.calleeReference.accept(this, data)
        }

        override fun visitBlock(block: FirBlock, data: MiniCfgData) {
            data.variableDeclarations.addLast(mutableMapOf())
            visitElement(block, data)
            data.variableDeclarations.removeLast()
        }

        override fun visitProperty(property: FirProperty, data: MiniCfgData) {
            visitElement(property, data)
            if (property.isEffectivelyLocal) {
                data.variableDeclarations.last()[property.name] = property
            }
        }

        override fun visitWrappedDelegateExpression(wrappedDelegateExpression: FirWrappedDelegateExpression, data: MiniCfgData) {
            // An FirWrappedDelegateExpression contains the same expression twice for delegate creation:
            // 'provideDelegateCall' contains 'expression' as its explicit receiver in a 'providedDelegate()' call.
            // This causes 'expression' to be visited twice, thus an exponential growth in the number of expressions being analyzed.
            // So, only visit 'expression', as the local variable analysis will be the same.
            wrappedDelegateExpression.expression.accept(this, data)
        }

        override fun visitReplDeclarationReference(replDeclarationReference: FirReplDeclarationReference, data: MiniCfgData) {
            replDeclarationReference.symbol.fir.accept(this, data)
        }

        override fun visitReplPropertyInitializer(replPropertyInitializer: FirReplPropertyInitializer, data: MiniCfgData) {
            replPropertyInitializer.propertySymbol.fir.accept(this, data)
        }

        override fun visitReplPropertyDelegate(replPropertyDelegate: FirReplPropertyDelegate, data: MiniCfgData) {
            replPropertyDelegate.propertySymbol.fir.accept(this, data)
        }

        override fun visitReplExpressionReference(replExpressionReference: FirReplExpressionReference, data: MiniCfgData) {
            replExpressionReference.expressionRef.value.accept(this, data)
        }

        override fun visitVariableAssignment(variableAssignment: FirVariableAssignment, data: MiniCfgData) {
            visitElement(variableAssignment, data)
            if (variableAssignment.explicitReceiver != null) return
            variableAssignment.calleeReference?.let {
                val operatorAssignment = variableAssignment.source?.kind is KtFakeSourceElementKind.DesugaredIncrementOrDecrement
                data.recordAssignment(it, variableAssignment, operatorAssignment)
            }
        }

        override fun visitAugmentedAssignment(augmentedAssignment: FirAugmentedAssignment, data: MiniCfgData) {
            visitElement(augmentedAssignment, data)
            val lhs = augmentedAssignment.leftArgument as? FirQualifiedAccessExpression ?: return
            if (lhs.explicitReceiver != null) return
            data.recordAssignment(lhs.calleeReference, augmentedAssignment, operatorAssignment = true)
        }

        private fun MiniCfgData.recordAssignment(reference: FirReference, element: FirStatement, operatorAssignment: Boolean) {
            val name = (reference as? FirNamedReference)?.name ?: return
            val property = variableDeclarations.lastOrNull { name in it }?.get(name) ?: return

            val assignment = Assignment(operatorAssignment, AssignmentAnchor.of(element))
            assignments.getOrPut(property) { mutableListOf() }.add(assignment)
            flow.recordAssignment(property, assignment)
        }

        private fun MiniFlow.recordAssignment(property: FirProperty, assignment: Assignment) {
            if (!assignedLater.add(property, assignment)) return // Parents do not need to be updated if this flow is not updated.
            parents.forEach { it.recordAssignment(property, assignment) }
        }

        private fun MiniFlow.recordAssignments(properties: VariableAssignments) {
            if (!assignedLater.merge(properties)) return // Parents do not need to be updated if this flow is not updated.
            parents.forEach { it.recordAssignments(properties) }
        }

        class MiniCfgData {
            var flow: MiniFlow = MiniFlow.start()
            val variableDeclarations: ArrayDeque<MutableMap<Name, FirProperty>> = ArrayDeque(listOf(mutableMapOf()))
            val assignments: MutableMap<FirProperty, MutableList<Assignment>> = mutableMapOf()
            val forks: MutableMap<Any /* FirBasedSymbol<*> | FirLoop */, Fork> = mutableMapOf()
        }
    }
}

@CfgInternals
private object IdentitySnapshotFirMapper : SnapshotFirMapper {
    override fun <T : FirBasedSymbol<*>> mapSymbol(symbol: T): T = symbol
    override fun <T : FirElement> mapElement(element: T): T = element
}
