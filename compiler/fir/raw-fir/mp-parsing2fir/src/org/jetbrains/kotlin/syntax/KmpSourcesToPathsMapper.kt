/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.fir.syntax.KmpSourceElement
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree

/**
 * A file is identified by its tree: a [LightSyntaxTree] is built for a single file and is compared by identity.
 *
 * It assumes that a file has a single tree, which holds while files are parsed non-lazily. The elements of any other tree
 * of the same file wouldn't be recognized as belonging to a registered file.
 */
class KmpSourcesToPathsMapper : NonPsiSourcesToPathsMapper<LightSyntaxTree>() {
    override val KtSourceElement.fileKey: LightSyntaxTree
        get() = (this as KmpSourceElement).tree
}
