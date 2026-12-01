/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.lexer

import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.lexer.Lexer
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import com.intellij.platform.syntax.util.lexer.FlexAdapter
import com.intellij.platform.syntax.util.lexer.MergingLexerAdapter
import org.jetbrains.annotations.ApiStatus

@ApiStatus.Experimental
class KDocLexer : MergingLexerAdapter(
    FlexAdapter(KDocFlexLexer()),
    KDOC_TOKENS
) {
    companion object {
        val KDOC_TOKENS = syntaxElementTypeSetOf(KotlinSyntaxElementTypes.KDOC_TEXT, KotlinSyntaxElementTypes.KDOC_CODE_BLOCK_TEXT, SyntaxTokenTypes.WHITE_SPACE)
    }

    override fun merge(tokenType: SyntaxElementType, lexer: Lexer): SyntaxElementType {
        val nextTokenType = lexer.getTokenType()
        val nextTokenText = lexer.getTokenText()
        if (tokenType == KotlinSyntaxElementTypes.KDOC_CODE_BLOCK_TEXT && nextTokenType == KotlinSyntaxElementTypes.KDOC_TEXT && nextTokenText.isValidCodeFence()) {
            lexer.advance()
            return KotlinSyntaxElementTypes.KDOC_TEXT // Don't treat the trailing line as a part of a code block
        } else if (tokenType == KotlinSyntaxElementTypes.KDOC_CODE_BLOCK_TEXT || tokenType == KotlinSyntaxElementTypes.KDOC_CODE_SPAN_TEXT || tokenType == KotlinSyntaxElementTypes.KDOC_TEXT || tokenType == KotlinSyntaxElementTypes.WHITE_SPACE) {
            while (tokenType == lexer.getTokenType()) {
                lexer.advance()
            }
        }

        return tokenType
    }

    private fun String.isValidCodeFence(): Boolean =
        this.length >= 3 && (this[0] == '`' || this[0] == '~') && this.all { it == this[0] }

}
