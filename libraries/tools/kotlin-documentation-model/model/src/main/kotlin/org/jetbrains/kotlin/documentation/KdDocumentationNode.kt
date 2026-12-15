/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One node of parsed KDoc or JavaDoc content.
 *
 * Documentation is represented as a tree of these nodes rather than as a fully parsed Markdown or HTML AST:
 * ordinary text is preserved in the markup language used by the source comment, and only constructs with API-model
 * semantics - links, tags, and samples - are represented structurally.
 */
@Serializable
sealed class KdDocumentationNode {
    /**
     * A fragment of verbatim plain text.
     *
     * Unlike [Markdown] and [Html], the content is not interpreted as document markup. It is used, for example, for
     * the body of JavaDoc inline tags such as `{@code ...}` and `{@literal ...}`.
     */
    @Serializable
    @SerialName("text")
    class Text(val content: String) : KdDocumentationNode()

    /**
     * A fragment of raw Markdown.
     *
     * The content is preserved as written in the source comment and may contain embedded HTML blocks.
     */
    @Serializable
    @SerialName("markdown")
    class Markdown(val content: String) : KdDocumentationNode()

    /**
     * A fragment of raw HTML.
     *
     * The content is preserved as written in a plain JavaDoc comment.
     */
    @Serializable
    @SerialName("html")
    class Html(val content: String) : KdDocumentationNode()

    /**
     * A KDoc or JavaDoc tag, such as `@param`, `@return`, `{@code ...}`, or a custom tag.
     *
     * @property name the tag name without its `@` or `{@...}` syntax.
     * @property subject the opaque ID of the API element the tag is about (e.g. the exception of `@throws`),
     * or `null` when the tag does not take a subject
     *   (e.g. `@return` or `@see "string"`).
     * @property content the structured body of the tag.
     */
    @Serializable
    @SerialName("tag")
    class Tag(
        val name: String,
        val subject: KdElementId?,
        val content: List<KdDocumentationNode> = emptyList(),
    ) : KdDocumentationNode()

    /**
     * A source-code sample.
     *
     * This representation is temporary and will be replaced by a richer source-fragment model in
     * [KT-92387](https://youtrack.jetbrains.com/issue/KT-92387).
     *
     * @property language the language of the sample, or an empty string when the source comment does not specify one.
     * @property text the source text of the sample.
     */
    @Serializable
    @SerialName("sample")
    class Sample(
        val language: String,
        val text: String,
    ) : KdDocumentationNode()

    /**
     * A semantic link to an API declaration or to one of its parts.
     *
     * @property target the API-model target of the link.
     * @property label the visible label of the link, represented as documentation content.
     */
    @Serializable
    @SerialName("link")
    class Link(
        val target: KdDocumentationLinkTarget,
        val label: List<KdDocumentationNode> = emptyList(),
    ) : KdDocumentationNode()
}
