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
 *
 * Polymorphic (de)serialization uses the shared `kind` discriminator, see [KdJson].
 */
@Serializable
sealed class KdDocumentationElement {
    /**
     * A plain, verbatim text run.
     *
     * Unlike [Markdown] and [Html], the content is not interpreted as document markup. It is used, for example, for
     * the body of JavaDoc inline tags such as `{@code ...}` and `{@literal ...}`.
     */
    @Serializable
    @SerialName("text")
    class Text(val content: String) : KdDocumentationElement()

    /**
     * A raw Markdown text run.
     *
     * The content is preserved as written in the source comment and may contain embedded HTML blocks. Parsing the
     * Markdown, including embedded HTML, is the responsibility of the consumer.
     */
    @Serializable
    @SerialName("markdown")
    class Markdown(val content: String) : KdDocumentationElement()

    /**
     * A raw HTML text run.
     *
     * The content is preserved as written in a plain JavaDoc comment. Parsing the HTML is the responsibility of the
     * consumer.
     */
    @Serializable
    @SerialName("html")
    class Html(val content: String) : KdDocumentationElement()

    /**
     * A KDoc or JavaDoc tag, such as `@param`, `@return`, `{@code ...}`, or a custom tag.
     *
     * @property name the tag name without its `@` or `{@...}` syntax.
     * @property subject the target of the API element or one of its parts the tag is about, or `null` when the
     *   tag has no subject. Unresolved subjects are represented by `Link.Target.Unresolved`.
     * @property content the structured body of the tag.
     */
    @Serializable
    @SerialName("tag")
    class Tag(
        val name: String,
        val subject: Link.Target?,
        val content: List<KdDocumentationElement> = emptyList(),
    ) : KdDocumentationElement()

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
    ) : KdDocumentationElement()

    /**
     * A semantic link to an API declaration or to one of its parts.
     *
     * @property target the API-model target of the link.
     * @property label the visible label of the link, represented as documentation content.
     */
    @Serializable
    @SerialName("link")
    class Link(
        val target: Target,
        val label: List<KdDocumentationElement> = emptyList(),
    ) : KdDocumentationElement() {

        /** The target of a documentation link: a declaration or one of its parts, or the original unresolved link. */
        @Serializable
        sealed class Target {
            /**
             * A whole API element.
             *
             * This is a complete [KdElement], such as a declaration or package, as opposed to one of the
             * other [Target] variants that identify a part of the declaration whose documentation contains the link.
             *
             * @property elementId the opaque ID of the linked element, resolved in the context of the containing
             *   [KdFragment] or [KdBundle].
             */
            @Serializable
            @SerialName("element")
            data class Element(val elementId: KdElementId) : Target()

            /** The extension receiver of the declaration whose documentation contains the link. */
            @Serializable
            @SerialName("receiver")
            data object Receiver : Target()

            /**
             * A value parameter of the declaration whose documentation contains the link.
             *
             * @property index the zero-based index of the parameter in the declaration value-parameter list.
             */
            @Serializable
            @SerialName("valueParameter")
            data class ValueParameter(val index: Int) : Target()

            /**
             * A context parameter of the declaration whose documentation contains the link.
             *
             * @property index the zero-based index of the parameter in the declaration context-parameter list.
             */
            @Serializable
            @SerialName("contextParameter")
            data class ContextParameter(val index: Int) : Target()

            /**
             * A type parameter of an API element.
             *
             * @property index the zero-based index of the parameter in the element type-parameter list.
             * @property containerElementId the element declaring the type parameter.
             */
            @Serializable
            @SerialName("typeParameter")
            data class TypeParameter(
                val index: Int,
                val containerElementId: KdElementId,
            ) : Target()

            /**
             * A link or tag subject that could not be resolved.
             *
             * @property link the original link text.
             */
            @Serializable
            @SerialName("unresolved")
            data class Unresolved(val link: String) : Target()
        }
    }
}
