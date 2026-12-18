/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.KtSourceElementOffsetStrategy
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree

/**
 * The source element backed by a [node] of the KMP parse tree ([tree]).
 *
 * It is either a real element ([KmpSourceElement]), which stores nothing but the [node] and the [tree],
 * or a fake one ([KmpFakeSourceElement]), which also stores its kind and offsets.
 */
sealed class AbstractKmpSourceElement(
    val node: LightNode,
    val tree: LightSyntaxTree,
) : KtSourceElement() {
    override val syntaxId: SyntaxId
        get() = tree.getType(node).syntaxId

    override fun getElementTextInContextForDebug(): String = text.toString()

    /**
     * The offsets are left out because they are derived from [node] and [tree] for most of the elements ([KmpSourceElement]).
     */
    override fun hashCode(): Int {
        var result = node.hashCode()
        result = 31 * result + tree.hashCode()
        result = 31 * result + kind.hashCode()
        return result
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true

        if (other !is AbstractKmpSourceElement) return false

        if (node != other.node) return false
        if (tree != other.tree) return false
        if (kind != other.kind) return false
        if (startOffset != other.startOffset) return false
        if (endOffset != other.endOffset) return false

        return true
    }

    override fun toString(): String = buildString {
        append("KmpSourceElement")
        append('(')
        append(tree.getType(node))
        if (kind is KtFakeSourceElementKind) {
            append(", ").append(kind)
        }
        append(", ").append(startOffset).append("..").append(endOffset)
        append(')')
    }

    override fun fakeElement(
        newKind: KtFakeSourceElementKind,
        offsetStrategy: KtSourceElementOffsetStrategy,
    ): AbstractKmpSourceElement {
        if (kind == newKind) return this
        return if (offsetStrategy is KtSourceElementOffsetStrategy.Custom) {
            KmpFakeSourceElement(node, tree, offsetStrategy.startOffset, offsetStrategy.endOffset, newKind)
        } else {
            KmpFakeSourceElement(node, tree, startOffset, endOffset, newKind)
        }
    }

    override fun realElement(): AbstractKmpSourceElement = if (kind is KtRealSourceElementKind) this else KmpSourceElement(node, tree)

    override val text: CharSequence
        get() = tree.getText(node)
}

/**
 * The real source element.
 *
 * Its offsets are the offsets of the [node], and they are taken from the [tree] on every access instead of being stored;
 * the [kind] is not stored either. This keeps the element small: there is an element for almost every FIR node.
 */
class KmpSourceElement(node: LightNode, tree: LightSyntaxTree) : AbstractKmpSourceElement(node, tree) {
    override val startOffset: Int
        get() = tree.getStartOffset(node)

    override val endOffset: Int
        get() = tree.getEndOffset(node)

    override val kind: KtSourceElementKind
        get() = KtRealSourceElementKind
}

/**
 * The fake source element.
 *
 * Its offsets are stored because they can differ from the offsets of the [node] (see [KtSourceElementOffsetStrategy.Custom]),
 * and so is its [kind], because there are many fake kinds.
 */
class KmpFakeSourceElement(
    node: LightNode,
    tree: LightSyntaxTree,
    override val startOffset: Int,
    override val endOffset: Int,
    override val kind: KtFakeSourceElementKind,
) : AbstractKmpSourceElement(node, tree)

/**
 * Creates the source element of the [kind] for the [node] of the [tree]; its offsets are the offsets of the [node].
 */
fun createKmpSourceElement(node: LightNode, tree: LightSyntaxTree, kind: KtSourceElementKind): AbstractKmpSourceElement =
    when (kind) {
        is KtRealSourceElementKind -> KmpSourceElement(node, tree)
        is KtFakeSourceElementKind -> KmpFakeSourceElement(node, tree, tree.getStartOffset(node), tree.getEndOffset(node), kind)
    }
