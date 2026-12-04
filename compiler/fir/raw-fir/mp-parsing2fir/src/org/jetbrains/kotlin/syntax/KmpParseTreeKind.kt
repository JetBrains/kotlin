/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.PsiSpecificApi
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKind
import org.jetbrains.kotlin.diagnostics.KmpPositioningStrategies
import org.jetbrains.kotlin.diagnostics.KmpPositioningStrategy
import org.jetbrains.kotlin.fir.syntax.KmpSourceElement

object KmpParseTreeKind : ParseTreeKind() {
    override val isPsi: Boolean = false

    override val isKmp: Boolean = true

    override val PositioningStrategyKind.positioningStrategy: KmpPositioningStrategy
        get() = KmpPositioningStrategies[this]

    override fun createSourcesToPathsMapper(): KmpSourcesToPathsMapper = KmpSourcesToPathsMapper()

    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        require(this is KmpSourceElement)
        require(fileSource is KmpSourceElement)
        // A tree is built for a single file, and all the nodes of the tree are inside the file node, which is the root
        return tree === fileSource.tree && node != fileSource.node
    }

    @PsiSpecificApi
    override val KtSourceElement.psiContainingFilePath: String?
        get() = null
}
