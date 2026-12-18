/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree

/**
 * A file is identified by its tree: a [LightSyntaxTree] is built for a single file and is compared by identity.
 *
 * The mapping relies on a file having exactly one tree, which holds as long as files are parsed eagerly. The elements of any
 * other tree of the same file wouldn't be recognized as belonging to a registered file.
 */
class KmpSourcesToPathsMapper : NonPsiSourcesToPathsMapper<LightSyntaxTree>() {
    override val KtSourceElement.fileKey: LightSyntaxTree
        get() = (this as AbstractKmpSourceElement).tree
}
