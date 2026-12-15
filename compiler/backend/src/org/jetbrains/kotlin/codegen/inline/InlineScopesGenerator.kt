/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen.inline

import org.jetbrains.kotlin.codegen.optimization.common.isMeaningful
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.org.objectweb.asm.Label
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.tree.AbstractInsnNode
import org.jetbrains.org.objectweb.asm.tree.LabelNode
import org.jetbrains.org.objectweb.asm.tree.LineNumberNode
import org.jetbrains.org.objectweb.asm.tree.LocalVariableNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import org.jetbrains.org.objectweb.asm.tree.VarInsnNode

class InlineScopesGenerator {
    var inlinedScopes = 0
    var currentCallSiteLineNumber = 0

    private class InlineScopeNode(
        // The marker variable is only null for the root node
        val markerVariable: LocalVariableNode?,
        var scopeNumber: Int,
        var inlineNesting: Int,
        val parent: InlineScopeNode?
    ) {
        var callSiteLineNumber: Int? = null
        var surroundingScopeNumber: Int? = null

        val variables = mutableListOf<LocalVariableNode>()
        val children = mutableListOf<InlineScopeNode>()

        // The other LVT ranges of the marker variable if it is split.
        val markerVariablePieces = mutableListOf<LocalVariableNode>()

        val isRoot: Boolean
            get() = parent == null

        init {
            parent?.children?.add(this)
        }
    }

