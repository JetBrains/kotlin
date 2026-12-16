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
import org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.moduledocs.ModuleAndPackageDocumentation.Classifier
import org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.moduledocs.ModuleAndPackageDocumentationFragment
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaNonPublicApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.kdoc.findKDoc
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.contextModule
import org.jetbrains.kotlin.analysis.api.session.useSiteModule
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaReceiverParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingSymbol
import org.jetbrains.kotlin.documentation.KdDocumentationNode
import org.jetbrains.kotlin.kdoc.lexer.KDocTokens
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.kdoc.parser.KDocKnownTag
import org.jetbrains.kotlin.kdoc.parser.KDocElementTypes
import org.jetbrains.kotlin.kdoc.psi.impl.KDocLink
import org.jetbrains.kotlin.kdoc.psi.impl.KDocSection
import org.jetbrains.kotlin.kdoc.psi.impl.KDocTag
import org.jetbrains.kotlin.kdoc.psi.impl.KDocTag.Companion.indentationWhiteSpaces
import org.jetbrains.kotlin.psi.KtNonPublicApi
import org.jetbrains.kotlin.psi.KtPsiFactory

/**
 * Builds the KDM documentation of a symbol from the KDoc resolved by the Analysis API
 * ([KaKDocProvider.findKDoc][org.jetbrains.kotlin.analysis.api.components.KaKDocProvider.findKDoc]),
 * including KDoc inherited from overridden or expect declarations.
 *
 * The documentation is represented as [KdDocumentationNode]s: the description and block-tag
 * contents are kept as raw Markdown as written in the source, with only KDoc links extracted as
 * structured link nodes. Markdown and HTML parsing of the raw text runs is left to the consumer.
 *
 * @param isJavaDocEnabled mirrors the availability of Java analysis: JavaDoc is only considered
 *   when it is `true` (i.e., on the JVM platform).
 */
context(_: KaSession)
internal fun getKdDocumentationFrom(
    symbol: KaDeclarationSymbol,
    isJavaDocEnabled: Boolean,
    syntheticJavaDocProvider: SyntheticElementDocumentationProvider?,
): KdParsedDocumentation? =
//Builds the KDM documentation of a symbol, mirroring the origin dispatch of the translator
// `getDocumentation` (which produces the parsed Dokka documentation in parallel)
    when (symbol.origin) {
        SOURCE_MEMBER_GENERATED -> {
            if (symbol.containingSymbol?.origin?.isFromJava == true) {
                // the built-in JavaDoc templates of the synthetic enum methods (`values`/`valueOf`)
                getGeneratedJavadocKdDocumentationFrom(symbol, syntheticJavaDocProvider)
            } else {
                // the built-in KDoc templates of the generated enum members (`values`/`valueOf`/`entries`),
                // or, for a generated constructor, the KDoc resolved by the Analysis API
                getGeneratedKDocKdDocumentationFrom(symbol)
                    ?: if (symbol is KaConstructorSymbol) getKdKDocDocumentationFrom(symbol) else null
            }
        }
        // the raw JavaDoc comment of the declaration, falling back to the KDoc resolved by the
        // Analysis API (including KDoc inherited from an overridden Kotlin declaration)
        JAVA_SOURCE ->
            (if (isJavaDocEnabled) getKdJavaDocDocumentationFrom(symbol) else null)
                ?: getKdKDocDocumentationFrom(symbol)
        // raw comments are not extracted from compiled declarations
        JAVA_LIBRARY, LIBRARY -> null
        // the KDoc resolved by the Analysis API (including KDoc inherited from overridden or expect
        // declarations), falling back to the JavaDoc inherited from an overridden Java declaration
        else ->
            getKdKDocDocumentationFrom(symbol)
                ?: if (isJavaDocEnabled) getKdJavaDocDocumentationFrom(symbol) else null
    }

/** The KDM documentation built from the KDoc resolved for the symbol by the Analysis API. */
@OptIn(KaNonPublicApi::class, KtNonPublicApi::class)
context(_: KaSession)
private fun getKdKDocDocumentationFrom(symbol: KaDeclarationSymbol): KdParsedDocumentation? {
    if (symbol is KaReceiverParameterSymbol) return getKdReceiverDocumentationFrom(symbol)
    val kdoc = symbol.findKDoc() ?: return null
    return buildKdDocumentationFromSections(kdoc.primaryTag, kdoc.additionalSections)
}

