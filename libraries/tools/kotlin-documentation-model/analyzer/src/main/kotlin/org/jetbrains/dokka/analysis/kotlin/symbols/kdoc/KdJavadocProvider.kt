/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.JavaDocTokenType
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.impl.source.javadoc.PsiDocParamRef
import com.intellij.psi.javadoc.PsiDocComment
import com.intellij.psi.javadoc.PsiDocTag
import com.intellij.psi.javadoc.PsiDocToken
import com.intellij.psi.javadoc.PsiInlineDocTag
import org.jetbrains.dokka.analysis.java.doccomment.DocCommentFinder
import org.jetbrains.dokka.analysis.java.doccomment.JavaDocComment
import org.jetbrains.dokka.analysis.java.util.from
import org.jetbrains.dokka.analysis.java.util.referenceElement
import org.jetbrains.dokka.analysis.java.util.resolveToGetDri
import org.jetbrains.dokka.analysis.java.util.resolveToElement
import org.jetbrains.dokka.analysis.java.SyntheticElementDocumentationProvider
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedFunctionSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols
import org.jetbrains.kotlin.analysis.api.symbols.intersectionOverriddenSymbols
import org.jetbrains.dokka.links.DRI
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdDocNode
import org.jetbrains.kotlin.documentation.KdDocTag
import org.jetbrains.kotlin.documentation.KdDocumentation
import org.jetbrains.kotlin.documentation.KdDocumentationLink
import org.jetbrains.kotlin.documentation.KdInheritDoc
import org.jetbrains.kotlin.documentation.KdInlineCode
import org.jetbrains.kotlin.documentation.KdRawHtml
import org.jetbrains.kotlin.documentation.KdUnknownInlineJavaDocTag
import org.jetbrains.kotlin.documentation.analyzer.internal.toKdElementId

/**
 * Builds the KDM [KdDocumentation] of a symbol from its JavaDoc, in the flat "raw text + semantic
 * tags" form: the description and the block tag contents are kept as raw HTML ([KdRawHtml]), with
 * only inline JavaDoc tags (`{@link}`, `{@code}`, `{@inheritDoc}`, ...) extracted as structured nodes.
 *
 * Mirrors [getJavaDocDocumentationFrom][org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.getJavaDocDocumentationFrom]:
 * Java declarations are documented by their own (possibly inherited, see [DocCommentFinder])
 * JavaDoc comment, and Kotlin declarations may inherit the JavaDoc of an overridden Java declaration.
 */
