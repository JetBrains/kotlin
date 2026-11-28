/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

import com.intellij.lang.LighterASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.util.getChildren

class UnreachableCodeLightTreeHelper(val tree: FlyweightCapableTreeStructure<LighterASTNode>) {
    fun LighterASTNode.hasChildrenInSet(set: Set<LighterASTNode>): Boolean {
        var result = false
        tree.traverseDescendants(this) {
            if (!result && it != this && it in set) {
                result = true
            }
            !result
        }
        return result
    }

    fun LighterASTNode.getLeavesOrReachableChildren(reachable: Set<LighterASTNode>, unreachable: Set<LighterASTNode>): List<LighterASTNode> {
        val result = mutableListOf<LighterASTNode>()
        tree.traverseDescendants(this) { element ->
            val isReachable = element in reachable && !element.hasChildrenInSet(unreachable)
            if (isReachable || element.getChildren(tree).isEmpty()) {
                result.add(element)
                false
            } else {
                true
            }
        }
        return result
    }

    fun List<LighterASTNode>.removeReachableElementsWithMeaninglessSiblings(reachableElements: Set<LighterASTNode>): List<LighterASTNode> {
        val childrenToRemove = mutableSetOf<LighterASTNode>()
        fun collectSiblingsIfMeaningless(elementIndex: Int, direction: Int) {
            val index = elementIndex + direction
            if (index !in indices) return

            val element = this[index]
            if (element.isFiller() || element.tokenType == KtTokens.COMMA) {
                childrenToRemove.add(element)
                collectSiblingsIfMeaningless(index, direction)
            }
        }
        for ([index, element] in this.withIndex()) {
            if (reachableElements.contains(element)) {
                childrenToRemove.add(element)
                collectSiblingsIfMeaningless(index, -1)
                collectSiblingsIfMeaningless(index, 1)
            }
        }
        return filter { it !in childrenToRemove }
    }

    fun List<TextRange>.mergeAdjacentTextRanges(): List<TextRange> {
        val result = ArrayList<TextRange>()
        val lastRange = fold(null as TextRange?) { currentTextRange, elementRange ->
            when {
                currentTextRange == null -> {
                    elementRange
                }
                currentTextRange.endOffset == elementRange.startOffset -> {
                    currentTextRange.union(elementRange)
                }
                else -> {
                    result.add(currentTextRange)
                    elementRange
                }
            }
        }
        if (lastRange != null) {
            result.add(lastRange)
        }
        return result
    }
}
