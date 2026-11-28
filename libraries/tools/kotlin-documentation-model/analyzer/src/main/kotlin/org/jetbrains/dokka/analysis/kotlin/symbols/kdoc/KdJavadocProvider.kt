/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import com.intellij.codeInsight.javadoc.JavaDocUtil
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.JavaDocTokenType
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.PsiParameter
import com.intellij.psi.PsiParameterList
import com.intellij.psi.PsiTypeParameter
import com.intellij.psi.PsiTypeParameterList
import com.intellij.psi.impl.source.javadoc.PsiDocParamRef
import com.intellij.psi.javadoc.PsiDocComment
import com.intellij.psi.javadoc.PsiDocTag
import com.intellij.psi.javadoc.PsiDocToken
import com.intellij.psi.javadoc.PsiInlineDocTag
import com.intellij.psi.javadoc.PsiMarkdownReferenceLink
import com.intellij.psi.javadoc.PsiSnippetDocTag
import org.jetbrains.dokka.analysis.java.parsers.doctag.clearSnippetMarkupSpec
import org.jetbrains.dokka.analysis.java.parsers.doctag.findSnippetMarkupSpec
import org.jetbrains.dokka.analysis.java.parsers.doctag.parseSnippetMarkupTag
import org.jetbrains.dokka.analysis.java.parsers.doctag.readSnippetBodyLines
import org.jetbrains.dokka.analysis.java.parsers.doctag.splitSnippetMarkupTags
import org.jetbrains.dokka.analysis.java.doccomment.DocCommentFinder
import org.jetbrains.dokka.analysis.java.doccomment.JavaDocComment
import org.jetbrains.dokka.analysis.java.util.from
import org.jetbrains.dokka.analysis.java.util.referenceElement
import org.jetbrains.dokka.analysis.java.util.referenceElementOrSelf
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
import org.jetbrains.kotlin.documentation.KdRawMarkdown
import org.jetbrains.kotlin.documentation.KdSnippet
import org.jetbrains.kotlin.documentation.KdSnippetMarkupTag
import org.jetbrains.kotlin.documentation.KdUnknownInlineJavaDocTag
import org.jetbrains.kotlin.documentation.analyzer.internal.toKdElementId

/**
 * Builds the KDM [KdDocumentation] of a symbol from its JavaDoc, in the flat "raw text + semantic
 * tags" form: the description and the block tag contents are kept as raw HTML ([KdRawHtml]) for
 * plain JavaDoc comments and as raw Markdown ([KdRawMarkdown]) for Markdown JavaDoc comments, with
 * only JavaDoc inline tags and Markdown reference links extracted as structured nodes.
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
        val element = symbol.psi as? PsiNamedElement ?: return null
        return findPsiDocComment(element, docCommentFinder)?.toKdDocumentation(element)
    } else if (symbol.origin == KaSymbolOrigin.SOURCE && symbol is KaCallableSymbol) {
        // a Kotlin declaration may inherit the documentation from an overridden Java declaration
        val allOverriddenSymbolsWithIntersection = symbol.intersectionOverriddenSymbols.asSequence() + symbol.allOverriddenSymbols
        allOverriddenSymbolsWithIntersection.forEach { overrider ->
            if (overrider.origin == KaSymbolOrigin.JAVA_SOURCE) {
                val element = overrider.psi as? PsiNamedElement ?: return null
                return findPsiDocComment(element, docCommentFinder)?.toKdDocumentation(element)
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
    (docCommentFinder.findClosestToElement(element.docCommentOwner()) as? JavaDocComment)?.comment

/**
 * JavaDoc comments are attached to the owning method or class, not to type parameters.
 */
private fun PsiNamedElement.docCommentOwner(): PsiNamedElement =
    if (this is PsiTypeParameter && parent is PsiTypeParameterList) {
        parent.parent as? PsiNamedElement ?: this
    } else {
        this
    }

/**
 * The raw [KdDocumentation] of a JavaDoc comment: raw text runs interleaved with inline JavaDoc
 * tag nodes, and one [KdDocTag] per block tag. For a value or type parameter, only the content
 * of the matching `@param` tag is exposed.
 */
