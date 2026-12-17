/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.lightTree.converter

import com.intellij.lang.LighterASTNode
import com.intellij.openapi.util.Ref
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.*
import org.jetbrains.kotlin.diagnostics.isExpression
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.builder.Context
import org.jetbrains.kotlin.lexer.KtTokens.*
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.syntaxId
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.util.getChildren

/**
 * Builds raw FIR from [LighterASTNode] elements.
 *
 * Light tree builders are used in compiler mode, where the light tree AST is the default representation. In Analysis API mode, light tree
 * builders are not used and raw FIR is instead built from PSI.
 *
 * In compiler mode, all symbol IDs are unique. Consequently, light tree builders create their symbols with the default constructors,
 * which create unique symbol IDs (see [FirBasedSymbol][org.jetbrains.kotlin.fir.symbols.FirBasedSymbol]).
 */
abstract class AbstractLightTreeRawFirBuilder(
    baseSession: FirSession,
    val tree: FlyweightCapableTreeStructure<LighterASTNode>,
    context: Context<LighterASTNode> = Context()
) : AbstractTreeRawFirBuilder<LighterASTNode, IElementType>(baseSession, context) {

    override fun LighterASTNode.toFirSourceElement(kind: KtFakeSourceElementKind?): KtLightSourceElement {
        val startOffset = tree.getStartOffset(this)
        val endOffset = tree.getEndOffset(this)
        return toKtLightSourceElement(tree, kind ?: KtRealSourceElementKind, startOffset, endOffset)
    }

    override fun KtSourceElement.toNode(): LighterASTNode {
        return (this as KtLightSourceElement).lighterASTNode
    }

    override fun KtSourceElement.isChildInParentheses(): Boolean {
        require(this is KtLightSourceElement)
        return treeStructure.getParent(lighterASTNode)?.tokenType == KtNodeTypes.PARENTHESIZED
    }

    override val LighterASTNode.elementType: IElementType
        get() = this.tokenType

    @OptIn(KtImplementationDetail::class)
    override fun IElementType.typeToTokenId(): SyntaxId = syntaxId()

    override val LighterASTNode.asText: String
        get() = this.toString()

    override fun LighterASTNode.getChildren(): List<LighterASTNode> {
        return getChildren(tree)
    }

    override val LighterASTNode.receiverExpression: LighterASTNode?
        get() {
            var candidate: LighterASTNode? = null
            forEachChildren {
                when (it.tokenType) {
                    DOT, SAFE_ACCESS, ERROR_SAFE_ACCESS -> return if (candidate?.elementType != TokenType.ERROR_ELEMENT) candidate else null
                    else -> candidate = it
                }
            }
            return null
        }

    override val LighterASTNode.selectorExpression: LighterASTNode?
        get() {
            var isSelector = false
            forEachChildren {
                when (it.tokenType) {
                    DOT, SAFE_ACCESS, ERROR_SAFE_ACCESS -> isSelector = true
                    else -> if (isSelector) {
                        return if (it.elementType != TokenType.ERROR_ELEMENT) it else null
                    }
                }
            }
            return null
        }

    override val LighterASTNode.indexExpressions: List<LighterASTNode>?
        get() = getChildNodeByTokenId(KotlinSyntaxNodeTypeIds.INDICES)?.getChildrenAsArray()?.filterNotNull()?.filter { it.isExpression() }

    override fun LighterASTNode.getParent(): LighterASTNode? {
        return tree.getParent(this)
    }

    override fun LighterASTNode.getChildrenAsArray(): Array<out LighterASTNode?> {
        val kidsRef = Ref<Array<LighterASTNode?>>()
        tree.getChildren(this, kidsRef)
        return kidsRef.get()
    }
}
