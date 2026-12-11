/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import com.intellij.lang.LighterASTNode
import com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.idea.KotlinLanguage
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.syntaxId

class KtLightSourceElement(
    val lighterASTNode: LighterASTNode,
    override val startOffset: Int,
    override val endOffset: Int,
    val treeStructure: FlyweightCapableTreeStructure<LighterASTNode>,
    override val kind: KtSourceElementKind = KtRealSourceElementKind,
) : KtSourceElement() {
    @OptIn(KtImplementationDetail::class)
    override val syntaxId: SyntaxId
        get() = lighterASTNode.tokenType.syntaxId()

    override fun getElementTextInContextForDebug(): String {
        return treeStructure.toString(lighterASTNode).toString()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as KtLightSourceElement

        if (lighterASTNode != other.lighterASTNode) return false
        if (startOffset != other.startOffset) return false
        if (endOffset != other.endOffset) return false
        if (treeStructure != other.treeStructure) return false
        if (kind != other.kind) return false

        return true
    }

    override fun hashCode(): Int {
        var result = lighterASTNode.hashCode()
        result = 31 * result + startOffset
        result = 31 * result + endOffset
        result = 31 * result + treeStructure.hashCode()
        result = 31 * result + kind.hashCode()
        return result
    }

    override fun toString(): String = buildString {
        append(this@KtLightSourceElement::class.simpleName)
        append('(')
        append(lighterASTNode.tokenType)
        if (kind is KtFakeSourceElementKind) {
            append(", ").append(kind)
        }
        append(", ").append(startOffset).append("..").append(endOffset)
        append(')')
    }

    override fun fakeElement(
        newKind: KtFakeSourceElementKind,
        offsetStrategy: KtSourceElementOffsetStrategy,
    ): KtLightSourceElement {
        if (kind == newKind) return this
        val [startOffset, endOffset] = if (offsetStrategy is KtSourceElementOffsetStrategy.Custom) {
            offsetStrategy.startOffset to offsetStrategy.endOffset
        } else {
            startOffset to endOffset
        }

        return KtLightSourceElement(
            lighterASTNode,
            startOffset,
            endOffset,
            treeStructure,
            newKind
        )
    }

    override fun realElement(): KtSourceElement {
        return KtLightSourceElement(lighterASTNode, startOffset, endOffset, treeStructure, KtRealSourceElementKind)
    }

    override val text: CharSequence
        get() = treeStructure.toString(lighterASTNode)

    override val isKotlin: Boolean
        get() = treeStructure.root.tokenType.language == KotlinLanguage.INSTANCE
}

@Suppress("NOTHING_TO_INLINE")
inline fun LighterASTNode.toKtLightSourceElement(
    tree: FlyweightCapableTreeStructure<LighterASTNode>,
    kind: KtSourceElementKind = KtRealSourceElementKind,
    startOffset: Int = this.startOffset,
    endOffset: Int = this.endOffset,
): KtLightSourceElement = KtLightSourceElement(this, startOffset, endOffset, tree, kind)