private fun PsiDocComment.toKdDocumentation(documentedElement: PsiNamedElement? = null): KdDocumentation? {
    val file = containingFile ?: return null
    // `DocCommentFinder` may follow a source method to a compiled super method, so even a
    // `JAVA_SOURCE` declaration can inherit a binary/decompiled JavaDoc comment
    // decompiled doc comments (e.g. inherited from JDK classes) lazily materialize their text
    // through the platform, which fails outside of a properly initialized project (and decompiling
    // is slow anyway); Dokka's own HTML pipeline handles them, but raw extraction cannot
    if (file.fileType.isBinary || file.name.endsWith(".class")) return null
    val isMarkdownComment = isMarkdownComment

    // JavaDoc documents parameters only through the matching `@param` block tag; unlike a method
    // or class, a parameter must not inherit the main description or other block tags.
    if (documentedElement is PsiParameter && documentedElement.parent is PsiParameterList) {
        return KdDocumentation(content = tags.paramTagContent(documentedElement.name, isMarkdownComment))
    }
    if (documentedElement is PsiTypeParameter && documentedElement.parent is PsiTypeParameterList) {
        val name = documentedElement.name ?: return null
        return KdDocumentation(
            content = tags.paramTagContent(
                name = name,
                isMarkdownComment = isMarkdownComment,
                stripAngleBrackets = true,
            )
        )
    }
    return KdDocumentation(
        content = descriptionElements.toList().toKdDocContent(isMarkdownComment),
        tags = tags.map { it.toKdDocTag(isMarkdownComment) },
    )
}

private fun Array<PsiDocTag>.paramTagContent(
    name: String,
    isMarkdownComment: Boolean,
    stripAngleBrackets: Boolean = false,
): List<KdDocNode> = asSequence()
    .filter { it.name == "param" }
    .filter { tag ->
        val subject = tag.dataElements.firstOrNull()?.kdSubjectText()
        val normalizedSubject = if (stripAngleBrackets) subject?.removeSurrounding("<", ">") else subject
        normalizedSubject == name
    }
    .flatMap { it.toKdDocTag(isMarkdownComment).content.asSequence() }
    .toList()

/**
 * Block tags whose first content element names a subject: the parameter name of `@param`, the
 * exception class of `@throws`, etc. (mirrors the reference-required JavaDoc tags).
 */
private val tagsWithSubject = setOf("param", "throws", "exception", "see", "property", "serialField")

private fun PsiDocTag.toKdDocTag(isMarkdownComment: Boolean): KdDocTag {
    // `dataElements` excludes whitespace, so the subject (e.g. the parameter name of @param) is clean
    val subject = if (name in tagsWithSubject) dataElements.firstOrNull()?.kdSubjectText() else null
    val contentElements = children
        .filterNot { it.node.elementType == JavaDocTokenType.DOC_TAG_NAME }
        .filterNot { subject != null && it == dataElements.firstOrNull() }
    return KdDocTag(
        name = name,
        subject = subject,
        link = resolveKdElementId(),
        content = contentElements.toKdDocContent(isMarkdownComment),
    )
}

private fun PsiDocTag.resolveKdElementId(): KdElementId? {
    val subjectElement = dataElements.firstOrNull()
    (subjectElement as? PsiMarkdownReferenceLink)?.let { return it.resolveKdElementId() }
    return ((subjectElement as? PsiDocParamRef)?.resolveToGetDri()
        ?: resolveToElement()
        ?: referenceElement()?.resolveToGetDri())?.let { DRI.from(it).toKdElementId() }
}

private fun PsiMarkdownReferenceLink.resolveKdElementId(): KdElementId? {
    val linkElement = linkElement ?: return null
    val reference = linkElement.text
    return (linkElement.referenceElementOrSelf()?.resolveToGetDri()
        ?: JavaDocUtil.findReferenceTarget(manager, reference, this)
        ?: if (isShortLink) JavaDocUtil.findReferenceTarget(manager, "#$reference", this) else null)
        ?.let { DRI.from(it).toKdElementId() }
}