/**
 * The KDM documentation of an extension receiver: the content of the `@receiver` tag in the KDoc of
 * the owning callable (including KDoc inherited from overridden or expect declarations).
 * The Analysis API does not resolve KDoc for receiver parameters themselves, as they have no declaration PSI.
 */
// TODO  KT-92772 Analysis API: `findKDoc` doesn't resolve `@receiver` documentation for `KaReceiverParameterSymbol`
@OptIn(KaNonPublicApi::class, KtNonPublicApi::class)
context(_: KaSession)
private fun getKdReceiverDocumentationFrom(symbol: KaReceiverParameterSymbol): KdParsedDocumentation? {
    val kdoc = symbol.owningCallableSymbol.findKDoc() ?: return null
    val tags = LinkedHashSet<KDocTag>()
    (listOf(kdoc.primaryTag) + kdoc.additionalSections).forEach { it.collectKDocTagsInto(tags) }
    val receiverTag = tags.firstOrNull { it.knownTag == KDocKnownTag.RECEIVER } ?: return null
    return KdParsedDocumentation(content = receiverTag.buildKdDocumentationContent())
}

/** Builds the KDM documentation from the primary KDoc section and all additional sections. */
context(_: KaSession)
internal fun buildKdDocumentationFromSections(mainTag: KDocTag, sections: List<KDocSection>): KdParsedDocumentation {
    // the tag whose content is already the primary content, e.g. the `@constructor` tag of a
    // primary constructor's primary section; it must not be duplicated as a block tag
    val primaryContentTag = (mainTag as? KDocSection)?.firstChild as? KDocTag

    // `@param` and most other tags do not start their own PSI section (only `@constructor` and
    // `@property` do, see [KDocKnownTag.isSectionStart]), so block tags are gathered from the tag
    // tree instead of using [KDocCommentDescriptor.additionalSections] alone
    val blockTags = LinkedHashSet<KDocTag>()
    (listOf(mainTag) + sections).forEach { it.collectKDocTagsInto(blockTags) }

    return KdParsedDocumentation(
        content = mainTag.buildKdDocumentationContent(),
        tags = blockTags
            .filterNot { it === primaryContentTag || it.knownTag in tagsDocumentingOtherElements }
            .mapNotNull { it.toKdDocumentationTag() },
    )
}

/**
 * Tags that document another element (a parameter, a property, the primary constructor or the extension receiver)
 * rather than the commented declaration itself; their content is exposed on that element, so they are not block tags.
 */
private val tagsDocumentingOtherElements = setOf(
    KDocKnownTag.PARAM,
    KDocKnownTag.PROPERTY,
    KDocKnownTag.CONSTRUCTOR,
    KDocKnownTag.RECEIVER,
)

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
 * Maps a KDoc block tag (e.g. the `@throws E ...` tag) to a KDM block tag.
 *
 * The subject is `null` only for a tag that does not take one (see [KDocKnownTag.isReferenceRequired]);
 * a missing or unresolved subject of a tag that takes one fails, see [throwUnresolvedDocumentationLink].
 */
context(_: KaSession)
private fun KDocTag.toKdDocumentationTag(): KdDocumentationNode.Tag? {
    val name = name ?: return null
    val subject = if (knownTag?.isReferenceRequired == true) {
        val subjectLink = getSubjectLink() ?: throwUnresolvedDocumentationLink("@$name")
        subjectLink.resolveKDocLinkToKdDocumentationLinkTarget().toKdSubjectElementId(subjectLink.getLinkText())
    } else {
        null
    }
    return KdDocumentationNode.Tag(
        name = name,
        subject = subject,
        content = buildKdDocumentationContent(),
    )
}

/**
 * Builds the flat content of a KDoc tag: raw Markdown text runs interleaved with KDoc links.
 *
 * Mirrors [KDocTag.getContent] (same whitespace, leading-asterisk and indented-code-block
 * handling, which is non-public there), extended to emit a link node for each [KDocLink] instead
 * of inlining its text.
 *
 * TODO KT-92788: replace with a callback-based `KDocTag.getContent(onText, onLink)` once it is available
 */
