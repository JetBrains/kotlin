/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtIdeApi::class, KtImplementationDetail::class, KtPlatformInterface::class)

package org.jetbrains.kotlin.analysis.stubs

import com.intellij.openapi.util.TextRange
import com.intellij.psi.stubs.StubElement
import com.intellij.psi.stubs.StubTreeLoader
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.analysis.decompiler.psi.file.KtDecompiledFile
import org.jetbrains.kotlin.analysis.decompiler.stub.file.ClsClassFinder
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtIdeApi
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtPlatformInterface
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.psi.KtUserType
import org.jetbrains.kotlin.psi.stubs.impl.KotlinFileStubImpl
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.directives.model.suppressIf
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.kotlin.utils.addToStdlib.requireIsInstance

object CompiledStubsTestEngine : StubsTestEngine() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + Directives

    private object Directives : SimpleDirectivesContainer() {
        /** @see validate */
        val INCONSISTENT_TREE by stringDirective(
            "Temporary disables 'validate' until the issue is fixed. YT ticket must be provided"
        )

        /** @see validate */
        val INCONSISTENT_STUB_ROUND_TRIP by stringDirective(
            "Expects the deserialized stub tree to render differently until the issue is fixed. YT ticket must be provided"
        )
    }

    override fun compute(file: KtFile): KotlinFileStubImpl = ClsClassFinder.allowMultifileClassPart {
        requireIsInstance<KtDecompiledFile>(file)

        // The tree loader is called to build a stub tree for a binary file directly
        val fileStub = StubTreeLoader.getInstance()
            .build(/* project = */ null, /* vFile = */ file.virtualFile, /* psiFile = */ null)
            ?.root

        requireNotNull(fileStub) { "A stub tree is expected to be present for all decompiled files since they are built from it" }

        requireIsInstance<KotlinFileStubImpl>(fileStub)

        fileStub
    }

    /**
     * The purpose of this function to validate the consistency between stub and AST trees for [file] which has to be a [decompiled file][KtDecompiledFile].
     *
     * Via [PsiFileImpl.calcStubTree][com.intellij.psi.impl.source.PsiFileImpl.calcStubTree] it performs:
     * 1. The AST-tree computation from the decompiled text
     * 2. The stub-tree computation from the binary data (effectively the same as [compute])
     * 3. The binding between the AST and stub trees (via [com.intellij.psi.impl.source.FileTrees.reconcilePsi])
     *
     * @see Directives.INCONSISTENT_TREE
     */
    context(testContext: AbstractAnalysisApiBasedTest)
    override fun validate(testServices: TestServices, file: KtFile, fileStub: KotlinFileStubImpl) {
        testServices.moduleStructure.allDirectives.suppressIf(
            suppressionDirective = Directives.INCONSISTENT_STUB_ROUND_TRIP,
            filter = { it.message?.startsWith(ROUND_TRIP_RENDER_MISMATCH) == true },
        ) {
            super.validate(testServices, file, fileStub)
        }

        requireIsInstance<KtDecompiledFile>(file)

        testServices.moduleStructure.allDirectives.suppressIf(
            suppressionDirective = Directives.INCONSISTENT_TREE,
            filter = { true },
        ) {
            // This computation might throw an exception in the case of inconsistency between the AST and stub trees
            val decompiledStub = file.calcStubTree().root
            requireIsInstance<KotlinFileStubImpl>(decompiledStub)

            testServices.assertions.assertEquals(
                expected = render(fileStub),
                actual = render(decompiledStub)
            ) {
                "The stub tree computed from the decompiled text must be the same as the stub tree computed from the binary data"
            }
        }
    }

    context(testContext: AbstractAnalysisApiBasedTest)
    override fun validateAll(testServices: TestServices, filesAndStubs: List<Pair<KtFile, KotlinFileStubImpl>>) {
        if (Directives.INCONSISTENT_TREE in testServices.moduleStructure.allDirectives) return

        val violations = mutableListOf<String>()
        for ([file, fileStub] in filesAndStubs) {
            collectTypeTextViolations(violations, fileStub, file.calcStubTree().root)
        }

        testContext.assertEqualsToTestOutputFile(
            violations.ifNotEmpty { joinToString("\n", postfix = "\n") },
            extension = ".typeTextViolations.txt",
        )
    }

    /**
     * Compares the stub-based [KtTypeReference.getTypeText] of each type to the decompiled text of that type, and the stub-based
     * [KtTypeReference.getShortTypeText] to the decompiled text without the qualifiers of user types.
     * Types with annotations are skipped, as the type text omits them, and so are types whose decompiled text has comments
     * (platform types and abbreviated types); the types nested in a skipped type are compared on their own.
     */
    private fun collectTypeTextViolations(
        violations: MutableList<String>,
        binaryStub: StubElement<*>,
        decompiledStub: StubElement<*>,
    ) {
        if (binaryStub.elementType == KtNodeTypes.TYPE_REFERENCE) {
            val decompiledTypeReference = decompiledStub.psi as KtTypeReference
            val decompiledText = decompiledTypeReference.text
            if (!binaryStub.contains(KtNodeTypes.ANNOTATION_ENTRY) && "/*" !in decompiledText) {
                val hasParentheses = decompiledTypeReference.hasParentheses()
                val expectedText = if (hasParentheses) decompiledText.removeSurrounding("(", ")") else decompiledText
                val typeText = renderStubBasedTypeText(binaryStub.psi as KtTypeReference, KtTypeReference::getTypeText)
                if (typeText != expectedText) {
                    violations += "Type text mismatch: decompiled: $expectedText, stub-based: $typeText"
                }

                val textWithShortNames = decompiledTypeReference.textWithShortNames()
                val expectedShortText = if (hasParentheses) textWithShortNames.removeSurrounding("(", ")") else textWithShortNames
                val shortTypeText = renderStubBasedTypeText(binaryStub.psi as KtTypeReference, KtTypeReference::getShortTypeText)
                if (shortTypeText != expectedShortText) {
                    violations += "Short type text mismatch: decompiled: $expectedShortText, stub-based: $shortTypeText"
                }

                return
            }
        }

        for ([binaryChild, decompiledChild] in binaryStub.childrenStubs.zip(decompiledStub.childrenStubs)) {
            collectTypeTextViolations(violations, binaryChild, decompiledChild)
        }
    }

    /**
     * The text of this type without the qualifiers of its user types, along with the type arguments of the qualifiers.
     */
    private fun KtTypeReference.textWithShortNames(): String {
        val qualifierRanges = PsiTreeUtil.findChildrenOfType(this, KtUserType::class.java).mapNotNull { userType ->
            // The outermost user type of a qualified name, whose reference expression is the last name
            if (userType.qualifier == null || userType.parent is KtUserType) return@mapNotNull null
            val referenceExpression = userType.referenceExpression ?: return@mapNotNull null
            TextRange(userType.textRange.startOffset, referenceExpression.textRange.startOffset)
        }

        val outermostRanges = qualifierRanges.filter { range -> qualifierRanges.none { it != range && it.contains(range) } }
        val result = StringBuilder(text)
        for (range in outermostRanges.sortedByDescending { it.startOffset }) {
            result.delete(range.startOffset - textRange.startOffset, range.endOffset - textRange.startOffset)
        }

        return result.toString()
    }

    private fun StubElement<*>.contains(elementType: IElementType): Boolean =
        this.elementType == elementType || childrenStubs.any { it.contains(elementType) }
}
