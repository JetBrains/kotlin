/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp.parser

import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.emptySyntaxElementTypeSet
import com.intellij.platform.syntax.parser.SyntaxTreeBuilder
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.annotations.ApiStatus
import org.jetbrains.kotlin.kmp.lexer.KDocKnownTag
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes

@ApiStatus.Experimental
object KDocParser : AbstractParser() {
    override val whitespaces: Set<SyntaxElementType> = syntaxElementTypeSetOf(SyntaxTokenTypes.WHITE_SPACE)
    override val comments: Set<SyntaxElementType> = emptySyntaxElementTypeSet()

    override fun parse(builder: SyntaxTreeBuilder) {
        val rootMarker = builder.mark()

        if (builder.tokenType === KotlinSyntaxElementTypes.KDOC_START) {
            builder.advanceLexer()
        }
        var currentSectionMarker: SyntaxTreeBuilder.Marker? = builder.mark()

        // todo: parse KDoc tags, markdown, etc...
        while (!builder.eof()) {
            when {
                builder.tokenType === KotlinSyntaxElementTypes.KDOC_TAG_NAME -> {
                    currentSectionMarker = parseTag(builder, currentSectionMarker!!)
                }
                builder.tokenType === KotlinSyntaxElementTypes.KDOC_END -> {
                    if (currentSectionMarker != null) {
                        currentSectionMarker.done(KotlinSyntaxElementTypes.KDOC_SECTION)
                        currentSectionMarker = null
                    }
                    builder.advanceLexer()
                }
                else -> {
                    builder.advanceLexer()
                }
            }
        }

        currentSectionMarker?.done(KotlinSyntaxElementTypes.KDOC_SECTION)
        rootMarker.done(KotlinSyntaxElementTypes.DOC_COMMENT)
    }

    private fun parseTag(builder: SyntaxTreeBuilder, currentSectionMarker: SyntaxTreeBuilder.Marker): SyntaxTreeBuilder.Marker {
        var currentSectionMarker = currentSectionMarker
        val tagName = builder.tokenText
        val knownTag = KDocKnownTag.findByTagName(tagName!!)
        if (knownTag != null && knownTag.isSectionStart) {
            currentSectionMarker.done(KotlinSyntaxElementTypes.KDOC_SECTION)
            currentSectionMarker = builder.mark()
        }
        val tagStart = builder.mark()
        builder.advanceLexer()

        while (!builder.eof() && !isAtEndOfTag(builder)) {
            builder.advanceLexer()
        }
        tagStart.done(KotlinSyntaxElementTypes.KDOC_TAG)
        return currentSectionMarker
    }

    private fun isAtEndOfTag(builder: SyntaxTreeBuilder): Boolean {
        if (builder.tokenType === KotlinSyntaxElementTypes.KDOC_END) {
            return true
        }
        if (builder.tokenType === KotlinSyntaxElementTypes.KDOC_LEADING_ASTERISK) {
            var lookAheadCount = 1
            if (builder.lookAhead(1) === KotlinSyntaxElementTypes.KDOC_TEXT) {
                lookAheadCount++
            }
            if (builder.lookAhead(lookAheadCount) === KotlinSyntaxElementTypes.KDOC_TAG_NAME) {
                return true
            }
        }
        return false
    }
}