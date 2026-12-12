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
 * @param startOffset The start offset of the element; the offset of the [node] by default.
 * @param endOffset The end offset of the element; the offset of the [node] by default.
 * They differ from the offsets of the [node] for a fake element with a custom offset strategy, see [fakeElement].
 */
class KmpSourceElement(
    val node: LightNode,
    val tree: LightSyntaxTree,
    override val startOffset: Int = tree.getStartOffset(node),
    override val endOffset: Int = tree.getEndOffset(node),
    override val kind: KtSourceElementKind = KtRealSourceElementKind,
) : KtSourceElement() {
    override val syntaxId: SyntaxId
        get() = tree.getType(node).syntaxId

    override fun getElementTextInContextForDebug(): String = text.toString()

    override fun hashCode(): Int {
        var result = node.hashCode()
        result = 31 * result + startOffset
        result = 31 * result + endOffset
        result = 31 * result + tree.hashCode()
        result = 31 * result + kind.hashCode()
        return result
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true

        if (other !is KmpSourceElement) return false

        if (node != other.node) return false
        if (startOffset != other.startOffset) return false
        if (endOffset != other.endOffset) return false
        if (tree != other.tree) return false
        if (kind != other.kind) return false

        return true
    }

    override fun toString(): String = buildString {
        append(this@KmpSourceElement::class.simpleName)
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
    ): KmpSourceElement {
        if (kind == newKind) return this
        val [startOffset, endOffset] = if (offsetStrategy is KtSourceElementOffsetStrategy.Custom) {
            offsetStrategy.startOffset to offsetStrategy.endOffset
        } else {
            startOffset to endOffset
        }

        return KmpSourceElement(node, tree, startOffset, endOffset, newKind)
    }

    override fun realElement(): KtSourceElement {
        return KmpSourceElement(node, tree, startOffset, endOffset, KtRealSourceElementKind)
    }

    override val text: CharSequence
        get() = tree.getText(node)

    override val isKotlin: Boolean
        get() = tree.isKotlin
}
