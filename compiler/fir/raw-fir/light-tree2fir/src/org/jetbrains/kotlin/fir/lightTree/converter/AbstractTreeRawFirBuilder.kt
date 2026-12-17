/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.lightTree.converter

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.builder.AbstractRawFirBuilder
import org.jetbrains.kotlin.fir.builder.Context
import org.jetbrains.kotlin.fir.declarations.FirReplSnippet
import org.jetbrains.kotlin.fir.declarations.builder.FirReplSnippetBuilder
import org.jetbrains.kotlin.fir.expressions.builder.FirBlockBuilder
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.isExpression
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

abstract class AbstractTreeRawFirBuilder<Node : Any, Type : Any>(
    baseSession: FirSession,
    context: Context<Node>,
) : AbstractRawFirBuilder<Node, Type>(baseSession, context) {
    protected fun Node.getAsStringWithoutBacktick(): String {
        return this.asText.replace("`", "")
    }

    abstract val Node.parent: Node?

    private fun Node.getModifierList(): Node? = getChildNodeBySyntaxId(KotlinSyntaxNodeTypeIds.MODIFIER_LIST)

    private fun Node.getVarargKeyword(): Node? = getChildNodeBySyntaxId(KotlinSyntaxTokenIds.VARARG_MODIFIER)

    override val Node.isVararg: Boolean
        get() = getModifierList()?.getVarargKeyword() != null

    override fun KtSourceElement.isChildInParentheses(): Boolean =
        toNode().parent?.syntaxId == KotlinSyntaxNodeTypeIds.PARENTHESIZED

    override val Node.receiverExpression: Node?
        get() {
            var candidate: Node? = null
            forEachChildren {
                when (it.syntaxId) {
                    KotlinSyntaxTokenIds.DOT, KotlinSyntaxTokenIds.SAFE_ACCESS, KotlinSyntaxTokenIds.ERROR_SAFE_ACCESS -> return candidate
                    else -> if (it.syntaxId.isExpression()) candidate = it
                }
            }
            return null
        }

    override val Node.selectorExpression: Node?
        get() {
            var isSelector = false
            forEachChildren {
                when (it.syntaxId) {
                    KotlinSyntaxTokenIds.DOT, KotlinSyntaxTokenIds.SAFE_ACCESS, KotlinSyntaxTokenIds.ERROR_SAFE_ACCESS -> isSelector = true
                    else -> if (isSelector && it.syntaxId.isExpression()) return it
                }
            }
            return null
        }

    override val Node.indexExpressions: List<Node>?
        get() = getChildNodeBySyntaxId(KotlinSyntaxNodeTypeIds.INDICES)?.forEachChildrenReturnList { node, container ->
            if (node.syntaxId.isExpression()) container += node
        }

    override fun Node.isArrayAccessExpression(): Boolean = syntaxId == KotlinSyntaxNodeTypeIds.ARRAY_ACCESS_EXPRESSION

    override fun Node.isSafeAccessExpression(): Boolean = when (syntaxId) {
        KotlinSyntaxNodeTypeIds.SAFE_ACCESS_EXPRESSION, KotlinSyntaxNodeTypeIds.ERROR_SAFE_ACCESS_EXPRESSION -> true
        else -> false
    }

    override fun Node.isStringInterpolationPrefixOrQuote(): Boolean = when (syntaxId) {
        KotlinSyntaxNodeTypeIds.STRING_INTERPOLATION_PREFIX, KotlinSyntaxTokenIds.OPEN_QUOTE, KotlinSyntaxTokenIds.CLOSING_QUOTE -> true
        else -> false
    }

    override fun Node.isLiteralStringTemplateEntry(): Boolean =
        syntaxId == KotlinSyntaxNodeTypeIds.LITERAL_STRING_TEMPLATE_ENTRY

    override fun Node.isEscapeStringTemplateEntry(): Boolean =
        syntaxId == KotlinSyntaxNodeTypeIds.ESCAPE_STRING_TEMPLATE_ENTRY

    override fun Node.isShortOrLongStringTemplateEntry(): Boolean = when (syntaxId) {
        KotlinSyntaxNodeTypeIds.SHORT_STRING_TEMPLATE_ENTRY, KotlinSyntaxNodeTypeIds.LONG_STRING_TEMPLATE_ENTRY -> true
        else -> false
    }

    override fun Type.toConstantValueKind(): ConstantValueKind? {
        return when (typeToSyntaxId()) {
            KotlinSyntaxNodeTypeIds.INTEGER_CONSTANT -> ConstantValueKind.Int
            KotlinSyntaxNodeTypeIds.FLOAT_CONSTANT -> ConstantValueKind.Float
            KotlinSyntaxNodeTypeIds.BOOLEAN_CONSTANT -> ConstantValueKind.Boolean
            KotlinSyntaxNodeTypeIds.CHARACTER_CONSTANT -> ConstantValueKind.Char
            KotlinSyntaxNodeTypeIds.NULL -> ConstantValueKind.Null
            else -> null
        }
    }

    /**
     * See [UNWRAPPABLE_TOKEN_TYPES][org.jetbrains.kotlin.psi.psiUtil.UNWRAPPABLE_TOKEN_TYPES]
     */
    override fun Node.unwrap(): Node? {
        // NOTE: By removing surrounding parentheses and labels, FirLabels will NOT be created for those labels.
        // This should be fine since the label is meaningless and unusable for a ++/-- argument or assignment LHS.
        var unwrapped: Node? = this
        while (true) {
            unwrapped = when (unwrapped?.syntaxId) {
                KotlinSyntaxNodeTypeIds.PARENTHESIZED -> unwrapped.getExpressionInParentheses()
                KotlinSyntaxNodeTypeIds.LABELED_EXPRESSION -> unwrapped.getLabeledExpression()
                KotlinSyntaxNodeTypeIds.ANNOTATED_EXPRESSION -> unwrapped.getAnnotatedExpression()
                else -> return unwrapped
            }
        }
    }

    abstract fun KtSourceElement.toNode(): Node

    /** Returns the children of the node. The result is not copied if the tree allows that, so it must not be modified. */
    abstract fun Node.getChildren(): List<Node>

    inline fun Node.forEachChildren(f: (Node) -> Unit) {
        val children = getChildren()
        // Iterate by index to avoid allocating an iterator on every call: the function is used for almost every node.
        // The lists of both trees are backed by arrays, so access by index is cheap.
        for (index in children.indices) {
            f(children[index])
        }
    }

    inline fun <T> Node.forEachChildrenReturnList(f: (Node, MutableList<T>) -> Unit): MutableList<T> {
        val container = mutableListOf<T>()
        forEachChildren { f(it, container) }
        return container
    }

    val Node.syntaxId: SyntaxId
        get() = elementType.typeToSyntaxId()

    abstract fun Type.typeToSyntaxId(): SyntaxId

    fun Node.getOperationSyntaxId(): SyntaxId {
        return getChildren().first().syntaxId
    }

    fun Node.getFirstChild(): Node? = getChildren().firstOrNull()

    fun Node.getFirstChildExpressionUnwrapped(): Node? {
        val expression = getFirstChildExpression() ?: return null
        return if (expression.syntaxId == KotlinSyntaxNodeTypeIds.PARENTHESIZED) {
            expression.getFirstChildExpressionUnwrapped()
        } else {
            expression
        }
    }

    fun Node.getFirstChildExpression(): Node? {
        return getChildren().firstOrNull { it.syntaxId.isExpression() }
    }

    fun Node.getLastChildExpression(): Node? {
        return getChildren().lastOrNull { it.syntaxId.isExpression() }
    }

    override fun Node.getExpressionInParentheses(): Node? {
        return getFirstChildExpression()
    }

    override fun Node.getAnnotatedExpression(): Node? = getFirstChildExpression()

    override fun Node.getLabeledExpression(): Node? = getLastChildExpression()

    override fun Node.getLabelName(): String? {
        if (syntaxId == KotlinSyntaxNodeTypeIds.FUNCTION) {
            return parent?.getLabelName()
        }
        this.forEachChildren {
            when (it.syntaxId) {
                KotlinSyntaxNodeTypeIds.LABEL_QUALIFIER -> return it.asText.replaceFirst("@", "").let(::unquoteIdentifier)
            }
        }
        return null
    }

    private fun unquoteIdentifier(quoted: String): String {
        if (quoted.indexOf('`') < 0) {
            return quoted
        }

        if (quoted.startsWith('`') && quoted.endsWith('`') && quoted.length >= 2) {
            return quoted.substring(1, quoted.length - 1)
        } else {
            return quoted
        }
    }

    override val Node.arrayExpression: Node?
        get() = getFirstChildExpression()

    fun Node.getChildNodeBySyntaxId(syntaxId: SyntaxId): Node? {
        forEachChildren {
            if (it.syntaxId == syntaxId) return it
        }
        return null
    }

    fun Node?.getChildNodesBySyntaxId(syntaxId: SyntaxId): List<Node> {
        return this?.forEachChildrenReturnList { node, container ->
            when (node.syntaxId) {
                syntaxId -> container += node
            }
        } ?: emptyList()
    }

    override fun convertReplSnippet(
        script: Node,
        scriptSource: KtSourceElement,
        fileName: String,
        snippetSetup: FirReplSnippetBuilder.() -> Unit,
        functionBodySetup: FirBlockBuilder.() -> Unit,
        statementsSetup: MutableList<FirElement>.() -> Unit,
    ): FirReplSnippet {
        shouldNotBeCalled("REPL snippets are converted by TreeRawFirDeclarationBuilderProxy")
    }
}