    private abstract inner class VariableRenamer {
        abstract fun computeInlineScopeInfo(node: InlineScopeNode)

        abstract fun LocalVariableNode.belongsToInlineScope(node: InlineScopeNode): Boolean

        open fun shouldSkipVariable(variable: LocalVariableNode): Boolean = false

        open fun inlineNesting(): Int = -1

        fun renameVariables(methodNode: MethodNode): Int {
            val pieces = mutableListOf<Pair<LocalVariableNode, LocalVariableNode>>()
            val rootNode = computeInlineScopesTree(methodNode, pieces)
            val maxScopeNumber = renameVariables(rootNode)
            for ([piece, firstPiece] in pieces) {
                piece.name = firstPiece.name
            }
            return maxScopeNumber
        }

        // `pieces` receives the later LVT ranges of split variables together with their first ranges.
        private fun computeInlineScopesTree(
            methodNode: MethodNode,
            pieces: MutableList<Pair<LocalVariableNode, LocalVariableNode>>
        ): InlineScopeNode {
            val rootNode = InlineScopeNode(null, 0, inlineNesting(), null)
            val localVariables = methodNode.localVariables ?: return rootNode

            // Inline function and lambda parameters are introduced before the corresponding inline marker variable,
            // so we need to keep track of them to assign to the correct scope later.
            val variablesWithNotMatchingDepth = mutableListOf<LocalVariableNode>()

            val labelToIndex = methodNode.getLabelToIndexMap()
            val sortedVariables = localVariables.sortedBy { labelToIndex[it.start.label] }

            // A lambda parameter has the same depth as the scope the lambda is called from, so it can only be told apart
            // from the variables of that scope by its range (KT-91573): it starts right before the marker variable of the
            // lambda, with only the initialization of the marker in between, and ends together with it.
            val markersByEnd = sortedVariables
                .filter { JvmAbi.isFakeLocalVariableForInline(it.name) }
                .groupBy { it.end.label }

            fun LocalVariableNode.isParameterOfFollowingScope(): Boolean =
                markersByEnd[end.label]?.any { it.startsRightAfter(this) } == true

            // A non-local return through a `finally` block splits the LVT ranges of the variables around the copied `finally`
            // code (KT-91572). The later ranges of a variable belong to the scope of its first range. Unlike for a new variable
            // with the same name and slot, nothing is stored into the slot between such a range and the previous one.
            val storesBySlot = mutableMapOf<Int, MutableList<Int>>()
            for ([index, insn] in methodNode.instructions.withIndex()) {
                if (insn is VarInsnNode && insn.opcode in Opcodes.ISTORE..Opcodes.ASTORE) {
                    storesBySlot.getOrPut(insn.`var`) { mutableListOf() } += index
                }
            }

            fun LocalVariableNode.continues(previous: LocalVariableNode): Boolean {
                val from = methodNode.instructions.indexOf(previous.end)
                val to = methodNode.instructions.indexOf(start)
                return from <= to && storesBySlot[index].orEmpty().none { it in from..<to }
            }

            val firstPieces = mutableMapOf<Triple<String, String, Int>, LocalVariableNode>()
            val lastPieces = mutableMapOf<Triple<String, String, Int>, LocalVariableNode>()
            val nodesOfMarkerVariables = mutableMapOf<LocalVariableNode, InlineScopeNode>()

            var seenInlineScopesNumber = 0
            var currentNode = rootNode
            for (variable in sortedVariables) {
                val key = Triple(variable.name, variable.desc, variable.index)
                val previousPiece = lastPieces.put(key, variable)
                if (previousPiece != null && variable.continues(previousPiece)) {
                    val firstPiece = firstPieces.getValue(key)
                    pieces += variable to firstPiece
                    nodesOfMarkerVariables[firstPiece]?.let {
                        it.markerVariablePieces += variable
                        currentNode = it
                    }
                    continue
                }
                firstPieces[key] = variable

                currentNode = currentNode.findClosestSurroundingScope(variable, labelToIndex)

                val name = variable.name
                if (JvmAbi.isFakeLocalVariableForInline(name)) {
                    seenInlineScopesNumber += 1

                    val newNode = InlineScopeNode(variable, seenInlineScopesNumber, currentNode.inlineNesting, currentNode)
                    nodesOfMarkerVariables[variable] = newNode
                    computeInlineScopeInfo(newNode)
                    currentNode = newNode

                    currentNode.variables.addAll(variablesWithNotMatchingDepth)
                    variablesWithNotMatchingDepth.clear()
                } else if (!currentNode.isRoot || !shouldSkipVariable(variable)) {
                    if (variable.belongsToInlineScope(currentNode) && !variable.isParameterOfFollowingScope()) {
                        currentNode.variables.add(variable)
                    } else {
                        variablesWithNotMatchingDepth.add(variable)
                    }
                }
            }

            return rootNode
        }

        // Returns the highest scope number given out, relative to `inlinedScopes`. It may exceed the number of markers:
        // the scope numbers of an already inlined body have gaps where markers were dropped, e.g. in `@InlineOnly` functions.
        private fun renameVariables(rootNode: InlineScopeNode): Int {
            var maxScopeNumber = 0
            val nodeStack = mutableListOf<InlineScopeNode>()
            nodeStack.addAll(rootNode.children)
            while (nodeStack.isNotEmpty()) {
                val node = nodeStack.removeLast()
                maxScopeNumber = maxOf(maxScopeNumber, node.scopeNumber)
                with(node) {
                    markerVariable!!.name = computeNewVariableName(
                        markerVariable.name,
                        scopeNumber + inlinedScopes,
                        callSiteLineNumber,
                        surroundingScopeNumber
                    )
                }

                for (variable in node.variables) {
                    variable.name = computeNewVariableName(
                        variable.name,
                        node.scopeNumber + inlinedScopes,
                        null,
                        null
                    )
                }

                nodeStack.addAll(node.children)
            }

            return maxScopeNumber
        }

        private fun InlineScopeNode.findClosestSurroundingScope(
            variable: LocalVariableNode,
            labelToIndex: Map<Label, Int>
        ): InlineScopeNode {
            fun LocalVariableNode.contains(other: LocalVariableNode): Boolean {
                val startIndex = labelToIndex[start.label] ?: return false
                val endIndex = labelToIndex[end.label] ?: return false
                val otherStartIndex = labelToIndex[other.start.label] ?: return false
                val otherEndIndex = labelToIndex[other.end.label] ?: return false
                return startIndex < otherStartIndex && endIndex >= otherEndIndex
            }

            fun InlineScopeNode.containsVariable(): Boolean =
                markerVariable!!.contains(variable) || markerVariablePieces.any { it.contains(variable) }

            var node = this
            while (!node.isRoot && !node.containsVariable()) {
                node = node.parent!!
            }
            return node
        }
    }

