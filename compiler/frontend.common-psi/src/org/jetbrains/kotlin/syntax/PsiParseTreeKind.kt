/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtPsiSourceElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.PsiSpecificApi
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKind
import org.jetbrains.kotlin.diagnostics.PsiPositioningStrategies
import org.jetbrains.kotlin.diagnostics.PsiPositioningStrategy

object PsiParseTreeKind : ParseTreeKind() {
    override val isPsi: Boolean = true

    override val isKmp: Boolean = false

    override val PositioningStrategyKind.positioningStrategy: PsiPositioningStrategy<*>
        get() = PsiPositioningStrategies[this]

    override fun createSourcesToPathsMapper(): PsiSourcesToPathsMapper = PsiSourcesToPathsMapper()

    override fun KtSourceElement.isInsideFile(fileSource: KtSourceElement): Boolean {
        require(this is KtPsiSourceElement)
        require(fileSource is KtPsiSourceElement)
        return psi.containingFile == fileSource.psi
    }

    @PsiSpecificApi
    override val KtSourceElement.psiContainingFilePath: String?
        get() = (this as KtPsiSourceElement).psi.containingFile?.virtualFile?.path
}
