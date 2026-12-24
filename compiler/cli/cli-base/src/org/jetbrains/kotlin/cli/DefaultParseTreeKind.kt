/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

/*
 * A facade for the default parse tree kind, which is the KMP one, and the KMP tree is absent in the Analysis API.
 * It's the only code in this module that is allowed to refer to that tree, see `NonPsiTreeUtils` for the similar facade.
 */

@file:JvmName("DefaultParseTreeKind")

package org.jetbrains.kotlin.cli

import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.ParseTreeKind

/**
 * The parse tree kind that [CompilerConfiguration.Companion.create][org.jetbrains.kotlin.cli.create] uses
 * when the kind isn't provided.
 *
 * It's a getter instead of an initialized property to load [KmpParseTreeKind] only when the default is requested:
 * the Analysis API ships this module without that class, so it must always provide the parse tree kind explicitly.
 */
val DEFAULT_PARSE_TREE_KIND: ParseTreeKind get() = KmpParseTreeKind
