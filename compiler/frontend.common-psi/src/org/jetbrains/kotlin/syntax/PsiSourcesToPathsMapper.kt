/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.PsiSpecificApi

object PsiSourcesToPathsMapper : SourcesToPathsMapper() {
    override fun getSourceFilePath(sourceElement: KtSourceElement): String? {
        with(PsiParseTreeKind) {
            @OptIn(PsiSpecificApi::class)
            return sourceElement.psiContainingFilePath
        }
    }
}
