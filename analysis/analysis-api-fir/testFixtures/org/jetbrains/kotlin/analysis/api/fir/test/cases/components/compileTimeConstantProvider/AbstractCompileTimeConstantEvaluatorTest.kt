/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.compileTimeConstantProvider

import org.jetbrains.kotlin.analysis.api.annotations.renderAsSourceCode
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.evaluation.evaluate
import org.jetbrains.kotlin.analysis.api.evaluation.evaluateAsAnnotationValue
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.renderApiClassNameOf
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.analysis.test.framework.utils.executeOnPooledThreadInReadAction
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractCompileTimeConstantEvaluatorTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val markerProvider = testServices.expressionMarkerProvider
        val elementToPreresolve = markerProvider.getBottommostElementOfTypeAtCaretOrNull<KtElement>(mainFile, "preresolve")
        if (elementToPreresolve != null) {
            copyAwareAnalyzeForTest(elementToPreresolve) {
                // Trigger resolution implicitly
                it.diagnostics().toList()
            }
        }

        val element = markerProvider.getBottommostSelectedElementOfTypeByDirective(mainFile, mainModule)
        val expression = when (element) {
            is KtExpression -> element
            is KtValueArgument -> element.getArgumentExpression()
            else -> null
        } ?: testServices.assertions.fail { "Unsupported expression: $element" }

        val isAnnotationValueExceptionExpected = Directives.ANNOTATION_VALUE_EXCEPTION in mainModule.testModule.directives

        val actual = executeOnPooledThreadInReadAction {
            copyAwareAnalyzeForTest(expression) { expressionToEvaluate ->
                val constantValue = expressionToEvaluate.evaluate()

                buildString {
                    appendLine("expression: ${expression.text}")
                    appendLine()

                    appendLine("constant: ${constantValue?.render() ?: "NOT_EVALUATED"}")
                    appendLine("constantValueKind: ${constantValue?.let(::renderApiClassNameOf) ?: "NOT_EVALUATED"}")
                    appendLine("constantValueSource: ${constantValue?.sourcePsi ?: "NOT_EVALUATED"}")
                    appendLine("constantValueSourceText: ${constantValue?.sourcePsi?.text ?: "NOT_EVALUATED"}")
                    appendLine()

                    val annotationValue = try {
                        expressionToEvaluate.evaluateAsAnnotationValue()
                    } catch (e: Exception) {
                        if (!isAnnotationValueExceptionExpected) throw e
                        appendLine("annotationValueException: ${e::class.simpleName}")
                        return@buildString
                    }

                    testServices.assertions.assertFalse(isAnnotationValueExceptionExpected) {
                        "`evaluateAsAnnotationValue` throws no exception: remove ${Directives.ANNOTATION_VALUE_EXCEPTION.name}"
                    }

                    appendLine("annotationValue: ${annotationValue?.renderAsSourceCode() ?: "NOT_EVALUATED"}")
                    appendLine("annotationValueKind: ${annotationValue?.let(::renderApiClassNameOf) ?: "NOT_EVALUATED"}")
                    appendLine("annotationValueSource: ${annotationValue?.sourcePsi ?: "NOT_EVALUATED"}")
                    appendLine("annotationValueSourceText: ${annotationValue?.sourcePsi?.text ?: "NOT_EVALUATED"}")
                }
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }

    object Directives : SimpleDirectivesContainer() {
        val ANNOTATION_VALUE_EXCEPTION by stringDirective(
            "`evaluateAsAnnotationValue` throws an exception, which the test renders instead of the annotation value. " +
                    "YT ticket must be provided"
        )
    }
}
