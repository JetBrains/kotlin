/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.VirtualFileSystem
import com.intellij.psi.*
import com.intellij.psi.util.childrenOfType
import org.jetbrains.kotlin.AbstractAnalysisApiCodebaseTest.SourceDirectory
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelinePhase
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.*
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import java.io.File

/**
 * Test for checking various aspects of the Analysis API project itself based on PSI of files in the project.
 *
 * Traverses [sourceDirectories] and runs [traverse] on each of them.
 *
 * See [AbstractAnalysisApiCodebaseDumpFileComparisonTest] and [AbstractAnalysisApiCodebaseValidationTest]
 */
@MustRunOnChangesInAnalysisApi
abstract class AbstractAnalysisApiCodebaseTest<T : SourceDirectory> : TestWithDisposable() {
    protected fun doTest() {
        val environment = createProjectEnvironment()
        val psiManager = PsiManager.getInstance(environment.project)
        val fileSystem = VirtualFileManager.getInstance().getFileSystem(StandardFileSystems.FILE_PROTOCOL)

        sourceDirectories.forEach { sourceDirectory ->
            sourceDirectory.traverse(psiManager, fileSystem)
        }
    }

    /** The project environment the test parses the sources with, disposed with the test. */
    protected fun createProjectEnvironment(): VfsBasedProjectEnvironment = JvmFrontendPipelinePhase.createProjectEnvironment(
        CompilerConfiguration.create(parseTreeKind = PsiParseTreeKind),
        disposable,
    )

    abstract fun T.traverse(psiManager: PsiManager, fileSystem: VirtualFileSystem)

    abstract val sourceDirectories: List<T>

    protected fun PsiElement.renderDeclaration(): String =
        getQualifiedName()?.let { fqn ->
            val parameterList = when (this) {
                is KtDeclaration -> getKtParameterList()
                else -> getParameterList()
            }
            fqn + parameterList
        } ?: "RENDERING ERROR"

    protected fun SourceDirectory.getRoots(): List<File> {
        val homeDir = KtTestUtil.getHomeDirectory()
        return this.sourcePaths.map { File(homeDir, it) }
    }

    protected fun File.getPsiFile(psiManager: PsiManager, fileSystem: VirtualFileSystem): PsiFile? {
        if (this.isDirectory) return null
        if (this.extension != "kt" && this.extension != "java") return null
        return createPsiFile(this.path, psiManager, fileSystem)
    }

    /**
     * Adds a new annotation to the given declaration with the given text and returns the resulting file text.
     */
    protected fun fileTextWithNewAnnotation(declaration: KtDeclaration, newAnnotationText: String): String =
        fileTextWithNewAnnotations(listOf(CodebaseDeclarationAnnotation(declaration, newAnnotationText)))

    /**
     * Pairs an unmarked [declaration] with the [annotation] text (including the leading `@`) that should be inserted above it.
     *
     * @see AbstractAnalysisApiCodebaseTest.fileTextWithNewAnnotations
     */
    data class CodebaseDeclarationAnnotation(val declaration: KtDeclaration, val annotation: String)

    /**
     * Inserts each `(declaration, annotation)` pair into the containing file's text in a single pass and returns the rewritten content.
     *
     * All [insertions] must refer to declarations of the same [KtFile]. The new annotation line is indented to match the declaration it
     * precedes. Insertions are applied in reverse offset order so earlier offsets remain valid.
     */
    protected fun fileTextWithNewAnnotations(insertions: List<CodebaseDeclarationAnnotation>): String {
        require(insertions.isNotEmpty())

        val text = insertions.first().declaration.containingKtFile.text

        val edits = insertions.map { (declaration, annotation) ->
            // `anchor.nextLeaf()?.endOffset` lands right past any trailing whitespace after a KDoc or the last existing annotation, which
            // puts us at the column of the declaration's first keyword. When no anchor is present, `declaration.startOffset` is already at
            // the keyword. We then back up to the start of the keyword's line and preserve that line's indent, so the inserted annotation
            // aligns with the keyword regardless of nesting.
            val anchor = declaration.annotationEntries.lastOrNull() ?: declaration.docComment
            val keywordOffset = anchor?.nextLeaf()?.endOffset ?: declaration.startOffset

            val lineStart = text.lastIndexOf('\n', keywordOffset - 1) + 1
            val indent = leadingIndentOf(text, keywordOffset)
            lineStart to "$indent$annotation\n"
        }.sortedByDescending { it.first }

        val sb = StringBuilder(text)
        for ([offset, payload] in edits) {
            sb.insert(offset, payload)
        }
        return sb.toString()
    }

