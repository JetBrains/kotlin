/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import com.intellij.codeInsight.javadoc.JavaDocUtil
import com.intellij.openapi.util.text.StringUtil
import com.intellij.psi.JavaDocTokenType
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.PsiDocCommentOwner
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiField
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.PsiParameter
import com.intellij.psi.PsiParameterList
import com.intellij.psi.PsiTypeParameter
import com.intellij.psi.PsiTypeParameterList
import com.intellij.psi.impl.source.javadoc.PsiDocParamRef
import com.intellij.psi.impl.source.tree.JavaDocElementType
import com.intellij.psi.javadoc.PsiDocComment
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.javadoc.PsiDocTag
import com.intellij.psi.javadoc.PsiDocToken
import com.intellij.psi.javadoc.PsiInlineDocTag
import com.intellij.psi.javadoc.PsiMarkdownCodeBlock
import com.intellij.psi.javadoc.PsiMarkdownReferenceLink
import com.intellij.psi.javadoc.PsiSnippetDocTag
import org.jetbrains.kotlin.psi.psiUtil.allChildren
import org.jetbrains.dokka.analysis.java.parsers.doctag.clearSnippetMarkupSpec
import org.jetbrains.dokka.analysis.java.parsers.doctag.readSnippetBodyLines
import org.jetbrains.dokka.analysis.java.util.from
import org.jetbrains.dokka.analysis.java.util.referenceElementOrSelf
import org.jetbrains.dokka.analysis.java.util.resolveToGetDri
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassKind
import org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.containingSymbol
import org.jetbrains.kotlin.analysis.api.symbols.directlyOverriddenSymbols
import org.jetbrains.dokka.links.DRI
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.documentation.KdDocumentationNode
import org.jetbrains.kotlin.documentation.KdDocumentationLinkTarget
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.analyzer.internal.toKdDocumentationLinkTarget
import java.util.IllegalFormatException
import java.util.Locale

/**
 * Builds the KDM documentation of a symbol from its JavaDoc. The description and block-tag contents
 * are kept as raw HTML for plain JavaDoc comments and as raw Markdown for Markdown JavaDoc
 * comments, with only JavaDoc inline tags and Markdown reference links extracted as structured
 * nodes.
 */
context(_: KaSession)
internal fun getKdJavaDocDocumentationFrom(symbol: KaDeclarationSymbol): KdParsedDocumentation? =
    /* Mirrors [getJavaDocDocumentationFrom][org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.getJavaDocDocumentationFrom]:
     * Java declarations are documented by their own JavaDoc comment or the one inherited from an
     * overridden Java declaration (see [findJavaDocComment]), and Kotlin declarations may inherit the
     * JavaDoc of an overridden Java declaration.
     */
    symbol.findJavaDocComment()?.toKdDocumentation(symbol.psi as? PsiNamedElement)

internal fun getKdPackageJavaDocDocumentationFrom(packageInfo: PsiJavaFile): KdParsedDocumentation? {
    return PsiTreeUtil.getChildOfType(packageInfo, PsiDocComment::class.java)
        ?.toKdDocumentation()
}

/**
 * The JavaDoc comment documenting a declaration: the own comment of a Java source declaration, or,
 * for a callable without one, the closest comment among the overridden Java source declarations
 * (see [findInheritedJavaDocComment]).
 *
 * Java value and type parameters are documented by the comment of their owning declaration.
 */
context(_: KaSession)
private fun KaDeclarationSymbol.findJavaDocComment(): PsiDocComment? {
    if (origin == KaSymbolOrigin.JAVA_SOURCE) {
        val element = psi ?: return null
        // Skip JavaDoc that comes from compiled classes (e.g. JDK): a `JAVA_SOURCE` symbol may still point
        // to a compiled declaration (like the hidden `java.lang.Enum.finalize` mapped into Kotlin enums).
        // Decompiling it is slow and gives no useful documentation.
        if (element.containingFile?.fileType?.isBinary == true) return null

        when (element) {
            is PsiParameter ->
                return (element.parent.parent as? PsiDocCommentOwner)?.docComment
            is PsiTypeParameter ->
                return (containingSymbol as? KaDeclarationSymbol)?.findJavaDocComment()
            else ->
                (element as? PsiDocCommentOwner)?.docComment?.let { return it }
        }
    }
    return (this as? KaCallableSymbol)?.findInheritedJavaDocComment()
}

