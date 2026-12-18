/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.analysis.stubs

import com.intellij.lang.ASTNode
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

    @OptIn(KtIdeApi::class)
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
     * Compares the structure of [KtTypeReference.getTypeText] and [KtTypeReference.getShortTypeText] of each type, computed from
     * [stubCopy], a copy of the stub tree without PSI, parsed back as a type, to the structure of that type (see [renderStructure]).
     *
     * The super types of enum entries are skipped, with the types nested in them compared on their own: their text is empty.
     */
    private fun collectTypeTextViolations(violations: MutableList<String>, stubElement: StubElement<*>, stubCopy: StubElement<*>) {
        if (stubElement.elementType == KtNodeTypes.TYPE_REFERENCE) {
            val typeReference = stubElement.psi as KtTypeReference
            if (PsiTreeUtil.findChildOfType(typeReference, KtEnumEntrySuperclassReferenceExpression::class.java, false) == null) {
                val stubTypeReference = stubCopy.psi as KtTypeReference
                val psiText = typeReference.text.replace("\n", "\\n")
                val typeText = renderStubBasedTypeText(stubTypeReference, KtTypeReference::getTypeText)
                val typeTextMatches = typeReference.hasStructureOf(typeText, shortNames = false)
                if (!typeTextMatches) {
                    violations += "Type text mismatch: PSI: $psiText, stub-based: $typeText"
                }

                // Without qualifiers, the same short text as a mismatched full one is the same mismatch
                val shortTypeText = renderStubBasedTypeText(stubTypeReference, KtTypeReference::getShortTypeText)
                val hasQualifiers = PsiTreeUtil.findChildrenOfType(typeReference, KtUserType::class.java).any { it.qualifier != null }
                val isSameMismatch = !typeTextMatches && !hasQualifiers && shortTypeText == typeText
                if (!isSameMismatch && !typeReference.hasStructureOf(shortTypeText, shortNames = true)) {
                    violations += "Short type text mismatch: PSI: $psiText, stub-based: $shortTypeText"
                }

                return
            }
        }

        for ([child, childCopy] in stubElement.childrenStubs.zip(stubCopy.childrenStubs)) {
            collectTypeTextViolations(violations, child, childCopy)
        }
    }

    /**
     * Whether [text], parsed as a whole as a type, has the structure of this type without its annotations, which the stub-based text
     * never has. A text with the same tokens as this type matches whatever tree it parses into: the tree may depend on the position,
     * as with `dynamic`, a user type in an annotation. With [shortNames], the qualifiers of user types in this type are left out.
     */
    private fun KtTypeReference.hasStructureOf(text: String, shortNames: Boolean): Boolean {
        // The parser builds no type from an empty text, which matches a type of nothing but annotations
        if (text.isBlank()) return node.renderStructure(tokensOnly = true, omitAnnotations = true, omitQualifiers = shortNames).isEmpty()

        val parsedTypeReference = KtPsiFactory(project).createTypeIfPossible(text.trim()) ?: return false
        if (PsiTreeUtil.findChildOfType(parsedTypeReference, KtAnnotationEntry::class.java) != null) return false

        return listOf(true, false).any { tokensOnly ->
            parsedTypeReference.node.renderStructure(tokensOnly, omitAnnotations = false, omitQualifiers = false) ==
                    node.renderStructure(tokensOnly, omitAnnotations = !tokensOnly, omitQualifiers = shortNames)
        }
    }

    /**
     * The structure of this node: composite nodes as `ELEMENT_TYPE[children]` and leaves as their text, separated by spaces, or with
     * [tokensOnly], just the leaves.
     *
     * Whitespace, comments and empty leaves are left out. Unless [tokensOnly], so is what a text may write differently for the same
     * type: the parentheses of types, which only group what the tree already groups, and the bounds of modifier lists, as
     * `@A (suspend () -> Unit)` has two lists and its stub-based text `suspend () -> Unit` one.
     */
    private fun ASTNode.renderStructure(tokensOnly: Boolean, omitAnnotations: Boolean, omitQualifiers: Boolean): String {
        val elementType = elementType
        val isOmitted = elementType in KtTokens.WHITESPACES || elementType in KtTokens.COMMENTS ||
                firstChildNode == null && textLength == 0 ||
                omitAnnotations && (elementType == KtNodeTypes.ANNOTATION_ENTRY || elementType == KtNodeTypes.ANNOTATION) ||
                omitQualifiers && isQualifierPart() ||
                !tokensOnly && isTypeParenthesis()

        if (isOmitted) return ""
        if (firstChildNode == null) return text

        val children = getChildren(null)
            .map { it.renderStructure(tokensOnly, omitAnnotations, omitQualifiers) }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

        return if (tokensOnly || elementType == KtNodeTypes.MODIFIER_LIST) children else "$elementType[$children]"
    }

    private fun ASTNode.isTypeParenthesis(): Boolean =
        (elementType == KtTokens.LPAR || elementType == KtTokens.RPAR) &&
                (treeParent?.elementType == KtNodeTypes.TYPE_REFERENCE || treeParent?.elementType == KtNodeTypes.NULLABLE_TYPE)

    /**
     * Whether this node is the qualifier of a user type or the dot after it.
     */
    private fun ASTNode.isQualifierPart(): Boolean {
        val userType = treeParent?.psi as? KtUserType ?: return false
        return psi == userType.qualifier || elementType == KtTokens.DOT
    }
}