    /**
     * Pairs a [declaration] with a KDoc [tag] line (such as `@since Kotlin 2.4 and IntelliJ IDEA 2026.2`, without the leading ` * `)
     * that should be appended to its KDoc.
     *
     * @see AbstractAnalysisApiCodebaseTest.fileTextWithKDocTags
     */
    data class CodebaseDeclarationKDocTag(val declaration: KtDeclaration, val tag: String)

    /**
     * Appends each tag to the KDoc of its declaration in a single pass and returns the rewritten content of the containing file.
     *
     * All [insertions] must refer to declarations of the same [KtFile].
     * A tag becomes the last line of the KDoc, after any other tags and separated from the preceding content by an empty line.
     * A single-line KDoc is expanded into a multi-line one, and a declaration without a KDoc gets one holding only the tag.
     * A declaration without a KDoc that directly follows another member is separated from it by an empty line,
     * as the code style requires for documented declarations.
     */
    protected fun fileTextWithKDocTags(insertions: List<CodebaseDeclarationKDocTag>): String {
        require(insertions.isNotEmpty())

        val text = insertions.first().declaration.containingKtFile.text
        val edits = insertions.map { (declaration, tag) -> kdocTagEdit(declaration, tag, text) }
            .sortedWith(compareByDescending<TextEdit> { it.start }.thenByDescending { it.end })

        val sb = StringBuilder(text)
        for (edit in edits) {
            sb.replace(edit.start, edit.end, edit.text)
        }
        return sb.toString()
    }

    private class TextEdit(val start: Int, val end: Int, val text: String)

    /** The text of a KDoc line, without the comment delimiters and the leading asterisk. */
    private fun String.kdocContent(): String = trim().removePrefix("/**").removeSuffix("*/").trim().removePrefix("*").trim()

    private fun kdocTagEdit(declaration: KtDeclaration, tag: String, text: String): TextEdit {
        val kdoc = declaration.docComment
        if (kdoc != null) {
            val kdocText = kdoc.text
            if ('\n' in kdocText) {
                val lines = kdocText.split('\n')
                val lastLine = lines.last()
                val lastLineStart = kdoc.startOffset + kdocText.lastIndexOf('\n') + 1
                val indent = lastLine.takeWhile { it == ' ' || it == '\t' }
                if (lastLine.kdocContent().isNotEmpty()) {
                    // The closing delimiter moves to a line of its own, after the content of its line, the separator, and the tag
                    val content = lastLine.trimEnd().removeSuffix("*/").trimEnd()
                    return TextEdit(lastLineStart, kdoc.endOffset, "$content\n$indent*\n$indent* $tag\n$indent*/")
                }
                val separator = if (lines[lines.lastIndex - 1].kdocContent().isEmpty()) "" else "$indent*\n"
                return TextEdit(lastLineStart, lastLineStart, "$separator$indent* $tag\n")
            }

            val indent = leadingIndentOf(text, kdoc.startOffset)
            val content = kdocText.removePrefix("/**").removeSuffix("*/").trim()
            val body = if (content.isEmpty()) "" else "$indent * $content\n$indent *\n"
            return TextEdit(kdoc.startOffset, kdoc.endOffset, "/**\n$body$indent * $tag\n$indent */")
        }

        // Comments preceding a declaration belong to it, so a new KDoc goes after them, right before the modifiers or the keyword.
        var firstCode = declaration.firstChild
        while (firstCode is PsiComment || firstCode is PsiWhiteSpace) firstCode = firstCode.nextSibling
        val codeStart = firstCode?.startOffset ?: declaration.startOffset
        val lineStart = text.lastIndexOf('\n', codeStart - 1) + 1
        val prefix = text.substring(lineStart, codeStart)
        if (prefix.isNotBlank()) {
            return TextEdit(codeStart, codeStart, "/** $tag */ ")
        }
        val blankLine = if (needsBlankLineBefore(declaration)) "\n" else ""
        return TextEdit(lineStart, lineStart, "$blankLine$prefix/**\n$prefix * $tag\n$prefix */\n")
    }