context(_: KaSession)
internal fun getKdJavaDocDocumentationFrom(
    symbol: KaSymbol,
    docCommentFinder: DocCommentFinder,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdDocumentation? {
    if (symbol.origin == KaSymbolOrigin.JAVA_SOURCE) {
        return (symbol.psi as? PsiNamedElement)?.let { findPsiDocComment(it, docCommentFinder) }?.toKdDocumentation()
    } else if (symbol.origin == KaSymbolOrigin.SOURCE && symbol is KaCallableSymbol) {
        // a Kotlin declaration may inherit the documentation from an overridden Java declaration
        val allOverriddenSymbolsWithIntersection = symbol.intersectionOverriddenSymbols.asSequence() + symbol.allOverriddenSymbols
        allOverriddenSymbolsWithIntersection.forEach { overrider ->
            if (overrider.origin == KaSymbolOrigin.JAVA_SOURCE) {
                return (overrider.psi as? PsiNamedElement)?.let { findPsiDocComment(it, docCommentFinder) }?.toKdDocumentation()
            }
        }
    } else if (symbol is KaNamedFunctionSymbol && syntheticJavaDocProvider != null) {
        // synthetic enum methods of a Java enum are documented by built-in templates
        when {
            isEnumValuesMethod(symbol) -> return syntheticJavaDocProvider.getRawDocCommentForEnumValuesMethod()?.toKdDocumentation()
            isEnumValueOfMethod(symbol) -> return syntheticJavaDocProvider.getRawDocCommentForEnumValueOfMethod()?.toKdDocumentation()
        }
    }
    return null
}

private fun findPsiDocComment(element: PsiNamedElement, docCommentFinder: DocCommentFinder): PsiDocComment? =
    (docCommentFinder.findClosestToElement(element) as? JavaDocComment)?.comment

/**
 * The raw [KdDocumentation] of a JavaDoc comment: raw HTML description runs interleaved with
 * inline JavaDoc tag nodes, and one [KdDocTag] per block tag.
 */
private fun PsiDocComment.toKdDocumentation(): KdDocumentation? {
    val file = containingFile ?: return null
    // `DocCommentFinder` may follow a source method to a compiled super method, so even a
    // `JAVA_SOURCE` declaration can inherit a binary/decompiled JavaDoc comment
    // decompiled doc comments (e.g. inherited from JDK classes) lazily materialize their text
    // through the platform, which fails outside of a properly initialized project (and decompiling
    // is slow anyway); Dokka's own HTML pipeline handles them, but raw extraction cannot
    if (file.fileType.isBinary || file.name.endsWith(".class")) return null
    return KdDocumentation(
        content = descriptionElements.toList().toKdDocContent(),
        tags = tags.map { it.toKdDocTag() },
    )
}

/**
 * Block tags whose first content element names a subject: the parameter name of `@param`, the
 * exception class of `@throws`, etc. (mirrors the reference-required JavaDoc tags).
 */
private val tagsWithSubject = setOf("param", "throws", "exception", "see", "property", "serialField")

private fun PsiDocTag.toKdDocTag(): KdDocTag {
    // `dataElements` excludes whitespace, so the subject (e.g. the parameter name of @param) is clean
    val subject = if (name in tagsWithSubject) dataElements.firstOrNull()?.text else null
    val contentElements = children
        .filterNot { it.node.elementType == JavaDocTokenType.DOC_TAG_NAME }
        .filterNot { subject != null && it == dataElements.firstOrNull() }
    return KdDocTag(
        name = name,
        subject = subject,
        link = resolveKdElementId(),
        content = contentElements.toKdDocContent(),
    )
}

private fun PsiDocTag.resolveKdElementId(): KdElementId? =
    ((dataElements.firstOrNull() as? PsiDocParamRef)?.resolveToGetDri()
        ?: resolveToElement()
        ?: referenceElement()?.resolveToGetDri())?.let { DRI.from(it).toKdElementId() }

/**
 * Builds the flat content of a JavaDoc description or tag: raw HTML text runs interleaved with
 * inline JavaDoc tag nodes. Adjacent non-tag elements are merged into a single [KdRawHtml] run.
 *
 * Whitespace runs (including the ` * ` continuation-line prefixes of the comment) are reduced to
 * their line breaks, and leading whitespace before the content is dropped, mirroring the raw text
 * extraction of KDoc ([org.jetbrains.kotlin.kdoc.psi.impl.KDocTag.getContent]).
 */
private fun List<PsiElement>.toKdDocContent(): List<KdDocNode> {
    val nodes = mutableListOf<KdDocNode>()
    val text = StringBuilder()
    var contentStarted = false

    fun flushText(trimEnd: Boolean) {
        if (text.isNotEmpty()) {
            nodes += KdRawHtml(if (trimEnd) text.toString().trimEnd(' ', '\t', '\n') else text.toString())
            text.setLength(0)
        }
    }

    forEach { element ->
        when {
            element is PsiInlineDocTag -> {
                flushText(trimEnd = false)
                nodes += element.toKdInlineDocNode()
                contentStarted = true
            }
            element.text.isBlank() || element is PsiDocToken && element.text.all { it == '*' } -> {
                // whitespace and the `*` continuation-line prefixes are reduced to line breaks;
                // a standalone all-asterisk token is always a continuation prefix, never list markup
                if (contentStarted) {
                    text.append("\n".repeat(StringUtil.countNewLines(element.text)))
                }
            }
            else -> {
                // the first data token may carry the leading ` * ` of the first comment line
                text.append(if (contentStarted) element.text else element.text.trimStart())
                contentStarted = true
            }
        }
    }
    flushText(trimEnd = true)
    return nodes
}

private fun PsiInlineDocTag.toKdInlineDocNode(): KdDocNode {
    val data = dataElements.joinToString("") { it.text }
    return when (name) {
        "link", "linkplain" -> {
            // the first data element is the reference, e.g. `Foo#bar()`; the rest is the optional label
            val reference = dataElements.firstOrNull()?.text
            val label = dataElements.drop(1).joinToString("") { it.text }.ifBlank { reference }
            KdDocumentationLink(
                address = resolveKdElementId(),
                children = listOf(KdRawHtml(label.orEmpty())),
            )
        }
        "code" -> KdInlineCode(children = listOf(KdRawHtml(data)))
        "inheritDoc" -> KdInheritDoc(address = null) // TODO: resolve the address
        // TODO: a dedicated KdSnippet representation once markup tags are needed
        else -> KdUnknownInlineJavaDocTag(name = name, content = data)
    }
}

private fun String.toKdRawText(isMarkdownComment: Boolean): KdDocNode =
    if (isMarkdownComment) KdRawMarkdown(this) else KdRawHtml(this)

/**
 * Extracts the structured form of a JavaDoc `{@snippet ...}` inline tag: its attributes and
 * inline body are kept as written, and the markup tags found in the body are exposed separately.
 */
private fun PsiSnippetDocTag.toKdSnippet(): KdSnippet {
    val value = valueElement
    val attributes = value?.attributeList?.attributes.orEmpty()
        .associate { it.name to it.value?.value.orEmpty() }
    val bodyLines = value?.body?.readSnippetBodyLines()?.joinToString("")?.trimIndent()?.trim().orEmpty()
        .lines()
    return KdSnippet(
        attributes = attributes,
        body = bodyLines.withoutSnippetMarkupSpecs(),
        markupTags = bodyLines.parseSnippetMarkupTags(),
    )
}

// TODO: check snippet markup tags?
/**
 * Parses the semantic markup tags of a snippet body into their KDM representation.
 */
private fun List<String>.parseSnippetMarkupTags(): List<KdSnippetMarkupTag> =
    asSequence().flatMap { line ->
        val markupSpec = line.findSnippetMarkupSpec() ?: return@flatMap emptyList()
        markupSpec
            .splitSnippetMarkupTags()
            .mapNotNull { markupTag ->
                val (name, attributes) = markupTag.parseSnippetMarkupTag() ?: return@mapNotNull null
                KdSnippetMarkupTag(
                    name = name,
                    attributes = attributes.mapValues { it.value.orEmpty() },
                    body = line.clearSnippetMarkupSpec().trim(),
                )
            }
    }.toList()

/**
 * Removes markup comments from a snippet body, keeping only the code lines.
 */
private fun List<String>.withoutSnippetMarkupSpecs(): String =
    asSequence()
        .map { line -> line.clearSnippetMarkupSpec().trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
