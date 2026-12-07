/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.analysis.stubs

import com.intellij.psi.PsiComment
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.stubs.StubElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.stubs.KotlinClassifierStub
import org.jetbrains.kotlin.psi.stubs.impl.KotlinFileStubImpl
import org.jetbrains.kotlin.psi.stubs.impl.deepCopy
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty

object SourceStubsTestEngine : StubsTestEngine() {
    override fun compute(file: KtFile): KotlinFileStubImpl = file.calcStubTree().root as KotlinFileStubImpl

    context(testContext: AbstractAnalysisApiBasedTest)
    override fun validateAll(testServices: TestServices, filesAndStubs: List<Pair<KtFile, KotlinFileStubImpl>>) {
        val violations = mutableListOf<String>()
        for ([_, fileStub] in filesAndStubs) {
            checkPsiConsistencies(violations, fileStub)
            collectTypeTextViolations(violations, fileStub, fileStub.deepCopy())
        }

        val violationsDump = violations.ifNotEmpty { joinToString("\n", postfix = "\n") }
        testContext.assertEqualsToTestOutputFile(
            violationsDump,
            extension = ".psiConsistencyViolations.txt",
        )
    }

    private fun checkPsiConsistencies(violations: MutableList<String>, stubElement: StubElement<*>) {
        val psi = stubElement.psi as? StubBasedPsiElement<*>
        if (psi is KtClassLikeDeclaration) {
            val stubClassId = (stubElement as KotlinClassifierStub).classId

            @Suppress("INVISIBLE_REFERENCE") // A workaround to not expose the calculator
            val psiClassId = org.jetbrains.kotlin.psi.psiUtil.ClassIdCalculator.calculateClassId(psi)
            if (psiClassId != stubClassId) {
                violations += "Class ID mismatch: PSI: $psiClassId, stub: $stubClassId"
            }
        }

        if (psi is KtDeclarationWithInitializer) {
            // The initializer is the expression after '=' by definition, so the tree is the reference for the stub-aware implementation
            val treeInitializer = PsiTreeUtil.getNextSiblingOfType(
                /* sibling = */ psi.node.findChildByType(KtTokens.EQ)?.psi,
                /* aClass = */ KtExpression::class.java,
            )

            val initializer = psi.initializer
            if (initializer != treeInitializer) {
                violations += "Initializer mismatch at ${psi.textRange}: PSI: ${initializer?.text}, tree: ${treeInitializer?.text}"
            }

            val hasInitializer = psi.hasInitializer()
            if (hasInitializer != (treeInitializer != null)) {
                violations += "hasInitializer() mismatch at ${psi.textRange}: PSI: $hasInitializer, tree: ${treeInitializer != null}"
            }
        }

        stubElement.childrenStubs.forEach {
            checkPsiConsistencies(violations, it)
        }
    }

    /**
     * Compares [KtTypeReference.getTypeText] of each type, computed from [stubCopy], a copy of the stub tree without PSI, to the text
     * of that type, ignoring whitespace.
     *
     * Skipped, with the types nested in them compared on their own: types with annotations or comments, which the stub-based text
     * omits, types with redundant parentheses, and the super types of enum entries, whose text is empty.
     */
    private fun collectTypeTextViolations(violations: MutableList<String>, stubElement: StubElement<*>, stubCopy: StubElement<*>) {
        if (stubElement.elementType == KtNodeTypes.TYPE_REFERENCE) {
            val typeReference = stubElement.psi as KtTypeReference
            if (typeReference.hasComparableTypeText()) {
                val text = typeReference.text
                val expectedText = if (typeReference.hasParentheses()) text.removeSurrounding("(", ")") else text
                val stubTypeReference = stubCopy.psi as KtTypeReference
                val normalizedExpectedText = expectedText.normalizeWhitespace()
                val typeText = renderStubBasedTypeText(stubTypeReference, KtTypeReference::getTypeText)
                if (typeText.normalizeWhitespace() != normalizedExpectedText) {
                    violations += "Type text mismatch: PSI: ${expectedText.replace("\n", "\\n")}, stub-based: $typeText"
                }

                // Without qualified names, the short text is the same as the full one, which is compared above
                val hasQualifiedNames = PsiTreeUtil.findChildrenOfType(typeReference, KtUserType::class.java).any { it.qualifier != null }
                if (!hasQualifiedNames) {
                    val shortTypeText = renderStubBasedTypeText(stubTypeReference, KtTypeReference::getShortTypeText)
                    if (shortTypeText != typeText && shortTypeText.normalizeWhitespace() != normalizedExpectedText) {
                        violations += "Short type text mismatch: PSI: ${expectedText.replace("\n", "\\n")}, stub-based: $shortTypeText"
                    }
                }

                return
            }
        }

        for ([child, childCopy] in stubElement.childrenStubs.zip(stubCopy.childrenStubs)) {
            collectTypeTextViolations(violations, child, childCopy)
        }
    }

    private fun KtTypeReference.hasComparableTypeText(): Boolean {
        val omittedElement = PsiTreeUtil.findChildOfAnyType(
            /* element = */ this,
            /* strict = */ false,
            KtAnnotationEntry::class.java,
            PsiComment::class.java,
            KtEnumEntrySuperclassReferenceExpression::class.java,
        )

        return omittedElement == null && PsiTreeUtil.findChildrenOfType(this, KtTypeReference::class.java).none {
            it.hasParentheses() && !it.mayNeedParentheses()
        }
    }

    /**
     * Whether the parentheses around this type may be required: a function, union or intersection type can need them as a component
     * of a union or an intersection or as a function type receiver, and the receiver of an incomplete function type, which has no
     * parameter list after the dot, has them in any case.
     */
    @OptIn(KtExperimentalApi::class)
    private fun KtTypeReference.mayNeedParentheses(): Boolean {
        val parent = parent
        if (parent is KtFunctionTypeReceiver && parent.parent !is KtFunctionType) return true

        return (parent is KtUnionType || parent is KtIntersectionType || parent is KtFunctionTypeReceiver) &&
                (typeElement is KtFunctionType || typeElement is KtUnionType || typeElement is KtIntersectionType)
    }

    /**
     * Collapses whitespace outside backticked names, keeping a single space only between two parts of words, which it separates.
     */
    private fun String.normalizeWhitespace(): String = buildString {
        var isInBackticks = false
        var hasPendingSpace = false
        for (char in this@normalizeWhitespace.trim()) {
            when {
                isInBackticks || !char.isWhitespace() -> {
                    if (hasPendingSpace && isNotEmpty() && last().isWordPart() && char.isWordPart()) {
                        append(' ')
                    }

                    hasPendingSpace = false
                    if (char == '`') {
                        isInBackticks = !isInBackticks
                    }

                    append(char)
                }

                else -> hasPendingSpace = true
            }
        }
    }

    private fun Char.isWordPart(): Boolean = isLetterOrDigit() || this == '_' || this == '`'

}
