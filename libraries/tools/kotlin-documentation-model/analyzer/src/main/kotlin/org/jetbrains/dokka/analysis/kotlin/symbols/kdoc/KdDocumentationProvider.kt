/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import com.intellij.lang.ASTNode
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.PsiElement
import com.intellij.psi.TokenType
import org.jetbrains.dokka.analysis.java.SyntheticElementDocumentationProvider
import org.jetbrains.dokka.analysis.java.doccomment.DocCommentFinder
import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.kdoc.findKDoc as findKDocInKaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.containingSymbol
import org.jetbrains.kotlin.documentation.KdDocTag
import org.jetbrains.kotlin.documentation.KdDocNode
import org.jetbrains.kotlin.documentation.KdDocumentation
import org.jetbrains.kotlin.documentation.KdDocumentationLink
import org.jetbrains.kotlin.documentation.KdRawMarkdown
import org.jetbrains.kotlin.kdoc.lexer.KDocTokens
import org.jetbrains.kotlin.kdoc.parser.KDocElementTypes
import org.jetbrains.kotlin.kdoc.psi.impl.KDocLink
import org.jetbrains.kotlin.kdoc.psi.impl.KDocSection
import org.jetbrains.kotlin.kdoc.psi.impl.KDocTag
import org.jetbrains.kotlin.kdoc.psi.impl.KDocTag.Companion.indentationWhiteSpaces
import org.jetbrains.kotlin.psi.KtNonPublicApi

/**
 * Builds the KDM [KdDocumentation] of a symbol from the KDoc resolved by the Analysis API
 * ([KaKDocProvider.findKDoc][org.jetbrains.kotlin.analysis.api.components.KaKDocProvider.findKDoc]),
 * including KDoc inherited from overridden or expect declarations.
 *
 * The documentation is represented in the flat "raw text + semantic links" form: the description and
 * the block tag contents are kept as raw Markdown ([KdRawMarkdown]) as written in the source, with
 * only KDoc links extracted as structured [KdDocumentationLink] nodes. Markdown and HTML parsing of
 * the raw text runs is left to the consumer.
 */
/**
 * Builds the KDM [KdDocumentation] of a symbol, mirroring the origin dispatch of the translator's
 * `getDocumentation` (which produces the parsed Dokka documentation in parallel):
 *
 * - `SOURCE_MEMBER_GENERATED` in a Java context: the built-in JavaDoc templates of the synthetic
 *   enum methods (`values`/`valueOf`);
 * - `SOURCE_MEMBER_GENERATED` otherwise: the built-in KDoc templates of the generated enum members
 *   (`values`/`valueOf`/`entries`), or, for a generated constructor, the KDoc resolved by the
 *   Analysis API;
 * - `JAVA_SOURCE`: the raw JavaDoc comment of the declaration (see
 *   [getKdJavaDocDocumentationFrom]), falling back to the KDoc resolved by the Analysis API
 *   (including KDoc inherited from an overridden Kotlin declaration);
 * - `JAVA_LIBRARY`: no raw documentation; JavaDoc of compiled Java code is not extracted;
 * - everything else: the KDoc resolved by the Analysis API (including KDoc inherited from
 *   overridden or expect declarations), falling back to the JavaDoc inherited from an overridden
 *   Java declaration.
 *
 * @param docCommentFinder mirrors the availability of Java analysis: JavaDoc is only considered
 *   when it is non-null (i.e., on the JVM platform).
 */