    // Return renamed marker variable name of the method inlined last or null otherwise.
    // Not null only when the method carried scope numbers, i.e. when `addInlineScopesInfoFromScopeNumbers` was called.
    fun addInlineScopesInfo(node: MethodNode, isRegeneratingAnonymousObject: Boolean): String? {
        val localVariables = node.localVariables
        if (localVariables?.isEmpty() == true) {
            return null
        }

        val markerVariablesWithoutScopeInfoNum = localVariables.count {
            JvmAbi.isFakeLocalVariableForInline(it.name) && !it.name.contains(INLINE_SCOPE_NUMBER_SEPARATOR)
        }

        return when {
            isRegeneratingAnonymousObject -> {
                if (markerVariablesWithoutScopeInfoNum > 0) {
                    addInlineScopesInfoFromIVSuffixesWhenRegeneratingAnonymousObject(node)
                }
                null
            }
            // When inlining a function its marker variable won't contain any scope numbers yet.
            // But if there are more than one marker variable like this, it means that we
            // are inlining the code produced by the old compiler versions, where inline scopes
            // have not been introduced.
            markerVariablesWithoutScopeInfoNum == 1 ->
                addInlineScopesInfoFromScopeNumbers(node)
            localVariables.none { JvmAbi.isFakeLocalVariableForInline(it.name) } -> {
                addInlineScopesInfoWithoutMarkers(node)
                null
            }
            else -> {
                addInlineScopesInfoFromIVSuffixes(node)
                null
            }
        }
    }

    // The inlined method has no marker variables at all: it is synthetic (e.g., generated by the atomicfu plugin) or was
    // compiled by an old compiler. Its variables must still not look like the variables of the method it is inlined into
    // (KT-91570), so they get scope numbers that no marker variable introduces, one per inline depth.
    private fun addInlineScopesInfoWithoutMarkers(node: MethodNode) {
        var maxDepth = 0
        for (variable in node.localVariables) {
            val depth = getInlineDepth(variable.name)
            maxDepth = maxOf(maxDepth, depth)
            variable.name = computeNewVariableName(variable.name, inlinedScopes + 1 + depth, null, null)
        }
        inlinedScopes += maxDepth + 1
    }

    private fun addInlineScopesInfoFromScopeNumbers(node: MethodNode): String {
        val inlinedFunctionMarkerVariable = node.localVariables.find {
            JvmAbi.isFakeLocalVariableForInline(it.name) && !it.name.contains(INLINE_SCOPE_NUMBER_SEPARATOR)
        } ?: error("Expected to find fake inline variable without inline scope suffix in ${node.name}")

        // The variables already carry scope numbers, so they are renamed by these numbers and not by the LVT ranges.
        // The ranges of one variable may be split, e.g., by `finally` blocks copied for non-local returns (KT-91572).
        // The only marker variable without scope info is the marker of the method being inlined (this code path is
        // only taken when there is exactly one such variable), and the variables without scope info are the locals of
        // that method. It is not necessarily the bytecode-first marker: in a $default stub of an inline function the
        // markers created while inlining default argument values precede the stub's own marker (KT-88995).
        // The method gets scope 1, so the scope numbers of the already inlined scopes are shifted by 1.
        var maxScopeNumber = 1
        for (variable in node.localVariables) {
            val name = variable.name
            val info = name.getInlineScopeInfo()
            val scopeNumber = (info?.scopeNumber ?: 0) + 1
            maxScopeNumber = maxOf(maxScopeNumber, scopeNumber)

            if (!JvmAbi.isFakeLocalVariableForInline(name)) {
                variable.name = computeNewVariableName(name, scopeNumber + inlinedScopes, null, null)
                continue
            }

            val callSiteLineNumber = if (info == null) currentCallSiteLineNumber else info.callSiteLineNumber ?: 0
            val surroundingScopeNumber = when {
                !name.isInlineLambdaName -> null
                // A lambda being inlined belongs to the function it is inlined into.
                info == null -> 0
                // Every lambda that is already inlined must have a surrounding scope number.
                // If it doesn't, then it means that we are inlining the code compiled by
                // the older versions of the Kotlin compiler, where surrounding scope numbers
                // haven't been introduced yet. This situation shouldn't happen, so add invalid info here.
                else -> info.surroundingScopeNumber?.let { it + inlinedScopes + 1 } ?: -1
            }
            variable.name = computeNewVariableName(name, scopeNumber + inlinedScopes, callSiteLineNumber, surroundingScopeNumber)
        }

        inlinedScopes += maxScopeNumber
        return inlinedFunctionMarkerVariable.name
    }