    /**
     * The code style wants a blank line before a declaration that starts with a comment,
     * so a declaration which directly follows another member (rather than a block start or a comment) needs one once it gets a KDoc.
     */
    private fun needsBlankLineBefore(declaration: KtDeclaration): Boolean {
        if (declaration is KtEnumEntry) return false
        val whitespace = declaration.prevSibling as? PsiWhiteSpace
        if (whitespace != null && whitespace.text.count { it == '\n' } >= 2) return false
        val before = (whitespace ?: declaration).prevSibling ?: return false
        return before is KtDeclaration
    }

    protected fun KtAnnotated.hasDeprecatedAnnotation(): Boolean = hasAnnotation(Deprecated::class.simpleName!!)

    sealed class SourceDirectory(val sourcePaths: List<String>) {
        class ForValidation(sourcePaths: List<String>) : SourceDirectory(sourcePaths)
        class ForDumpFileComparison(sourcePaths: List<String>, val outputFilePath: String) : SourceDirectory(sourcePaths)
    }

    private fun PsiElement.getQualifiedName(): String? {
        return when (this) {
            is KtConstructor<*> -> this.containingClassOrObject?.getQualifiedName().let { classFqName ->
                "$classFqName:constructor"
            }
            is KtNamedDeclaration -> this.fqName?.asString()
            is PsiQualifiedNamedElement -> this.qualifiedName
            is PsiJvmMember -> this.containingClass?.qualifiedName?.let { classFqName ->
                val isConstructor = (this as? PsiMethod)?.isConstructor == true
                classFqName + ":" + if (isConstructor) "constructor" else (this.name ?: "")
            }
            else -> null
        }
    }

    private fun PsiElement.getParameterList(): String {
        val parameterList =
            childrenOfType<PsiParameterList>().singleOrNull()
                ?.allChildren
                ?.filterIsInstance<PsiParameter>()?.joinToString(", ") {
                    it.type.presentableText
                }?.let {
                    "($it)"
                } ?: ""

        return parameterList
    }

    private fun KtDeclaration.getKtParameterList(): String {
        val parameterList =
            childrenOfType<KtParameterList>().singleOrNull()
                ?.allChildren
                ?.filterIsInstance<KtParameter>()?.joinToString(", ") {
                    it.typeReference?.typeElement?.text ?: ""
                }?.let {
                    "($it)"
                } ?: ""

        return parameterList
    }

    private fun createPsiFile(fileName: String, psiManager: PsiManager, fileSystem: VirtualFileSystem): PsiFile? {
        val file = fileSystem.findFileByPath(fileName) ?: error("File not found: $fileName")
        val psiFile = psiManager.findFile(file)
        return psiFile
    }

    private fun leadingIndentOf(text: String, offset: Int): String {
        val lineStart = text.lastIndexOf('\n', offset - 1) + 1
        var i = lineStart
        while (i < offset && (text[i] == ' ' || text[i] == '\t')) {
            i += 1
        }
        return text.substring(lineStart, i)
    }
}

/**
 * Iterates over all non-local declarations in the given container recursively.
 */