context(_: KaSession)
internal fun getKdDocumentationFrom(
    symbol: KaSymbol,
    docCommentFinder: DocCommentFinder?,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdDocumentation? = when (symbol.origin) {
    KaSymbolOrigin.SOURCE_MEMBER_GENERATED -> {
        val containingOrigin = symbol.containingSymbol?.origin
        if (containingOrigin == KaSymbolOrigin.JAVA_SOURCE || containingOrigin == KaSymbolOrigin.JAVA_LIBRARY) {
            getKdJavaDocDocumentationFrom(symbol, docCommentFinder, syntheticJavaDocProvider)
        } else {
            // the raw Markdown text of the built-in KDoc template, e.g. of enum `values`
            getGeneratedKDocRawTextFrom(symbol)?.let { KdDocumentation(content = listOf(KdRawMarkdown(it))) }
                ?: if (symbol is KaConstructorSymbol) getKdKDocDocumentationFrom(symbol) else null
        }
    }
    KaSymbolOrigin.JAVA_SOURCE ->
        getKdJavaDocDocumentationFrom(symbol, docCommentFinder, syntheticJavaDocProvider)
            ?: getKdKDocDocumentationFrom(symbol)
    KaSymbolOrigin.JAVA_LIBRARY -> null
    else ->
        getKdKDocDocumentationFrom(symbol)
            ?: getKdJavaDocDocumentationFrom(symbol, docCommentFinder, syntheticJavaDocProvider)
}

/** Builds the JavaDoc documentation only when the comment finder is available. */
context(_: KaSession)
private fun getKdJavaDocDocumentationFrom(
    symbol: KaSymbol,
    docCommentFinder: DocCommentFinder?,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdDocumentation? =
    if (docCommentFinder != null) {
        getKdJavaDocDocumentationFrom(symbol, docCommentFinder, syntheticJavaDocProvider)
    } else null

/** The KDM documentation built from the KDoc resolved for the symbol by the Analysis API. */
@OptIn(KaNonPublicApi::class, KtNonPublicApi::class)
context(_: KaSession)
private fun getKdKDocDocumentationFrom(symbol: KaSymbol): KdDocumentation? {
    val kdoc = (symbol as? KaDeclarationSymbol)?.findKDocInKaSession() ?: return null
    val primaryTag = kdoc.primaryTag

    // the tag whose content is already the primary content, e.g. the `@constructor` tag of a
    // primary constructor's primary section; it must not be duplicated as a block tag
    val primaryContentTag = (primaryTag as? KDocSection)?.firstChild as? KDocTag

    // `@param` and most other tags do not start their own PSI section (only `@constructor` and
    // `@property` do, see [KDocKnownTag.isSectionStart]), so block tags are gathered from the tag
    // tree instead of using [KDocCommentDescriptor.additionalSections] alone
    val blockTags = LinkedHashSet<KDocTag>()
    (listOf(primaryTag) + kdoc.additionalSections).forEach { it.collectKDocTagsInto(blockTags) }

    return KdDocumentation(
        content = primaryTag.buildKdDocContent(),
        tags = blockTags.filterNot { it === primaryContentTag }.mapNotNull { it.toKdDocTag() },
    )
}

/**
 * Collects the KDoc block tags ([KDOC_TAG][org.jetbrains.kotlin.kdoc.parser.KDocElementTypes.KDOC_TAG]
 * elements) from this element's subtree, treating [KDocSection]s as transparent wrappers.
 */
private fun PsiElement.collectKDocTagsInto(into: MutableSet<KDocTag>) {
    children.forEach { child ->
        when (child) {
            is KDocSection -> child.collectKDocTagsInto(into)
            is KDocTag -> into.add(child)
            else -> {} // content tokens
        }
    }
}

/**
 * Maps a KDoc block tag (e.g. the `@param x ...` tag) to a KDM block tag.
 */
context(_: KaSession)
private fun KDocTag.toKdDocTag(): KdDocTag? {
    val name = name ?: return null
    val subjectLink = getSubjectLink()
    return KdDocTag(
        name = name,
        subject = subjectLink?.getLinkText(),
        link = subjectLink?.resolveKDocLinkToKdElementId(),
        content = buildKdDocContent(),
    )
}

/**
 * Builds the flat content of a KDoc tag: raw Markdown text runs interleaved with KDoc links.
 *
 * Mirrors [KDocTag.getContent] (same whitespace, leading-asterisk and indented-code-block
 * handling, which is non-public there), extended to emit a [KdDocumentationLink] node for each
 * [KDocLink] instead of inlining its text.
 */
context(_: KaSession)
private fun KDocTag.buildKdDocContent(): List<KdDocNode> {
    if (this is KDocSection) {
        // a named section's tokens live in its single inner KDocTag, see [KDocSection.getContent];
        // the default section's tokens are its own children
        (firstChild as? KDocTag)?.let { return it.buildKdDocContent() }
    }

    val nodes = mutableListOf<KdDocNode>()
    val text = StringBuilder()
    val codeBlockText = StringBuilder()
    var target: StringBuilder = text
    var contentStarted = false
    var afterAsterisk = false
    var indentedCodeBlock = false

    fun flushTextNode() {
        if (text.isNotEmpty()) {
            nodes += KdRawMarkdown(text.toString())
            text.setLength(0)
        }
    }

    fun flushCodeBlock() {
        if (target === codeBlockText) {
            text.append(trimCommonIndent(codeBlockText, indentedCodeBlock))
            codeBlockText.setLength(0)
            target = text
        }
    }

    val children = node.getChildren(null)
        .dropWhile { it.elementType == KDocTokens.TAG_NAME }
        .dropWhile { it.elementType == TokenType.WHITE_SPACE }
        .let { if (hasSubjectLink(it)) it.drop(1) else it }

    for (child in children) {
        val type = child.elementType
        val childText = child.text
        val isTextIndented = childText.isIndented()

        if (type == KDocTokens.CODE_BLOCK_TEXT) {
            indentedCodeBlock = (target !== codeBlockText || indentedCodeBlock) && isTextIndented
            target = codeBlockText
        } else if (KDocTokens.CONTENT_TOKENS.contains(type)) {
            flushCodeBlock()
            indentedCodeBlock = false
        }

        if (type == KDocTokens.MARKDOWN_LINK) {
            flushTextNode()
            (child.psi as? KDocLink)?.let { link ->
                nodes += KdDocumentationLink(
                    address = link.resolveKDocLinkToKdElementId(),
                    children = listOf(KdRawMarkdown(link.getLinkText())),
                )
            }
            contentStarted = true
            continue
        }

        if (KDocTokens.CONTENT_TOKENS.contains(type)) {
            val trimLeadingSpaces = (!contentStarted || afterAsterisk) && !(target === codeBlockText || isTextIndented)
            target.append(if (trimLeadingSpaces) childText.trimStart() else childText)
            contentStarted = true
            afterAsterisk = false
        }
        if (type == KDocTokens.LEADING_ASTERISK) {
            afterAsterisk = true
        }
        if (type == TokenType.WHITE_SPACE && contentStarted) {
            target.append("\n".repeat(StringUtil.countNewLines(childText)))
        }
        if (type == KDocElementTypes.KDOC_TAG) {
            break
        }
    }

    flushCodeBlock()
    flushTextNode()
    return nodes
}

/** copy-paste from the private [KDocTag.hasSubject] */
private fun KDocTag.hasSubjectLink(children: List<ASTNode>): Boolean =
    knownTag?.isReferenceRequired == true && children.firstOrNull()?.elementType == KDocTokens.MARKDOWN_LINK

/** four spaces */
private const val KDOC_INDENTATION = "    "

private fun String.isIndented(): Boolean = startsWith(KDOC_INDENTATION) || startsWith("\t")

/** copy-paste from the private [KDocTag.trimCommonIndent] */
private fun trimCommonIndent(builder: StringBuilder, prepend4WhiteSpaces: Boolean = false): String {
    val lines = builder.lines()
    val minIndent = lines.filter { it.isNotBlank() }.minOfOrNull { it.calcIndent() } ?: 0

    val processedLines = lines.map { line ->
        if (line.isNotBlank()) {
            line.drop(minIndent).let { if (prepend4WhiteSpaces) it.prependIndent(indentationWhiteSpaces) else it }
        } else {
            ""
        }
    }
    return processedLines.joinToString("\n")
}

private fun String.calcIndent() = indexOfFirst { !it.isWhitespace() }
