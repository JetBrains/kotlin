/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.PsiSpecificApi
import org.jetbrains.kotlin.diagnostics.LightTreePositioningStrategies
import org.jetbrains.kotlin.diagnostics.LightTreePositioningStrategy
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKind

object LightTreeParseTreeKind : ParseTreeKind() {
    override val isPsi: Boolean = false

    override val isKmp: Boolean = false

    override val PositioningStrategyKind.positioningStrategy: LightTreePositioningStrategy
        get() = LightTreePositioningStrategies[this]

    override fun createSourcesToPathsMapper(): LightTreeSourcesToPathsMapper = LightTreeSourcesToPathsMapper()

    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        require(this is KtLightSourceElement)
        require(fileSource is KtLightSourceElement)
        val fileNode = fileSource.lighterASTNode
        val tree = treeStructure
        return generateSequence(tree.getParent(lighterASTNode)) { tree.getParent(it) }.any { it == fileNode }
    }

    @PsiSpecificApi
    override val KtSourceElement.psiContainingFilePath: String?
        get() = null
}
