/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser.utils

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.parser.SyntaxTreeBuilder
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import com.intellij.platform.syntax.util.parser.SyntaxTreeBuilderAdapter
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.utils.Stack

internal interface SemanticWhitespaceAwareSyntaxBuilder : SyntaxTreeBuilder {
    fun newlineBeforeCurrentToken(): Boolean
    fun disableNewlines()
    fun enableNewlines()
    fun restoreNewlinesState()

    fun restoreJoiningComplexTokensState()
    fun enableJoiningComplexTokens()
    fun disableJoiningComplexTokens()

    /**
     * Returns the start and end offsets of the context parameter lists of the remembered modifier list at the current offset,
     * in pairs, or `null` if the modifier list at the current offset isn't remembered. The parser remembers the modifier
     * lists whose context parameter lists became errors because the declaration after them can't have context parameters.
     * A rollback doesn't make the builder forget a list, so that the next parse of it starts with its context parameter lists
     * as errors and skips to their ends, see `KotlinParsing.doParseModifierList`.
     */
    fun getContextParameterListsOfRememberedModifierList(): IntArray?
    fun rememberModifierListWithContextErrors(startOffset: Int, contextParameterListOffsets: IntArray)
    fun forgetModifierListWithContextErrors(startOffset: Int)

    override fun isWhitespaceOrComment(elementType: SyntaxElementType): Boolean
}

internal class SemanticWhitespaceAwareSyntaxBuilderImpl(val delegate: SyntaxTreeBuilder) : SyntaxTreeBuilderAdapter(delegate),
    SemanticWhitespaceAwareSyntaxBuilder {
    companion object {
        private val complexTokens = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.SAFE_ACCESS, KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS, KotlinSyntaxElementTypes.ELVIS, KotlinSyntaxElementTypes.EXCLEXCL)
        private val newlineBeforeCurrentTokenIgnoredSet =
            syntaxElementTypeSetOf(KotlinSyntaxElementTypes.BLOCK_COMMENT, KotlinSyntaxElementTypes.DOC_COMMENT, KotlinSyntaxElementTypes.EOL_COMMENT, KotlinSyntaxElementTypes.SHEBANG_COMMENT)
    }

    private val joinComplexTokensStack = Stack<Boolean>().apply { push(true) }
    private val newlinesEnabledStack = Stack<Boolean>().apply { push(true) }
    private var rememberedModifierListsWithContextErrors: MutableMap<Int, IntArray>? = null

    override fun isWhitespaceOrComment(elementType: SyntaxElementType): Boolean {
        return delegate.isWhitespaceOrComment(elementType)
    }

    override fun getContextParameterListsOfRememberedModifierList(): IntArray? {
        return rememberedModifierListsWithContextErrors?.get(currentOffset)
    }

    override fun rememberModifierListWithContextErrors(startOffset: Int, contextParameterListOffsets: IntArray) {
        val lists = rememberedModifierListsWithContextErrors ?: mutableMapOf<Int, IntArray>().also { rememberedModifierListsWithContextErrors = it }
        lists[startOffset] = contextParameterListOffsets
    }

    override fun forgetModifierListWithContextErrors(startOffset: Int) {
        rememberedModifierListsWithContextErrors?.remove(startOffset)
    }

    override fun newlineBeforeCurrentToken(): Boolean {
        if (!newlinesEnabledStack.peek()) return false

        if (eof()) return true

        // TODO: maybe, memoize this somehow?
        for (i in 1..currentOffset) {
            val previousToken = rawLookup(-i)

            if (newlineBeforeCurrentTokenIgnoredSet.contains(previousToken)) {
                continue
            }

            if (previousToken !== SyntaxTokenTypes.WHITE_SPACE) {
                break
            }

            val previousTokenStart = rawTokenTypeStart(-i)
            val previousTokenEnd = rawTokenTypeStart(-i + 1)

            require(previousTokenStart >= 0)
            require(previousTokenEnd < text.length)

            for (j in previousTokenStart..<previousTokenEnd) {
                if (text[j] == '\n') {
                    return true
                }
            }
        }

        return false
    }

    override fun disableNewlines() {
        newlinesEnabledStack.push(false)
    }

    override fun enableNewlines() {
        newlinesEnabledStack.push(true)
    }

    override fun restoreNewlinesState() {
        require(newlinesEnabledStack.size > 1)
        newlinesEnabledStack.pop()
    }

    private fun joinComplexTokens(): Boolean {
        return joinComplexTokensStack.peek()
    }

    override fun restoreJoiningComplexTokensState() {
        joinComplexTokensStack.pop()
    }

    override fun enableJoiningComplexTokens() {
        joinComplexTokensStack.push(true)
    }

    override fun disableJoiningComplexTokens() {
        joinComplexTokensStack.push(false)
    }

    override val tokenType: SyntaxElementType?
        get() {
            if (!joinComplexTokens()) return super.tokenType
            return getJoinedTokenType(super.tokenType, 1)
        }

    private fun getJoinedTokenType(rawTokenType: SyntaxElementType?, rawLookupSteps: Int): SyntaxElementType? {
        if (rawTokenType === KotlinSyntaxElementTypes.QUEST) {
            val nextRawToken = rawLookup(rawLookupSteps)
            if (nextRawToken === KotlinSyntaxElementTypes.DOT) return KotlinSyntaxElementTypes.SAFE_ACCESS
            if (nextRawToken === KotlinSyntaxElementTypes.COLON) return KotlinSyntaxElementTypes.ELVIS
        } else if (rawTokenType === KotlinSyntaxElementTypes.OR) {
            val nextRawToken = rawLookup(rawLookupSteps)
            if (nextRawToken === KotlinSyntaxElementTypes.DOT) return KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS
        } else if (rawTokenType === KotlinSyntaxElementTypes.EXCL) {
            val nextRawToken = rawLookup(rawLookupSteps)
            if (nextRawToken === KotlinSyntaxElementTypes.EXCL) return KotlinSyntaxElementTypes.EXCLEXCL
        }
        return rawTokenType
    }

    override fun advanceLexer() {
        if (!joinComplexTokens()) {
            super.advanceLexer()
            return
        }
        val tokenType = tokenType
        if (complexTokens.contains(tokenType)) {
            val mark = mark()
            super.advanceLexer()
            super.advanceLexer()
            mark.collapse(tokenType!!)
        } else {
            super.advanceLexer()
        }
    }

    override val tokenText: String?
        get() {
            if (!joinComplexTokens()) return super.tokenText
            val tokenType = tokenType
            if (complexTokens.contains(tokenType)) {
                if (tokenType === KotlinSyntaxElementTypes.ELVIS) return "?:"
                if (tokenType === KotlinSyntaxElementTypes.SAFE_ACCESS) return "?."
                if (tokenType === KotlinSyntaxElementTypes.ERROR_SAFE_ACCESS) return "|."
            }
            return super.tokenText
        }

    override fun lookAhead(steps: Int): SyntaxElementType? {
        if (!joinComplexTokens()) return super.lookAhead(steps)

        if (complexTokens.contains(tokenType)) {
            return super.lookAhead(steps + 1)
        }
        return getJoinedTokenType(super.lookAhead(steps), 2)
    }
}