context(_: KaSession)
private fun KDocTag.buildKdDocumentationContent(): List<KdDocumentationNode> {
    if (this is KDocSection) {
        // a named section's tokens live in its single inner KDocTag, see [KDocSection.getContent];
        // the default section's tokens are its own children
        (firstChild as? KDocTag)?.let { return it.buildKdDocumentationContent() }
    }

    val nodes = mutableListOf<KdDocumentationNode>()
    val text = StringBuilder()
    val codeBlockText = StringBuilder()
    var target: StringBuilder = text
    var contentStarted = false
    var afterAsterisk = false
    var indentedCodeBlock = false

    fun flushTextNode() {
        if (text.isNotEmpty()) {
            nodes += KdDocumentationNode.Markdown(text.toString())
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
                val label = listOf(KdDocumentationNode.Markdown(link.getLinkText()))
                val target = link.resolveKDocLinkToKdDocumentationLinkTarget()
                nodes += KdDocumentationNode.Link(
                    target = target,
                    label = label,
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

/** copy-paste from the private [KDocTag.trimCommonIndent]; TODO KT-92788: remove */
private fun trimCommonIndent(builder: StringBuilder, prepend4WhiteSpaces: Boolean): String {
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

/**
 * Builds the KDM documentation of a module or package from its Markdown documentation in an
 * `includes` file, see [org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.moduledocs].
 *
 * The text is parsed as a KDoc comment of a dangling file in the context of the current source
 * module, so its links are resolved like in a regular KDoc of a declaration in [contextPackageFqName].
 */
@OptIn(KaExperimentalApi::class)
context(_: KaSession)
internal fun buildKdModuleAndPackageDocumentation(text: String, contextPackageFqName: String?): KdParsedDocumentation {
    val currentModule = useSiteModule as? KaSourceModule
        ?: error("Module and package documentation can be built only in a source module, not $useSiteModule")
    val packageDirective = if (contextPackageFqName.isNullOrBlank()) "" else "package $contextPackageFqName\n\n"
    val kdocText = text.lines().joinToString(separator = "\n", prefix = "/**\n", postfix = "\n */") { " * $it" }
    val dummyFile = KtPsiFactory(currentModule.project).createFile(packageDirective + kdocText)
    dummyFile.contextModule = currentModule
    val kdoc = dummyFile.children.filterIsInstance<KDoc>().single()
    val sections = kdoc.getAllSections()
    return buildKdDocumentationFromSections(sections.first(), sections.drop(1))
}

/**
 * Builds the KDM documentation of a package: the JavaDoc comment of its `package-info.java`
 * (see [getKdPackageJavaDocDocumentationFrom]) followed by its documentation from the `includes`
 * [fragments] (see [buildKdModuleAndPackageDocumentation]), or null if there is none.
 */
context(_: KaSession)
internal fun getKdPackageDocumentationFrom(
    packageFqName: String,
    fragments: List<ModuleAndPackageDocumentationFragment>,
): KdParsedDocumentation? {
    val javadoc = getKdPackageJavaDocDocumentationFrom(packageFqName)
    val includes = fragments
        .filter { it.classifier == Classifier.Package && (if (it.name == "[root]") "" else it.name) == packageFqName }
        .map { buildKdModuleAndPackageDocumentation(it.documentation, packageFqName) }
    val documentations = (listOfNotNull(javadoc) + includes).ifEmpty { return null }
    return KdParsedDocumentation(
        content = documentations.flatMap { it.content },
        tags = documentations.flatMap { it.tags },
    )
}

/**
 * Builds the KDM documentation of a module from its documentation in the `includes` [fragments]
 * (see [buildKdModuleAndPackageDocumentation]), or null if there is none.
 */
context(_: KaSession)
internal fun getKdModuleDocumentationFrom(
    moduleName: String,
    fragments: List<ModuleAndPackageDocumentationFragment>,
): KdParsedDocumentation? {
    val documentations = fragments
        .filter { it.classifier == Classifier.Module && it.name == moduleName }
        .map { buildKdModuleAndPackageDocumentation(it.documentation, contextPackageFqName = null) }
        .ifEmpty { return null }
    return KdParsedDocumentation(
        content = documentations.flatMap { it.content },
        tags = documentations.flatMap { it.tags },
    )
}
