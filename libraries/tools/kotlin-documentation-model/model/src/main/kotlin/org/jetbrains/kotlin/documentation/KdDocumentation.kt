/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The parsed documentation (KDoc or Javadoc) of a declaration or parameter.
 *
 * The main body of the comment is preserved as written in the source: [KdRawMarkdown] (KDoc and
 * Markdown JavaDoc, including any embedded HTML) or [KdRawHtml] (plain JavaDoc). Only semantically
 * meaningful constructs - links to declarations, KDoc/JavaDoc block tags and JavaDoc inline tags -
 * are extracted as structured [KdDocNode]s interleaved with the raw text runs, so consumers can
 * resolve links and tags without parsing the rest of the comment. Markdown and HTML parsing of the
 * raw runs is left to the consumer.
 *
 * Block tags (`@param`, `@return`, `@throws`, ...) are stored in [tags]; [content] holds the
 * tag-free main description as a flat list of nodes.
 */
@Serializable
class KdDocumentation(
    val content: List<KdDocNode> = emptyList(),
    val tags: List<KdDocTag> = emptyList(),
) {
    companion object {
        /** The documentation of a declaration without any KDoc/Javadoc comment. */
        val EMPTY: KdDocumentation = KdDocumentation()
    }
}

/**
 * One node of a documentation body: a run of raw Markdown/HTML text, or a semantically meaningful
 * inline construct (a link to a declaration, a JavaDoc inline tag, ...).
 *
 * Polymorphic (de)serialization of [KdDocNode] uses a `kind` discriminator, see [KdJson].
 */
@Serializable
sealed interface KdDocNode

/** A run of raw Markdown text, as written in the source. May also contain embedded HTML blocks. */
@Serializable
@SerialName("rawMarkdown")
class KdRawMarkdown(val content: String) : KdDocNode

/** A run of raw HTML text, as written in a plain (non-Markdown) JavaDoc comment. */
@Serializable
@SerialName("rawHtml")
class KdRawHtml(val content: String) : KdDocNode

/**
 * A link to a declaration: a KDoc Markdown link (`[Foo]`, `[label][Foo]`) or a JavaDoc
 * `{@link}`/`{@linkplain}` inline tag. [address] is `null` when the link target could not be
 * resolved.
 *
 * [address] always points to a declaration; [target] tells which part of it the link refers to,
 * e.g. `[value]` in a function KDoc points to the function with [KdDocLinkTarget.ValueParameter].
 */
@Serializable
@SerialName("documentationLink")
class KdDocumentationLink(
    val address: KdElementId?,
    val target: KdDocLinkTarget = KdDocLinkTarget.Declaration,
    val children: List<KdDocNode> = emptyList(),
) : KdDocNode

/**
 * A JavaDoc `{@code text}` inline tag: the content should be rendered verbatim, without
 * interpreting Markdown or HTML in it.
 */
@Serializable
@SerialName("inlineCode")
class KdInlineCode(
    val children: List<KdDocNode> = emptyList(),
    val params: Map<String, String> = emptyMap(),
) : KdDocNode

/**
 * A JavaDoc `{@inheritDoc}` inline tag: the documentation should be copied from the overridden
 * declaration. [address] points to that declaration, or is `null` when it could not be resolved.
 */
@Serializable
@SerialName("inheritDoc")
class KdInheritDoc(
    val address: KdElementId?,
) : KdDocNode

/**
 * A JavaDoc inline tag without dedicated representation in the model (`{@docRoot}`,
 * `{@index}`, `{@literal}`, `{@return}`, `{@summary}`, `{@systemProperty}`, `{@value}`, ...).
 */
@Serializable
@SerialName("unknownInlineJavaDocTag")
class KdUnknownInlineJavaDocTag(
    val name: String,
    val content: String,
) : KdDocNode

/**
 * A JavaDoc `{@snippet ...}` inline tag (JEP 413). The [body] is kept as plain text, without
 * interpreting its markup tags; they are extracted into [markupTags].
 */
@Serializable
@SerialName("snippet")
class KdSnippet(
    val attributes: Map<String, String> = emptyMap(),
    val body: String,
    val markupTags: List<KdSnippetMarkupTag> = emptyList(),
) : KdDocNode

/** A markup tag (`@highlight`, `@replace`, `@link`, ...) appearing inside a [KdSnippet] body. */
@Serializable
class KdSnippetMarkupTag(
    val name: String,
    val attributes: Map<String, String> = emptyMap(),
    val body: String,
)

/**
 * A KDoc or JavaDoc block tag (`@param`, `@return`, `@throws`, `@see`, ...), with the tag content
 * represented the same flat way as [KdDocumentation.content].
 *
 * @param name the tag name without the leading `@` (e.g. `"param"`).
 * @param subject the tag's first-word subject, if it has one: the parameter name for `@param`,
 *   the exception class name for `@throws`, the property name for `@property`, etc.
 * @param link the resolved declaration the tag points to (`@param`, `@throws`, `@see`, ...),
 *   or `null` if there is none or it could not be resolved.
 * @param linkTarget the part of the [link] declaration the tag refers to, e.g. a value parameter for `@param`.
 * @param content the tag's description as a flat list of raw text runs and inline nodes.
 */
@Serializable
class KdDocTag(
    val name: String,
    val subject: String? = null,
    val link: KdElementId? = null,
    val linkTarget: KdDocLinkTarget = KdDocLinkTarget.Declaration,
    val content: List<KdDocNode> = emptyList(),
)

/**
 * The part of a linked declaration a documentation link refers to: the declaration itself, or
 * its extension receiver, or one of its parameters, identified by its index.
 */
@Serializable
sealed interface KdDocLinkTarget {
    /** The linked declaration itself. */
    @Serializable
    @SerialName("declaration")
    data object Declaration : KdDocLinkTarget

    /** The extension receiver of the linked callable, e.g. for a `@receiver` tag. */
    @Serializable
    @SerialName("receiver")
    data object Receiver : KdDocLinkTarget

    /** The value parameter at [index] of the linked callable or primary constructor. */
    @Serializable
    @SerialName("valueParameter")
    data class ValueParameter(val index: Int) : KdDocLinkTarget

    /** The context parameter at [index] of the linked callable. */
    @Serializable
    @SerialName("contextParameter")
    data class ContextParameter(val index: Int) : KdDocLinkTarget

    /** The type parameter at [index] of the linked declaration. */
    @Serializable
    @SerialName("typeParameter")
    data class TypeParameter(val index: Int) : KdDocLinkTarget
}
