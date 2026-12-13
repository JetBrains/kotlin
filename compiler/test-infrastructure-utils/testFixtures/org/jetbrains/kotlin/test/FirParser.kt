/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.cli.DEFAULT_PARSE_TREE_KIND
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind

enum class FirParser(val metaInfoAttribute: String, val parseTreeKind: ParseTreeKind) {
    Psi("PSI", PsiParseTreeKind),
    LightTree("LT", LightTreeParseTreeKind),
    KmpTree("KMP", KmpParseTreeKind);

    companion object {
        val Default = entries.single { it.parseTreeKind == DEFAULT_PARSE_TREE_KIND }
    }
}
