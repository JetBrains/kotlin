/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.builder

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes.ERROR_ELEMENT
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.lightTree.converter.AbstractTreeRawFirBuilder
import org.jetbrains.kotlin.fir.syntax.KmpSourceElement
import org.jetbrains.kotlin.kmp.lexer.BasicElementTypes
import org.jetbrains.kotlin.kmp.lexer.KtTokens
import org.jetbrains.kotlin.kmp.lexer.KtTokens.DOT
import org.jetbrains.kotlin.kmp.lexer.KtTokens.SAFE_ACCESS
import org.jetbrains.kotlin.kmp.parser.KtNodeTypes
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.BasicSyntaxElementTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.isExpression

@Suppress("UnstableApiUsage")
abstract class AbstractMultiplatformParsingRawFirBuilder(
    baseSession: FirSession,
    val tree: LightSyntaxTree,
    context: Context<LightNode> = Context(),
) : AbstractTreeRawFirBuilder<LightNode, SyntaxElementType>(baseSession, context) {
    override val LightNode.elementType: SyntaxElementType
        get() = tree.getType(this)

    override fun SyntaxElementType.typeToTokenId(): SyntaxId {
        val nodeTypeId = KtNodeTypes.getElementTypeId(this)
        if (nodeTypeId != BasicSyntaxElementTypeIds.NO_ID) return nodeTypeId
        val tokenId = KtTokens.getElementTypeId(this)
        if (tokenId != BasicSyntaxElementTypeIds.NO_ID) return tokenId
        return BasicElementTypes.getElementTypeId(this)
    }

    override fun KtSourceElement.isChildInParentheses(): Boolean {
        require(this is KmpSourceElement)
        return tree.getParent(node)?.let { tree.getType(it) == KtNodeTypes.PARENTHESIZED } ?: false
    }

    override fun LightNode.toFirSourceElement(kind: KtFakeSourceElementKind?): KtSourceElement {
        return KmpSourceElement(this, tree, kind = kind ?: KtRealSourceElementKind)
    }

    override fun KtSourceElement.toNode(): LightNode {
        return (this as KmpSourceElement).node
    }

    val LightNode.tokenType: SyntaxElementType
        get() = tree.getType(this)

    override val LightNode.asText: String
        get() = tree.getText(this).toString()

    override val LightNode.receiverExpression: LightNode?
        get() {
            var candidate: LightNode? = null
            forEachChildren {
                when (it.tokenType) {
                    DOT, SAFE_ACCESS -> return if (candidate?.tokenType != ERROR_ELEMENT) candidate else null
                    else -> candidate = it
                }
            }
            return null
        }

    override val LightNode.selectorExpression: LightNode?
        get() {
            var isSelector = false
            forEachChildren {
                when (it.tokenType) {
                    DOT, SAFE_ACCESS -> isSelector = true
                    else -> if (isSelector) {
                        return if (it.tokenType != ERROR_ELEMENT) it else null
                    }
                }
            }
            return null
        }

    override val LightNode.indexExpressions: List<LightNode>?
        get() = getChildNodeByTokenId(KotlinSyntaxNodeTypeIds.INDICES)?.let { indices ->
            tree.getChildren(indices).filter { it.toTokenId().isExpression() }
        }

    override fun LightNode.getParent(): LightNode? {
        return tree.getParent(this)
    }

    override fun LightNode.getChildren(): List<LightNode> {
        return tree.getChildren(this)
    }

    override fun LightNode.getChildrenAsArray(): Array<out LightNode?> {
        return getChildren().toTypedArray()
    }
}
