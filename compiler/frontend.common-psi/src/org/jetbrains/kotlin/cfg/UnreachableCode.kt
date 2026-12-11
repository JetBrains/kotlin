/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cfg

import org.jetbrains.kotlin.diagnostics.UnreachableCodePsiHelper

/**
 * Keeps the code that calls `UnreachableCode.getUnreachableTextRanges` compilable (e.g., the Kotlin IDE plugin).
 */
@Deprecated(
    "Use `UnreachableCodePsiHelper` instead",
    ReplaceWith("UnreachableCodePsiHelper", "org.jetbrains.kotlin.diagnostics.UnreachableCodePsiHelper"),
)
typealias UnreachableCode = UnreachableCodePsiHelper
