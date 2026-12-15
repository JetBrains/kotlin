/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.completionCandidateChecker

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.components.KaCompletionExtensionCandidateChecker
import org.jetbrains.kotlin.analysis.api.components.KaExtensionApplicabilityResult
import org.jetbrains.kotlin.analysis.api.components.createExtensionCandidateChecker
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.allDeclarationsRecursively
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.stringRepresentation
import org.jetbrains.kotlin.analysis.api.projectStructure.KaDanglingFileResolutionMode
import org.jetbrains.kotlin.analysis.api.renderer.declarations.impl.KaDeclarationRendererForDebug
import org.jetbrains.kotlin.analysis.api.renderer.declarations.renderers.callables.KaPropertyAccessorsRenderer
import org.jetbrains.kotlin.analysis.api.renderer.render
import org.jetbrains.kotlin.analysis.api.session.analyzeCopy
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaValueParameterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.ktTestModuleStructure
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtCallableReferenceExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunctionType
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

/**
 * The identifier that completion in IntelliJ IDEA inserts at the caret of a copy of the file
 * (`CompletionUtilCore.DUMMY_IDENTIFIER_TRIMMED`). In some positions, completion appends a suffix that affects parsing; the tests
 * don't use such positions.
 */
private const val PLACEHOLDER_IDENTIFIER = "IntellijIdeaRulezzz"

private val candidateRenderer = KaDeclarationRendererForDebug.WITH_QUALIFIED_NAMES.with {
    propertyAccessorsRenderer = KaPropertyAccessorsRenderer.NONE
}

/**
 * Checks the extension candidates at a completion position with [createExtensionCandidateChecker], as the K2 completion in IntelliJ IDEA
 * does: the test inserts a placeholder identifier at the caret of an in-memory copy of the main file and analyzes the copy.
 *
 * The candidates are the extension callables and the properties of a function type with a receiver that the test files declare outside
 * the declaration with the caret, and the receiver parameter of the extension function with the caret.
 */
abstract class AbstractCompletionExtensionCandidateCheckerTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val caretOffset = testServices.expressionMarkerProvider.getCaret(mainFile)
        val fileCopy = createCopyWithPlaceholder(mainFile, caretOffset)
        val nameExpression = fileCopy.findElementAt(caretOffset)?.getParentOfType<KtSimpleNameExpression>(strict = false)
            ?: error("No name expression at the caret")

        val candidates = testServices.ktTestModuleStructure.allMainKtFiles.flatMap { file ->
            file.allDeclarationsRecursively.filterIsInstance<KtCallableDeclaration>().filter { declaration ->
                declaration.isExtensionCandidate && (file != mainFile || caretOffset !in declaration.textRange)
            }
        }

        val functionWithCaret = mainFile.findElementAt(caretOffset)?.getParentOfType<KtNamedFunction>(strict = false)

        val actualText = analyzeCopy(fileCopy, KaDanglingFileResolutionMode.IGNORE_SELF) {
            val checker = createExtensionCandidateChecker(mainFile, nameExpression, nameExpression.explicitReceiver)

            val candidateResults = candidates.map { declaration ->
                val symbol = when (val declarationSymbol = declaration.symbol) {
                    is KaValueParameterSymbol -> declarationSymbol.primaryConstructorProperty
                        ?: error("No property for ${declaration.name}")

                    else -> declarationSymbol as KaCallableSymbol
                }
                renderCandidate(symbol.render(candidateRenderer), symbol, checker)
            }

            val receiverParameterResult = functionWithCaret?.symbol?.receiverParameter?.let { receiverParameter ->
                renderCandidate("receiver parameter of ${functionWithCaret.name}", receiverParameter, checker)
            }

            (candidateResults + listOfNotNull(receiverParameterResult)).joinToString(separator = "\n\n")
        }

        testServices.assertions.assertEqualsToTestOutputFile(actualText)
    }

    private fun createCopyWithPlaceholder(file: KtFile, caretOffset: Int): KtFile {
        val text = StringBuilder(file.text).insert(caretOffset, PLACEHOLDER_IDENTIFIER).toString()
        return KtPsiFactory(file.project, markGenerated = false)
            .createFile(file.name, text)
            .apply { originalFile = file }
    }

    context(_: KaSession)
    private fun renderCandidate(title: String, candidate: KaCallableSymbol, checker: KaCompletionExtensionCandidateChecker): String =
        title + "\n" + renderApplicability(checker.computeApplicability(candidate)).prependIndent("  ")

    context(_: KaSession)
    private fun renderApplicability(result: KaExtensionApplicabilityResult): String = when (result) {
        is KaExtensionApplicabilityResult.Applicable -> buildString {
            appendLine(
                when (result) {
                    is KaExtensionApplicabilityResult.ApplicableAsExtensionCallable -> "ApplicableAsExtensionCallable"
                    is KaExtensionApplicabilityResult.ApplicableAsFunctionalVariableCall -> "ApplicableAsFunctionalVariableCall"
                }
            )
            appendLine("  receiverCastRequired: ${result.receiverCastRequired}")
            append("  substitutor: ${stringRepresentation(result.substitutor)}")
        }

        is KaExtensionApplicabilityResult.NonApplicable -> "NonApplicable"
    }
}

/**
 * Whether completion would check this declaration with the extension candidate checker: a function or a property with an extension
 * receiver, or a property of a function type with a receiver, including a property declared in a primary constructor.
 */
private val KtCallableDeclaration.isExtensionCandidate: Boolean
    get() = when (this) {
        is KtNamedFunction -> receiverTypeReference != null
        is KtProperty -> receiverTypeReference != null || hasFunctionTypeWithReceiver
        is KtParameter -> hasValOrVar() && hasFunctionTypeWithReceiver
        else -> false
    }

private val KtCallableDeclaration.hasFunctionTypeWithReceiver: Boolean
    get() = (typeReference?.typeElement as? KtFunctionType)?.receiverTypeReference != null

/**
 * The receiver that completion passes as the explicit receiver of the name at the caret, e.g., `a` in `a.<caret>`, `a?.<caret>` and
 * `a::<caret>`.
 */
private val KtSimpleNameExpression.explicitReceiver: KtExpression?
    get() = when (val parent = parent) {
        is KtQualifiedExpression -> parent.receiverExpression.takeIf { parent.selectorExpression == this }
        is KtCallableReferenceExpression -> parent.receiverExpression.takeIf { parent.callableReference == this }
        else -> null
    }