@OptIn(KtExperimentalApi::class)
fun KtDeclarationContainer.forEachNonLocalDeclaration(action: (KtDeclaration) -> Unit) {
    for (declaration in declarations) {
        action(declaration)
        if (declaration is KtDeclarationContainer) {
            declaration.forEachNonLocalDeclaration(action)
        }
    }

    if (this is KtClassOrObject) {
        companionBlocks.forEach {
            it.forEachNonLocalDeclaration(action)
        }
    }
}

/**
 * Iterates over all non-local public declarations in the given container recursively.
 */
@OptIn(KtExperimentalApi::class)
fun KtDeclarationContainer.forEachNonLocalPublicDeclaration(action: (KtDeclaration) -> Unit) {
    for (declaration in declarations) {
        if (!declaration.isPubliclyVisible) continue

        action(declaration)
        if (declaration is KtDeclarationContainer) {
            declaration.forEachNonLocalPublicDeclaration(action)
        }
    }

    if (this is KtClassOrObject) {
        companionBlocks.forEach {
            it.forEachNonLocalPublicDeclaration(action)
        }
    }
}

val KtModifierListOwner.isPubliclyVisible: Boolean
    get() = !hasModifier(KtTokens.PRIVATE_KEYWORD) && !hasModifier(KtTokens.INTERNAL_KEYWORD)

/** Whether the declaration carries an annotation with the short name [annotationName]. */
fun KtAnnotated.hasAnnotation(annotationName: String): Boolean = annotationEntries.any { annotation ->
    annotation.shortName.toString() == annotationName
}

/**
 * Test for checking the code base against the master file.
 *
 * Traverses [sourceDirectories] and triggers [processFile] on each contained file.
 * For each directory builds the resulting text out of lines returned from [processFile].
 * Then compares this text against the contents of the master file [SourceDirectory.ForDumpFileComparison.outputFilePath].
 *
 * If comparison fails, throws an exception with [getErrorMessage] as the message.
 */
abstract class AbstractAnalysisApiCodebaseDumpFileComparisonTest :
    AbstractAnalysisApiCodebaseTest<SourceDirectory.ForDumpFileComparison>() {
    override fun SourceDirectory.ForDumpFileComparison.traverse(psiManager: PsiManager, fileSystem: VirtualFileSystem) {
        val roots = getRoots()

        val actualText = buildList {
            for (root in roots) {
                for (file in root.walkTopDown()) {
                    val psiFile = file.getPsiFile(psiManager, fileSystem) ?: continue
                    addAll(psiFile.processFile())
                }
            }
        }.sorted().joinToString("\n")

        val expectedFile = getExpectedFile()
        val errorMessage = getErrorMessage()
        TestDataAssertions.assertEqualsToFile(errorMessage, expectedFile, actualText)
    }

    private fun SourceDirectory.ForDumpFileComparison.getExpectedFile(): File {
        val homeDir = KtTestUtil.getHomeDirectory()
        return File(homeDir, outputFilePath)
    }

    abstract fun SourceDirectory.ForDumpFileComparison.getErrorMessage(): String
    abstract fun PsiFile.processFile(): List<String>
}


/**
 * Test for checking the code base without building the resulting text.
 *
 * Such a test can be used for properties that are not allowed to be violated.
 * The test is expected to directly throw any custom exceptions from [processFile] in case of violations.
 */
abstract class AbstractAnalysisApiCodebaseValidationTest :
    AbstractAnalysisApiCodebaseTest<SourceDirectory.ForValidation>() {
    override fun SourceDirectory.ForValidation.traverse(psiManager: PsiManager, fileSystem: VirtualFileSystem) {
        val roots = getRoots()

        for (root in roots) {
            for (file in root.walkTopDown()) {
                val psiFile = file.getPsiFile(psiManager, fileSystem) ?: continue
                processFile(file, psiFile)
            }
        }
    }

    abstract fun processFile(file: File, psiFile: PsiFile)
}