/**
 * The closest JavaDoc comment among the source declarations directly or transitively overridden
 * by this one; compiled declarations are not visited. On conflicting comments, the one inherited
 * from a superclass wins over the ones inherited from interfaces.
 */
context(_: KaSession)
private fun KaCallableSymbol.findInheritedJavaDocComment(): PsiDocComment? =
    directlyOverriddenSymbols
        .filter { it.origin != KaSymbolOrigin.JAVA_LIBRARY && it.origin != KaSymbolOrigin.LIBRARY }
        .mapNotNull { overridden -> overridden.findJavaDocComment()?.let { overridden to it } }
        // Priority: a comment inherited from a superclass wins over the ones inherited from interfaces
        // (`false < true`); among comments of the same priority, the first overridden declaration wins.
        // See https://docs.oracle.com/en/java/javase/27/docs/specs/javadoc/doc-comment-spec.html#automatic-supertype-search
        .minByOrNull { (it.first.containingSymbol as? KaClassSymbol)?.classKind == KaClassKind.INTERFACE }
        ?.second

/**
 * The parsed documentation of a JavaDoc comment: raw text runs interleaved with inline JavaDoc tag
 * nodes, and one block tag per JavaDoc block tag. For a value or type parameter, only the content
 * of the matching `@param` tag is exposed.
 */
internal fun PsiDocComment.toKdDocumentation(documentedElement: PsiNamedElement? = null): KdParsedDocumentation? {
    // JavaDoc documents parameters only through the matching `@param` block tag; unlike a method
    // or class, a parameter must not inherit the main description or other block tags.
    if (documentedElement is PsiParameter && documentedElement.parent is PsiParameterList) {
        return KdParsedDocumentation(content = tags.paramTagContent(documentedElement.name, isMarkdownComment))
    }
    if (documentedElement is PsiTypeParameter && documentedElement.parent is PsiTypeParameterList) {
        val name = documentedElement.name ?: return null
        return KdParsedDocumentation(content = tags.paramTagContent("<$name>", isMarkdownComment))
    }
    return KdParsedDocumentation(
        content = descriptionElements.toList().toKdDocumentationContent(isMarkdownComment),
        tags = tags.filter { it.name != "param" }.map { it.toKdDocumentationTag(isMarkdownComment) },
    )
}

/**
 * The content of the `@param` tags whose subject is [subject]: a value-parameter name, or
 * a type-parameter name in angle brackets (`<T>`), as the JavaDoc spec requires.
 */
private fun Array<PsiDocTag>.paramTagContent(subject: String, isMarkdownComment: Boolean): List<KdDocumentationNode> =
    buildList {
        this@paramTagContent.forEach { tag ->
            if (tag.name == "param" && tag.kdSubjectElement()?.text == subject) {
                addAll(tag.toKdDocumentationContent(isMarkdownComment))
            }
        }
    }

/**
 * JavaDoc block tags whose first non-whitespace data element is a *subject*: the name or reference
 * the tag is about, as opposed to its free-text description. The subject is removed from the tag
 * content; [KdDocumentationNode.Tag.subject] contains its resolved target, or [UNRESOLVED_ELEMENT_ID]. A missing
 * subject fails, see [throwMissingDocumentationTagSubject].
 *
 * Per the [JavaDoc spec](https://docs.oracle.com/en/java/javase/27/docs/specs/javadoc/doc-comment-spec.html):
 * - `@param parameter-name description`: the value-parameter name.
 * - `@param <type-parameter-name> description`: the type-parameter name, including angle brackets.
 * - `@throws exception-name description`: the exception class name or type-variable reference.
 * - `@exception exception-name description`: same as `@throws`.
 * - `@see reference label`: the referenced program element. The `@see "string"` and
 *   `@see <a href=...>` forms have no reference or subject; their text is ordinary content.
 * - `@provides service-type description`: the service type a module provides.
 * - `@uses service-type description`: the service type a module uses.
 *
 * `@serialField field-name field-type field-description` is not listed: its first word names a
 * component of `serialPersistentFields`, not an API element, so KDM cannot resolve it to a
 * [KdDocumentationNode.Tag.subject]. Keeping the whole `field-name field-type field-description`
 * triple in the content avoids losing the serialized-field name.
 *
 * `@spec URL title` is not listed: its first word is a URL, not a name or reference.
 */
private val tagsWithSubject = setOf("param", "throws", "exception", "see", "provides", "uses")

