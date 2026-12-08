/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.diagnostics

/**
 * A text range defined by start and end (exclusive) offset.
 *
 * It's a port of `com.intellij.openapi.util.TextRange` that doesn't depend on the IntelliJ Platform,
 * so diagnostics can be positioned in the same way for every parse tree.
 *
 * Ranges are ordered by [startOffset] and then by [endOffset].
 */
class TextRange(
    val startOffset: Int,
    val endOffset: Int,
    checkForProperTextRange: Boolean = true,
) : Comparable<TextRange> {
    init {
        if (checkForProperTextRange) {
            require(startOffset in 0..endOffset) { "Invalid range specified: ($startOffset, $endOffset)" }
        }
    }

    val length: Int
        get() = endOffset - startOffset

    val isEmpty: Boolean
        get() = startOffset >= endOffset

    /** Returns the smallest range that contains both this range and [textRange]. */
    fun union(textRange: TextRange): TextRange {
        if (this == textRange) return this
        return TextRange(minOf(startOffset, textRange.startOffset), maxOf(endOffset, textRange.endOffset))
    }

    override fun compareTo(other: TextRange): Int {
        val startOffsetComparison = startOffset.compareTo(other.startOffset)
        return if (startOffsetComparison != 0) startOffsetComparison else endOffset.compareTo(other.endOffset)
    }

    override fun equals(other: Any?): Boolean {
        return other is TextRange && startOffset == other.startOffset && endOffset == other.endOffset
    }

    override fun hashCode(): Int = 31 * startOffset + endOffset

    override fun toString(): String = "($startOffset,$endOffset)"

    companion object {
        val EMPTY_RANGE: TextRange = TextRange(0, 0)
        val IMPROPER_RANGE: TextRange = TextRange(-1, -1, checkForProperTextRange = false)
        val IMPROPER_RANGES: List<TextRange> = listOf(IMPROPER_RANGE)
    }
}
