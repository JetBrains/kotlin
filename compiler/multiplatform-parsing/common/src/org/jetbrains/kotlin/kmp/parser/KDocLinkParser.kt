/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.parser.SyntaxTreeBuilder
import org.jetbrains.annotations.ApiStatus
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes

/**
 * Parses the contents of a Markdown link in KDoc. Uses the standard Kotlin lexer.
 */
@ApiStatus.Experimental
object KDocLinkParser : AbstractParser() {
    override val whitespaces: Set<SyntaxElementType> = KotlinSyntaxElementTypes.WHITESPACES
    override val comments: Set<SyntaxElementType> = KotlinSyntaxElementTypes.COMMENTS

    override fun parse(builder: SyntaxTreeBuilder) {
        val rootMarker = builder.mark()
        val hasLBracket = builder.tokenType == KotlinSyntaxElementTypes.LBRACKET
        if (hasLBracket) {
            builder.advanceLexer()
        }
        parseQualifiedName(builder)
        if (hasLBracket) {
            if (!builder.eof() && builder.tokenType != KotlinSyntaxElementTypes.RBRACKET) {
                builder.error("Closing bracket expected")
                while (!builder.eof() && builder.tokenType != KotlinSyntaxElementTypes.RBRACKET) {
                    builder.advanceLexer()
                }
            }
            if (builder.tokenType == KotlinSyntaxElementTypes.RBRACKET) {
                builder.advanceLexer()
            }
        } else {
            if (!builder.eof()) {
                builder.error("Expression expected")
                while (!builder.eof()) {
                    builder.advanceLexer()
                }
            }
        }
        rootMarker.done(KotlinSyntaxElementTypes.KDOC_MARKDOWN_LINK)
    }

    private fun parseQualifiedName(builder: SyntaxTreeBuilder) {
        var marker = builder.mark()
        while (true) {
            // don't highlight a word in a link as an error if it happens to be a Kotlin keyword
            if (!isName(builder.tokenType)) {
                marker.drop()
                builder.error("Identifier expected")
                break
            }
            builder.advanceLexer()
            marker.done(KotlinSyntaxElementTypes.KDOC_NAME)
            if (builder.tokenType != KotlinSyntaxElementTypes.DOT) {
                break
            }
            marker = marker.precede()
            builder.advanceLexer()
        }
    }

    private fun isName(tokenType: SyntaxElementType?): Boolean {
        return tokenType == KotlinSyntaxElementTypes.IDENTIFIER || tokenType in KotlinSyntaxElementTypes.HARD_KEYWORDS_AND_MODIFIERS
    }
}