    private fun addInlineScopesInfoFromIVSuffixes(node: MethodNode) {
        val labelToLineNumber = node.getLabelToLineNumberMap()

        val renamer = object : VariableRenamer() {
            override fun computeInlineScopeInfo(node: InlineScopeNode) {
                val variable = node.markerVariable!!
                val name = variable.name
                val ivDepth = node.inlineNesting
                val scopeNumber = node.scopeNumber
                node.inlineNesting =
                    if (name.isInlineLambdaName) {
                        getInlineDepth(name)
                    } else {
                        ivDepth + 1
                    }

                node.callSiteLineNumber =
                    if (scopeNumber == 1) {
                        currentCallSiteLineNumber
                    } else {
                        // When inlining from the code compiled by the old compiler versions,
                        // the marker variable will not contain the call site line number.
                        // In this case we will take the line number of the variable start offset
                        // as the call site line number.
                        labelToLineNumber[variable.start.label] ?: 0
                    }

                if (name.isInlineLambdaName) {
                    node.surroundingScopeNumber = computeSurroundingScopeNumber(node)
                }
            }

            override fun LocalVariableNode.belongsToInlineScope(node: InlineScopeNode): Boolean =
                !node.isRoot && getInlineDepth(name) == node.inlineNesting
        }

        inlinedScopes += renamer.renameVariables(node)
    }

    private fun addInlineScopesInfoFromIVSuffixesWhenRegeneratingAnonymousObject(node: MethodNode) {
        val labelToLineNumber = node.getLabelToLineNumberMap()

        // This renamer is slightly different from the one we used when computing inline scopes from the
        // $iv suffixes. Here no function is being inlined, so the base depth in $iv suffixes is equal to 0.
        // When we meet the first marker variable, it should have its depth equal to 1. Apart from that,
        // when calculating call site line numbers, we always pick the line number of the marker variable
        // start offset and not rely on the `currentCallSiteLineNumber` field. Also, when computing surrounding
        // scope numbers we assign surrounding scope 0 (that represents the top frame) to inline lambda
        // marker variables that don't have a surrounding scope.
        val renamer = object : VariableRenamer() {
            // Here inline nesting means depth in $iv suffixes.
            // On contrary with the situation when we are inlining a function,
            // here we won't meet a marker variable that represents the method node.
            // When we meet the first marker variable, it should have depth equal to 1.
            override fun inlineNesting(): Int = 0

            override fun shouldSkipVariable(variable: LocalVariableNode): Boolean =
                getInlineDepth(variable.name.dropInlineScopeInfo()) == 0

            override fun computeInlineScopeInfo(node: InlineScopeNode) {
                val variable = node.markerVariable!!
                val ivDepth = node.inlineNesting
                val name = variable.name
                node.inlineNesting =
                    if (name.isInlineLambdaName) {
                        getInlineDepth(name)
                    } else {
                        ivDepth + 1
                    }

                node.callSiteLineNumber = labelToLineNumber[variable.start.label] ?: 0
                if (name.isInlineLambdaName) {
                    node.surroundingScopeNumber = computeSurroundingScopeNumber(node)
                }
            }

            override fun LocalVariableNode.belongsToInlineScope(node: InlineScopeNode): Boolean =
                !node.isRoot && getInlineDepth(name) == node.inlineNesting
        }

        renamer.renameVariables(node)
    }

    private fun computeSurroundingScopeNumber(currentNode: InlineScopeNode): Int {
        val scopeNumber = currentNode.scopeNumber
        val currentIVDepth = currentNode.inlineNesting
        if (scopeNumber == 1) {
            return 0
        }

        var surroundingScopeNumber: Int? = null
        var node = currentNode.parent
        while (node != null && !node.isRoot) {
            if (node.inlineNesting == currentIVDepth) {
                surroundingScopeNumber = node.scopeNumber
                break
            }
            node = node.parent
        }

        return surroundingScopeNumber?.plus(inlinedScopes) ?: 0
    }

