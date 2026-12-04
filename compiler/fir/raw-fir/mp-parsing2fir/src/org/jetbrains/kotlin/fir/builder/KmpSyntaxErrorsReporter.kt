/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.builder

import com.intellij.platform.syntax.SyntaxElementTypeSet
import com.intellij.platform.syntax.asSyntaxElementTypeSet
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import org.jetbrains.kotlin.KtOffsetsOnlySourceElement
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory0
import org.jetbrains.kotlin.diagnostics.NonSuppressingDiagnosticContext
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.KmpParseTreeKind

/**
 * Reports the syntax problems of the [tree] in document order: every error node the parser left behind, and every literal glued
 * to a token that may not touch it. It's the KMP parse tree counterpart of `KotlinLightParser.checkOrReportSyntaxErrors`.
 *
 * Recursion is emulated with an explicit stack to avoid stack overflows on deeply nested trees (KT-88399).
 */
internal fun DiagnosticReporter.reportSyntaxErrors(
    tree: LightSyntaxTree,
    sourceFile: KtSourceFile,
    languageVersionSettings: LanguageVersionSettings,
) {
    val diagnosticContext = NonSuppressingDiagnosticContext(
        containingFile = sourceFile,
        languageVersionSettings = languageVersionSettings,
        parseTreeKind = KmpParseTreeKind,
    )

    fun reportWhitespaceRequired(leaf: LightNode, factory: KtDiagnosticFactory0) {
        if (tree.getType(leaf) in PROHIBITED_LITERAL_AFFIXES) {
            reportOn(KtOffsetsOnlySourceElement(tree.getStartOffset(leaf), tree.getEndOffset(leaf)), factory, diagnosticContext)
        }
    }

    // The indices of the nodes to visit. `LITERAL_END` followed by the index of a literal sits under the children of the literal:
    // popping it means that the literal has been visited in full, so the leaf that comes next is its suffix
    // if there is nothing between them.
    var stack = IntArray(64)
    var stackSize = 0

    fun push(index: Int) {
        if (stackSize == stack.size) {
            stack = stack.copyOf(stackSize * 2)
        }
        stack[stackSize++] = index
    }

    push(tree.getRoot().index)

    // The last leaf visited, which is the leaf preceding the node being visited in the document
    var previousLeaf = LightSyntaxTree.NO_NODE
    // The end offset of the literal that has just been visited in full, or -1
    var endedLiteralEndOffset = -1

    while (stackSize > 0) {
        val index = stack[--stackSize]
        if (index == LITERAL_END) {
            endedLiteralEndOffset = tree.getEndOffset(LightNode(stack[--stackSize]))
            continue
        }

        val node = LightNode(index)
        val errorMessage = tree.getErrorMessage(node)
        if (errorMessage != null) {
            reportOn(
                KtOffsetsOnlySourceElement(tree.getStartOffset(node), tree.getEndOffset(node)),
                FirSyntaxErrors.SYNTAX,
                errorMessage,
                diagnosticContext,
            )
        } else if (tree.getType(node) in AFFIX_SENSITIVE_LITERALS) {
            // The tree has no whitespace nodes, so a token is glued to the literal only if there is no gap between them
            if (previousLeaf != LightSyntaxTree.NO_NODE && tree.getEndOffset(previousLeaf) == tree.getStartOffset(node)) {
                reportWhitespaceRequired(previousLeaf, FirSyntaxErrors.TRAILING_WHITESPACE_REQUIRED)
            }
            push(index)
            push(LITERAL_END)
        }

        val children = tree.getChildren(node)
        if (children.isEmpty()) {
            if (endedLiteralEndOffset != -1) {
                if (tree.getStartOffset(node) == endedLiteralEndOffset) {
                    reportWhitespaceRequired(node, FirSyntaxErrors.LEADING_WHITESPACE_REQUIRED)
                }
                endedLiteralEndOffset = -1
            }
            previousLeaf = node
            continue
        }

        // Push in reverse so that the children are popped left to right, keeping the document order
        for (childIndex in children.indices.reversed()) {
            push(children[childIndex].index)
        }
    }
}

private const val LITERAL_END = Int.MIN_VALUE

/**
 * The literal expressions that may not be glued to the tokens next to them, see [PROHIBITED_LITERAL_AFFIXES].
 * It's the counterpart of `KtLiteralPrefixAndSuffix.relevantLiteralTypes`.
 */
private val AFFIX_SENSITIVE_LITERALS: SyntaxElementTypeSet = syntaxElementTypeSetOf(
    KotlinSyntaxElementTypes.STRING_TEMPLATE,
    KotlinSyntaxElementTypes.CHARACTER_CONSTANT,
    KotlinSyntaxElementTypes.FLOAT_CONSTANT,
    KotlinSyntaxElementTypes.INTEGER_CONSTANT,
)

/**
 * The tokens that may not directly touch a literal from [AFFIX_SENSITIVE_LITERALS], as in `a foo"bar"` or `1in a`.
 * Any other token separates the two. It's the counterpart of `KtLiteralPrefixAndSuffix.isProhibitedPrefixOrSuffix`.
 */
private val PROHIBITED_LITERAL_AFFIXES: SyntaxElementTypeSet = (
        KotlinSyntaxElementTypes.KEYWORDS_AND_MODIFIERS +
                listOf(KotlinSyntaxElementTypes.IDENTIFIER, KotlinSyntaxElementTypes.INTEGER_LITERAL, KotlinSyntaxElementTypes.FLOAT_LITERAL)
        ).asSyntaxElementTypeSet()
