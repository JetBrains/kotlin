/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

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
class KdRawMarkdown(val content: String) : KdDocNode

/** A run of raw HTML text, as written in a plain (non-Markdown) JavaDoc comment. */
@Serializable
class KdRawHtml(val content: String) : KdDocNode

/**
 * A link to a declaration: a KDoc Markdown link (`[Foo]`, `[label][Foo]`) or a JavaDoc
 * `{@link}`/`{@linkplain}` inline tag. [address] is `null` when the link target could not be
 * resolved.
 */
@Serializable
class KdDocumentationLink(
    val address: KdElementId?,
    val children: List<KdDocNode> = emptyList(),
) : KdDocNode

/**
 * A JavaDoc `{@code text}` inline tag: the content should be rendered verbatim, without
 * interpreting Markdown or HTML in it.
 */
@Serializable
class KdInlineCode(
    val children: List<KdDocNode> = emptyList(),
    val params: Map<String, String> = emptyMap(),
) : KdDocNode

/**
 * A JavaDoc `{@inheritDoc}` inline tag: the documentation should be copied from the overridden
 * declaration. [address] points to that declaration, or is `null` when it could not be resolved.
 */
@Serializable
class KdInheritDoc(
    val address: KdElementId?,
) : KdDocNode

/**
 * A JavaDoc inline tag without dedicated representation in the model (`{@docRoot}`,
 * `{@index}`, `{@literal}`, `{@return}`, `{@summary}`, `{@systemProperty}`, `{@value}`, ...).
 */
@Serializable
class KdUnknownInlineJavaDocTag(
    val name: String,
    val content: String,
) : KdDocNode

/**
 * A JavaDoc `{@snippet ...}` inline tag (JEP 413). The [body] is kept as plain text, without
 * interpreting its markup tags; they are extracted into [markupTags].
 */
@Serializable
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
 * @param content the tag's description as a flat list of raw text runs and inline nodes.
 */
@Serializable
class KdDocTag(
    val name: String,
    val subject: String? = null,
    val link: KdElementId? = null,
    val content: List<KdDocNode> = emptyList(),
)