    private fun computeNewVariableName(
        name: String,
        scopeNumber: Int,
        callSiteLineNumber: Int?,
        surroundingScopeNumber: Int?
    ): String {
        val prefix = name.dropInlineScopeInfo().dropInlineFunVarSuffixes()
        return buildString {
            append(prefix)
            append(INLINE_SCOPE_NUMBER_SEPARATOR)
            append(scopeNumber)

            if (callSiteLineNumber != null) {
                append(INLINE_SCOPE_NUMBER_SEPARATOR)
                append(callSiteLineNumber)

                if (surroundingScopeNumber != null) {
                    append(INLINE_SCOPE_NUMBER_SEPARATOR)
                    append(surroundingScopeNumber)
                }
            }
        }
    }
}

fun updateCallSiteLineNumber(name: String, calculate: (Int) -> Int): String {
    val (scopeNumber, callSiteLineNumber, surroundingScopeNumber) = name.getInlineScopeInfo() ?: return name
    // 0 stands for an unknown call site line number, there is nothing to map.
    if (callSiteLineNumber == null || callSiteLineNumber == 0) {
        return name
    }

    // A line that can't be mapped becomes unknown.
    val newLineNumber = calculate(callSiteLineNumber).coerceAtLeast(0)
    if (newLineNumber == callSiteLineNumber) {
        return name
    }

    val newName = name
        .dropInlineScopeInfo()
        .addScopeInfo(scopeNumber)
        .addScopeInfo(newLineNumber)

    if (surroundingScopeNumber == null) {
        return newName
    }
    return newName.addScopeInfo(surroundingScopeNumber)
}

// Only the initialization of this marker variable lies between the start of `variable` and the start of this marker.
private fun LocalVariableNode.startsRightAfter(variable: LocalVariableNode): Boolean {
    var insn: AbstractInsnNode? = variable.start
    while (insn != null && insn != start) {
        val isMarkerInitialization =
            insn.opcode == Opcodes.ICONST_0 || insn is VarInsnNode && insn.opcode == Opcodes.ISTORE && insn.`var` == index
        if (insn.isMeaningful && !isMarkerInitialization) return false
        insn = insn.next
    }
    return insn == start
}

internal fun MethodNode.getLabelToIndexMap(): Map<Label, Int> =
    instructions.filterIsInstance<LabelNode>()
        .withIndex()
        .associate { [index, labelNode] ->
            labelNode.label to index
        }

private fun MethodNode.getLabelToLineNumberMap(): Map<Label, Int> {
    val result = mutableMapOf<Label, Int>()
    var currentLineNumber = 0
    for (insn in instructions) {
        if (insn is LineNumberNode) {
            currentLineNumber = insn.line
        } else if (insn is LabelNode) {
            result[insn.label] = currentLineNumber
        }
    }

    return result
}

fun String.addScopeInfo(number: Int): String =
    "$this$INLINE_SCOPE_NUMBER_SEPARATOR$number"

private fun getInlineDepth(variableName: String): Int {
    var endIndex = variableName.length
    var depth = 0

    val suffixLen = INLINE_FUN_VAR_SUFFIX.length
    // A suffix never starts in the encoded inline class of the name. For example, `$v$c$kotlin$_UInt$$iv` has no suffix.
    val sourceNameStart = ValueClassParameterNames.sourceNameStart(variableName)
    while (endIndex - suffixLen >= sourceNameStart) {
        if (variableName.substring(endIndex - suffixLen, endIndex) != INLINE_FUN_VAR_SUFFIX) {
            break
        }

        depth++
        endIndex -= suffixLen
    }

    return depth
}

/**
 * Drops the [INLINE_FUN_VAR_SUFFIX] suffixes at the end of the name.
 * A `$iv` in the middle of the name belongs to the name itself, for example to a name that encodes a value class,
 * see [org.jetbrains.kotlin.load.java.ValueClassParameterNames].
 */
private fun String.dropInlineFunVarSuffixes(): String = dropLast(getInlineDepth(this) * INLINE_FUN_VAR_SUFFIX.length)

private val String.isInlineLambdaName: Boolean
    get() = startsWith(JvmAbi.LOCAL_VARIABLE_NAME_PREFIX_INLINE_ARGUMENT)
