/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.builder

import com.intellij.platform.syntax.SyntaxElementType
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.lightTree.converter.AbstractTreeRawFirBuilder
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes.syntaxId
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.AbstractKmpSourceElement
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.createKmpSourceElement

@Suppress("UnstableApiUsage")
abstract class AbstractMultiplatformParsingRawFirBuilder(
    baseSession: FirSession,
    val tree: LightSyntaxTree,
    context: Context<LightNode> = Context(),
) : AbstractTreeRawFirBuilder<LightNode, SyntaxElementType>(baseSession, context) {
    override val LightNode.elementType: SyntaxElementType
        get() = tree.getType(this)

    override fun SyntaxElementType.typeToSyntaxId(): SyntaxId = syntaxId

    override fun LightNode.toFirSourceElement(kind: KtFakeSourceElementKind?): KtSourceElement {
        return createKmpSourceElement(this, tree, kind ?: KtRealSourceElementKind)
    }

    override fun KtSourceElement.toNode(): LightNode {
        return (this as AbstractKmpSourceElement).node
    }

    val LightNode.tokenType: SyntaxElementType
        get() = tree.getType(this)

    override val LightNode.asText: String
        get() = tree.getText(this).toString()

    override val LightNode.parent: LightNode?
        get() = tree.getParent(this)

    override fun LightNode.getChildren(): List<LightNode> {
        return tree.getChildren(this)
    }
}
