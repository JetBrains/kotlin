/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.java.parsers.doctag

import com.intellij.psi.JavaDocTokenType
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.javadoc.PsiDocToken
import com.intellij.psi.javadoc.PsiSnippetDocTagBody

/** The markup tags recognized inside a JavaDoc snippet body. */
private const val ALLOWED_TAGS = "start|end|highlight|replace|link"

/**
 * Matches a markup comment at the end of a snippet line.
 *
 * - group 1: the comment syntax (`//`, `#`, `rem`, `REM`, or `'`)
 * - group 2: the entire markup comment, including the tag and its attributes
 */

private val MARKUP_SPEC = Regex("""(//|#|rem|REM|')\s*(@(?:$ALLOWED_TAGS)(?:\s.+)?)$""")

/**
 * Matches the name of a single markup tag.
 *
 * - group 1: the tag name, without the leading `@`
 */
private val MARKUP_TAG = Regex("""@($ALLOWED_TAGS)\s*""")

/** Splits a markup comment before each markup tag. */
private val MARKUP_TAG_SPLIT = Regex("""(?=@(?:$ALLOWED_TAGS)\s)""")

/**
 * Matches one `name=value` attribute.
 *
 * - group 1: the attribute name
 * - group 2: the complete `=value` part
 * - group 3: the complete value part
 * - group 4: the value inside single quotes
 * - group 5: the value inside double quotes
 * - group 6: the unquoted value
 *
 * Only one of groups 4-6 is matched.
 */
private val ATTRIBUTE = Regex("""(\w+)\s*(=\s*('([^']*)'|"([^"]*)"|(\S*)))?\s*""")

/**
 * The parsed form of one markup tag inside a snippet body.
 *
 * @property name the markup tag name, without the leading `@`
 * @property attributes the tag attributes; a `null` value means the attribute is present but has no value
 */
internal data class ParsedSnippetMarkupTag(
    val name: String,
    val attributes: Map<String, String?>,
)

/** Returns the markup comment of [this] snippet line, or `null` if the line has no markup. */
internal fun String.findSnippetMarkupSpec(): String? =
    MARKUP_SPEC.find(this)?.groupValues?.get(2)

/** Removes the markup comment from [this] snippet line and restores the trailing newline. */
internal fun String.clearSnippetMarkupSpec(): String =
    replace(MARKUP_SPEC, "").trimEnd() + "\n"

/** Splits a markup comment into its individual markup tags. */
internal fun String.splitSnippetMarkupTags(): List<String> =
    split(MARKUP_TAG_SPLIT).filter { it.isNotBlank() }

/**
 * Parses a single markup tag into its name and attributes.
 *
 * Attribute values are `null` when the attribute is present but has no value.
 */
internal fun String.parseSnippetMarkupTag(): ParsedSnippetMarkupTag? {
    val markupTagName = MARKUP_TAG.find(this)?.groupValues?.get(1) ?: return null

    val attributes = ATTRIBUTE.findAll(removePrefix("@$markupTagName").trimStart()).associate { match ->
        val attributeName = match.groupValues[1]
        val value = match.groupValues[4].takeIf { it.isNotBlank() }
            ?: match.groupValues[5].takeIf { it.isNotBlank() }
            ?: match.groupValues[6].takeIf { it.isNotBlank() }

        attributeName to value
    }

    return ParsedSnippetMarkupTag(markupTagName, attributes)
}

/**
 * Reads the body of [this] snippet tag as lines, each with its trailing newline.
 *
 * This preserves blank lines and line breaks while dropping the leading `*` prefixes of the
 * surrounding JavaDoc comment.
 */
// Copied from https://github.com/JetBrains/intellij-community/blob/4a0ea4a70a7d2c1a14318c3d88ca632bcbe27e2f/java/java-impl/src/com/intellij/codeInsight/javadoc/SnippetMarkup.java#L402
internal fun PsiSnippetDocTagBody.readSnippetBodyLines(): List<String> {
    val output = mutableListOf<String>()
    var first = true

    for (element in children) {
        when (element) {
            is PsiDocToken -> if (element.tokenType == JavaDocTokenType.DOC_COMMENT_DATA) {
                output.add(element.text)
            }

            is PsiWhiteSpace -> {
                val text = element.text

                if (text.contains("\n")) {
                    val index = output.lastIndex

                    if (index >= 0 && !output[index].endsWith("\n")) {
                        output[index] = output[index] + "\n"
                    } else if (first) {
                        first = false
                    } else {
                        output.add("\n")
                    }
                }
            }
        }
    }

    return output
}