/**
 * The first data element of a block tag that names the API element or parameter the tag is about.
 *
 * For `@see`, only a program-element reference is a subject. The `@see "string"` and
 * `@see <a href=...>` forms are plain text: they have no subject, so their content is kept intact.
 */
private fun PsiDocTag.kdSubjectElement(): PsiElement? =
    if (hasKdSubject()) dataElements.firstOrNull() else null

/**
 * Whether this block tag takes a subject: it is one of [tagsWithSubject] and, for `@see`,
 * not the plain-text `@see "string"` or `@see <a href=...>` form.
 */
private fun PsiDocTag.hasKdSubject(): Boolean {
    if (name !in tagsWithSubject) return false
    val firstDataElement = dataElements.firstOrNull() ?: return true

    // For all tags except `@see`, the first word is always the subject
    if (name != "see") return true
    // `@see` has a subject only in the reference form, not in `@see "string"` or `@see <a href=...>`
    return firstDataElement is PsiMarkdownReferenceLink || firstDataElement.isJavaDocReference()
}

private fun PsiElement?.isJavaDocReference(): Boolean =
    this?.node?.elementType == JavaDocElementType.DOC_REFERENCE_HOLDER ||
            this?.node?.elementType == JavaDocElementType.DOC_METHOD_OR_FIELD_REF

private fun PsiDocTag.toKdDocumentationTag(isMarkdownComment: Boolean): KdDocumentationNode.Tag {
    val subject = kdSubjectElement()?.let(::resolveKdSubjectElementId)
    // a tag that takes a subject but has none, e.g. a bare `@throws`
        ?: if (hasKdSubject()) throwMissingDocumentationTagSubject("@$name") else null
    return KdDocumentationNode.Tag(
        name = name,
        subject = subject,
        content = toKdDocumentationContent(isMarkdownComment),
    )
}

/** The content of this tag without its name and subject; the subject is not resolved. */
private fun PsiDocTag.toKdDocumentationContent(isMarkdownComment: Boolean): List<KdDocumentationNode> {
    val subjectElement = kdSubjectElement()
    return children
        .filterNot { it.node?.elementType == JavaDocTokenType.DOC_TAG_NAME }
        .filterNot { it == subjectElement }
        // `@serialField` keeps its whole `field-name field-type field-description` triple as content;
        // the PSI separates those parts, so their same-line separators must be preserved.
        .toKdDocumentationContent(isMarkdownComment, preserveSpacesBetweenDataElements = name == "serialField")
}

private fun resolveKdElement(subjectElement: PsiElement): PsiElement? {
    (subjectElement as? PsiMarkdownReferenceLink)?.let { return it.resolveKdElement() }
    return (subjectElement as? PsiDocParamRef)?.resolveToGetDri()
    // a member reference such as `Foo#bar` is checked first: its first child is only the `Foo` qualifier
        ?: subjectElement.takeIf { it.node.elementType == JavaDocElementType.DOC_METHOD_OR_FIELD_REF }?.resolveToGetDri()
        ?: subjectElement.firstChild?.referenceElementOrSelf()?.resolveToGetDri()
}

// TODO: do not use DRI
private fun resolveKdElementDri(subjectElement: PsiElement): DRI? =
    resolveKdElement(subjectElement)?.let { DRI.from(it) }

private fun resolveKdSubjectElementId(subjectElement: PsiElement): KdElementId {
    val linkText = subjectElement.kdUnresolvedLinkText()
    val target = resolveKdElementDri(subjectElement)?.toKdDocumentationLinkTarget()
        // TODO: KT-90413 KDM: Handling of unresolved references
        ?: UNRESOLVED_LINK_TARGET
    return target.toKdSubjectElementId(linkText)
}

private fun PsiElement.kdUnresolvedLinkText(): String =
    when (this) {
        is PsiMarkdownReferenceLink -> linkElement?.text
        else -> text
    }?.trim().orEmpty()

private fun PsiMarkdownReferenceLink.resolveKdElement(): PsiElement? {
    val linkElement = linkElement ?: return null
    val reference = linkElement.text
    return linkElement.referenceElementOrSelf()?.resolveToGetDri()
        ?: JavaDocUtil.findReferenceTarget(manager, reference, this)
        ?: if (isShortLink) JavaDocUtil.findReferenceTarget(manager, "#$reference", this) else null
}

// TODO: do not use DRI
private fun PsiInlineDocTag.resolveKdElementDri(): DRI? =
    resolveKdElementDri(dataElements.firstOrNull() ?: return null)

