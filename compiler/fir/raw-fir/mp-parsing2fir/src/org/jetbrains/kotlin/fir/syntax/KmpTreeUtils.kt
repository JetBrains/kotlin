/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.syntax

import com.intellij.platform.syntax.SyntaxElementType
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.KotlinSyntaxIdSets
import org.jetbrains.kotlin.syntax.isExpression

/**
 * KMP parse tree utils that are supposed to be shared by syntax services (checkers, positioning strategies)
 * TODO: clean up, KT-92249.
 */
object KmpTreeUtils {
    fun LightSyntaxTree.selector(node: LightNode): LightNode? {
        var dotOrDoubleColonFound = false
        for (child in getChildren(node)) {
            if (getType(child).let {
                    it == KotlinSyntaxElementTypes.DOT ||
                            it == KotlinSyntaxElementTypes.COLONCOLON ||
                            it == KotlinSyntaxElementTypes.SAFE_ACCESS ||
                            it == KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS
                }
            ) {
                dotOrDoubleColonFound = true
                continue
            }
            if (dotOrDoubleColonFound && getType(child).syntaxId.isExpression()) {
                return child
            }
        }

        return null
    }

    fun LightSyntaxTree.getAssignmentLhsIfUnwrappable(node: LightNode): LightNode? =
        when {
            // In `++(x)` the LHS source `(x)` is the last child
            getType(node) == KotlinSyntaxElementTypes.PREFIX_EXPRESSION -> getChildren(node).lastOrNull()
            // In `(x)++` or `(x) = ...` the LHS source is the first child
            else -> getChildren(node).firstOrNull()
        }.takeIf { lhs ->
            lhs?.let { getType(it).syntaxId in KotlinSyntaxIdSets.UNWRAPPABLE_TOKEN_TYPES } == true
        }

    fun LightSyntaxTree.nameIdentifier(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.IDENTIFIER)

    fun LightSyntaxTree.collectDescendantsOfType(node: LightNode, type: SyntaxElementType): List<LightNode> {
        return buildList {
            fun collectDescendantByType(node: LightNode) {
                for (child in getChildren(node)) {
                    if (getType(child) == type) {
                        add(child)
                    }

                    collectDescendantByType(child)
                }
            }

            collectDescendantByType(node)
        }
    }

    fun LightSyntaxTree.getModifierList(node: LightNode): LightNode? =
        findChildByType(node, KotlinSyntaxElementTypes.MODIFIER_LIST)
}