private fun PsiElement.kdSubjectText(): String? = when (this) {
    is PsiMarkdownReferenceLink -> label?.text
    else -> text
}

private fun String.withoutMarkdownLinePrefixSpacing(): String =
    if (startsWith(" ")) drop(1) else this

/**
 * Builds the flat content of a JavaDoc description or tag: raw text runs interleaved with inline
 * JavaDoc tag nodes. Adjacent non-tag elements are merged into a single raw text run.
 *
 * Whitespace runs (including the ` * ` or `///` continuation-line prefixes of the comment) are
 * reduced to their line breaks, and leading whitespace before the content is dropped, mirroring the
 * raw text extraction of KDoc ([org.jetbrains.kotlin.kdoc.psi.impl.KDocTag.getContent]).
 */
private fun List<PsiElement>.toKdDocContent(isMarkdownComment: Boolean): List<KdDocNode> {
    val nodes = mutableListOf<KdDocNode>()
    val text = StringBuilder()
    var contentStarted = false
    var afterPrefix = false

    fun flushText(trimEnd: Boolean) {
        if (text.isNotEmpty()) {
            val rawText = if (trimEnd) text.toString().trimEnd(' ', '\t', '\n') else text.toString()
            if (rawText.isNotEmpty()) nodes += rawText.toKdRawText(isMarkdownComment)
            text.setLength(0)
        }
    }

    forEach { element ->
        when {
            element is PsiMarkdownReferenceLink -> {
                flushText(trimEnd = false)
                val label = element.label?.text ?: element.linkElement?.text.orEmpty()
                nodes += KdDocumentationLink(
                    address = element.resolveKdElementId(),
                    children = listOf(label.toKdRawText(isMarkdownComment)),
                )
                contentStarted = true
                afterPrefix = false
            }
            element is PsiInlineDocTag -> {
                flushText(trimEnd = false)
                nodes += element.toKdInlineDocNode(isMarkdownComment)
                contentStarted = true
                afterPrefix = false
            }
            element.text.isBlank() ||
                    element is PsiDocToken && element.tokenType == JavaDocTokenType.DOC_COMMENT_LEADING_ASTERISKS -> {
                // whitespace and the `*` or `///` continuation-line prefixes are reduced to line breaks;
                // a standalone prefix token is never comment content or list markup
                if (contentStarted) {
                    text.append("\n".repeat(StringUtil.countNewLines(element.text)))
                }
                if (isMarkdownComment && element.text.contains("\n")) {
                    afterPrefix = true
                }
                if (element is PsiDocToken && element.tokenType == JavaDocTokenType.DOC_COMMENT_LEADING_ASTERISKS) {
                    afterPrefix = true
                }
            }
            else -> {
                // the first data token of a line may carry the whitespace after the line prefix
                text.append(
                    if (!contentStarted || afterPrefix && isMarkdownComment) {
                        if (isMarkdownComment) element.text.withoutMarkdownLinePrefixSpacing() else element.text.trimStart()
                    } else {
                        element.text
                    }
                )
                afterPrefix = false
                contentStarted = true
            }
        }
    }
    flushText(trimEnd = true)
    return nodes
}

private fun PsiInlineDocTag.toKdInlineDocNode(isMarkdownComment: Boolean): KdDocNode {
    val data = dataElements.joinToString("") { it.text }
    return when (name) {
        "link", "linkplain" -> {
            // the first data element is the reference, e.g. `Foo#bar()`; the rest is the optional label
            val reference = dataElements.firstOrNull()?.text
            val label = dataElements.drop(1).joinToString("") { it.text }.ifBlank { reference }
            KdDocumentationLink(
                address = resolveKdElementId(),
                children = listOf(label.orEmpty().toKdRawText(isMarkdownComment)),
            )
        }
        "code" -> KdInlineCode(children = listOf(data.toKdRawText(isMarkdownComment)))
        "inheritDoc" -> KdInheritDoc(address = null) // TODO: resolve the address
        "snippet" -> (this as? PsiSnippetDocTag)?.toKdSnippet()
            ?: KdUnknownInlineJavaDocTag(name = name, content = data)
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