// TODO: do not use DRI
private fun PsiMarkdownReferenceLink.resolveKdLinkTarget(): KdDocumentationLinkTarget =
    resolveKdElementDri(this)?.toKdDocumentationLinkTarget()
        // TODO: KT-90413 KDM: Handling of unresolved references
        ?: UNRESOLVED_LINK_TARGET

// TODO: do not use DRI
private fun PsiInlineDocTag.resolveKdLinkTarget(): KdDocumentationLinkTarget =
    resolveKdElementDri()?.toKdDocumentationLinkTarget()
        // TODO: KT-90413 KDM: Handling of unresolved references
        ?: UNRESOLVED_LINK_TARGET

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
private fun List<PsiElement>.toKdDocumentationContent(
    isMarkdownComment: Boolean,
    preserveSpacesBetweenDataElements: Boolean = false,
): List<KdDocumentationNode> {
    val nodes = mutableListOf<KdDocumentationNode>()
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

    // the tokens of a fenced code block are processed like the rest of the comment
    flatMap { if (it is PsiMarkdownCodeBlock && !it.isInline) it.allChildren.toList() else listOf(it) }.forEach { element ->
        when {
            element is PsiMarkdownReferenceLink -> {
                flushText(trimEnd = false)
                val label = element.label?.text ?: element.linkElement?.text.orEmpty()
                val labelElements = listOf(label.toKdRawText(isMarkdownComment))
                val target = element.resolveKdLinkTarget()
                nodes += KdDocumentationNode.Link(
                    target = target,
                    label = labelElements,
                )
                contentStarted = true
                afterPrefix = false
            }
            element is PsiInlineDocTag -> {
                flushText(trimEnd = false)
                nodes += element.toKdDocumentationElement(isMarkdownComment)
                contentStarted = true
                afterPrefix = false
            }
            // spaces within a line of a fenced code block are code
            element.text.isBlank() && !element.text.contains("\n") && element.parent is PsiMarkdownCodeBlock -> {
                text.append(if (afterPrefix) element.text.withoutMarkdownLinePrefixSpacing() else element.text)
                afterPrefix = false
                contentStarted = true
            }
            element.text.isBlank() ||
                    element is PsiDocToken && element.tokenType == JavaDocTokenType.DOC_COMMENT_LEADING_ASTERISKS -> {
                // whitespace and the `*` or `///` continuation-line prefixes are reduced to line breaks;
                // a standalone prefix token is never comment content or list markup
                if (contentStarted) {
                    val newLines = StringUtil.countNewLines(element.text)
                    when {
                        newLines > 0 -> text.append("\n".repeat(newLines))
                        preserveSpacesBetweenDataElements -> text.append(" ")
                    }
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

/** The braces and the name of an inline tag, which are not part of its body. */
private val inlineTagDelimiterTypes = setOf(
    JavaDocTokenType.DOC_TAG_NAME,
    JavaDocTokenType.DOC_INLINE_TAG_START,
    JavaDocTokenType.DOC_INLINE_TAG_END,
)

/**
 * The body of this inline tag without its braces and name, with nested inline tags kept as nodes.
 * When [skipFirstDataElement] is set, the leading reference or term (e.g. of `{@link}`) is dropped too.
 */
private fun PsiInlineDocTag.inlineContent(
    isMarkdownComment: Boolean,
    skipFirstDataElement: Boolean = false,
): List<KdDocumentationNode> {
    val firstDataElement = if (skipFirstDataElement) dataElements.firstOrNull() else null
    return children
        .filterNot { it.node?.elementType in inlineTagDelimiterTypes }
        .filterNot { it == firstDataElement }
        .toKdDocumentationContent(isMarkdownComment, preserveSpacesBetweenDataElements = true)
}

private fun PsiInlineDocTag.toKdDocumentationElement(isMarkdownComment: Boolean): KdDocumentationNode {
    fun PsiInlineDocTag.toKdGeneralTag() =
        KdDocumentationNode.Tag(
            name = name,
            subject = null,
            content = listOf(KdDocumentationNode.Text(dataElements.joinToString("") { it.text })),
        )

    return when (name) {
        "link", "linkplain" -> {
            // the first data element is the reference, e.g. `Foo#bar()`; the rest is the optional label
            val reference = dataElements.firstOrNull()?.text
            // the label may contain nested inline tags, e.g. `{@link Foo the {@code Foo} class}`
            val labelElements = inlineContent(isMarkdownComment, skipFirstDataElement = true)
                .ifEmpty { listOf(reference.orEmpty().toKdRawText(isMarkdownComment)) }
            val target = resolveKdLinkTarget()
            KdDocumentationNode.Link(
                target = target,
                label = labelElements,
            )
        }
        // the body may contain nested inline tags, e.g. `{@summary A {@code Foo} summary.}`
        "return", "summary" -> KdDocumentationNode.Tag(name = name, subject = null, content = inlineContent(isMarkdownComment))
        "value" -> toKdValueTag()
        "inheritDoc" -> KdDocumentationNode.Tag(name = name, subject = null) // TODO: resolve the subject
        "snippet" -> (this as? PsiSnippetDocTag)?.toKdSample() ?: toKdGeneralTag()
        // tags with a literal body, e.g. `{@code}`, `{@literal}`, `{@systemProperty}`, as well as `{@docRoot}`, `{@index}`
        // (JavaDoc renders only its term and keeps the description as plain search-index text) and unknown tags
        else -> toKdGeneralTag()
    }
}

/**
 * Converts `{@value [format] [package.class#field]}`
 *
 * See the [JavaDoc spec](https://docs.oracle.com/en/java/javase/27/docs/specs/javadoc/doc-comment-spec.html#value).
 */
private fun PsiInlineDocTag.toKdValueTag(): KdDocumentationNode {
    val reference = valueElement?.takeIf { it.text.isNotBlank() }
    val format = children
        .filterNot { it == reference || it.node?.elementType in inlineTagDelimiterTypes }
        .joinToString("") { it.text }.trim()
        .takeIf { it.isNotEmpty() }
    val subject = reference?.let(::resolveKdSubjectElementId)
    val field = (if (reference != null) resolveKdElement(reference) else containingComment?.owner) as? PsiField

    val value = field
        // `computeConstantValue` only requires the field to be final
        ?.takeIf { it.hasModifierProperty(PsiModifier.STATIC) }
        ?.computeConstantValue()
        ?.toKdValueText(format)
        ?: return KdDocumentationNode.Text(text)

    return KdDocumentationNode.Tag(
        name = name,
        subject = subject,
        content = listOf(KdDocumentationNode.Text(value)),
    )
}

/** The text of a constant value in the given `{@value}` [format], or `null` if the format is invalid. */
private fun Any.toKdValueText(format: String?): String? {
    if (format == null) {
        return when (this) {
            is String -> "\"$this\""
            is Char -> "'$this'"
            else -> toString()
        }
    }
    // The format is either a single word or a quoted string. Anything else is unrecognized text, possibly with
    // a reference to another field: the PSI does not parse references after a quoted format, e.g. `"%d" #FIELD`
    // TODO: IDEA-397639 support references after a quoted format once the PSI parses them
    val isQuoted = format.length >= 2 && format.startsWith('"') && format.endsWith('"')
    val pattern = if (isQuoted) format.substring(1, format.length - 1) else format
    if ('%' !in pattern || '"' in pattern || !isQuoted && pattern.any { it.isWhitespace() }) return null
    return try {
        String.format(Locale.ROOT, pattern, this)
    } catch (_: IllegalFormatException) {
        null
    }
}

private fun String.toKdRawText(isMarkdownComment: Boolean): KdDocumentationNode =
    if (isMarkdownComment) KdDocumentationNode.Markdown(this) else KdDocumentationNode.Html(this)

/**
 * Extracts a JavaDoc `{@snippet ...}` inline tag as a source-code sample. Markup comments are
 * removed from the body; a richer representation is pending KT-92387.
 */
private fun PsiSnippetDocTag.toKdSample(): KdDocumentationNode.Sample {
    val value = valueElement
    val attributes = value?.attributeList?.attributes.orEmpty()
        .associate { it.name to it.value?.value.orEmpty() }
    val bodyLines = value?.body?.readSnippetBodyLines()?.joinToString("")?.trimIndent()?.trim().orEmpty()
        .lines()
    return KdDocumentationNode.Sample(
        language = attributes["lang"].orEmpty(),
        text = bodyLines.withoutSnippetMarkupSpecs(),
    )
}

/**
 * Removes markup comments from a snippet body, keeping only the code lines.
 */
private fun List<String>.withoutSnippetMarkupSpecs(): String = buildString {
    this@withoutSnippetMarkupSpecs.forEach { line ->
        val code = line.clearSnippetMarkupSpec().trimEnd()
        if (code.isEmpty()) return@forEach
        if (isNotEmpty()) append('\n')
        append(code)
    }
}
