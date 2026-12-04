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

object KmpParseTreeKind : ParseTreeKind() {
    override val isPsi: Boolean = false

    override val isKmp: Boolean = true

    override val PositioningStrategyKind.positioningStrategy: KmpPositioningStrategy
        get() = KmpPositioningStrategies[this]

    override fun createSourcesToPathsMapper(): KmpSourcesToPathsMapper = KmpSourcesToPathsMapper()

    /**
     * A tree is built for a single file, so all its nodes (including the file node, which is the root) belong to that file.
     * The check relies on a file having exactly one tree, which holds as long as files are parsed eagerly.
     */
    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        require(this is KmpSourceElement)
        require(fileSource is KmpSourceElement)
        return tree === fileSource.tree
    }

    @PsiSpecificApi
    override val KtSourceElement.psiContainingFilePath: String?
        get() = null
}