internal class SemanticWhitespaceAwareSyntaxBuilderForByClause(val builder: SemanticWhitespaceAwareSyntaxBuilder) : SemanticWhitespaceAwareSyntaxBuilder by builder {
    var stackSize: Int = 0
        private set

    override fun disableNewlines() {
        builder.disableNewlines()
        stackSize++
    }

    override fun enableNewlines() {
        builder.enableNewlines()
        stackSize++
    }

    override fun restoreNewlinesState() {
        builder.restoreNewlinesState()
        stackSize--
    }
}

internal class TruncatedSemanticWhitespaceAwareSyntaxBuilder(val builder: SemanticWhitespaceAwareSyntaxBuilder, private val eofPosition: Int) :
    SemanticWhitespaceAwareSyntaxBuilder by builder {
    override fun eof(): Boolean {
        return builder.eof() || isOffsetBeyondEof(currentOffset)
    }

    override val tokenText: String?
        get() {
            if (eof()) return null
            return builder.tokenText
        }

    override val tokenType: SyntaxElementType?
        get() {
            if (eof()) return null
            return builder.tokenType
        }

    override fun lookAhead(steps: Int): SyntaxElementType? {
        if (eof()) return null

        val rawLookAheadSteps = rawLookAhead(steps)
        if (isOffsetBeyondEof(rawTokenTypeStart(rawLookAheadSteps))) return null

        return builder.rawLookup(rawLookAheadSteps)
    }

    private fun rawLookAhead(steps: Int): Int {
        // This code reproduces the behavior of SyntaxTreeBuilder.lookAhead(), but returns a number of raw steps instead of a token type
        // This is required for implementing truncated builder behavior
        var steps = steps
        var cur = 0
        while (steps > 0) {
            cur++

            var rawTokenType = rawLookup(cur)
            while (rawTokenType != null && isWhitespaceOrComment(rawTokenType)) {
                cur++
                rawTokenType = rawLookup(cur)
            }

            steps--
        }
        return cur
    }

    private fun isOffsetBeyondEof(offsetFromCurrent: Int): Boolean {
        return eofPosition in 0..offsetFromCurrent
    }
}
