/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

import com.intellij.openapi.util.UnfairTextRange
import com.intellij.openapi.util.TextRange as PlatformTextRange

/**
 * Converts a text range of the IntelliJ Platform (e.g., the one of a PSI element) to the parse tree agnostic [TextRange].
 */
fun PlatformTextRange.toKotlinTextRange(): TextRange = TextRange(startOffset, endOffset)

/**
 * Converts the parse tree agnostic [TextRange] to the one of the IntelliJ Platform for the APIs that require it.
 * An improper range (e.g., [TextRange.IMPROPER_RANGE]) is converted to an unchecked platform range.
 */
fun TextRange.toPlatformTextRange(): PlatformTextRange = when {
    startOffset in 0..endOffset -> PlatformTextRange(startOffset, endOffset)
    else -> UnfairTextRange(startOffset, endOffset)
}
