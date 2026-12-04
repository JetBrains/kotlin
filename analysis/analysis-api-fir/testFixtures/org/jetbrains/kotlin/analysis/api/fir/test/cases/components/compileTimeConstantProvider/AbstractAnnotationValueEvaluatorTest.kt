/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.compileTimeConstantProvider

import org.jetbrains.kotlin.analysis.api.annotations.renderAsSourceCode
import org.jetbrains.kotlin.analysis.api.evaluation.evaluateAsAnnotationValue
import org.jetbrains.kotlin.analysis.api.fir.test.cases.components.renderFrontendIndependentKClassNameOf
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.analysis.test.framework.utils.executeOnPooledThreadInReadAction
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtValueArgument
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractAnnotationValueEvaluatorTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val element = testServices.expressionMarkerProvider.getBottommostSelectedElementOfTypeByDirective(mainFile, mainModule)
        val expression = when (element) {
            is KtExpression -> element
            is KtValueArgument -> element.getArgumentExpression()
            else -> null
        } ?: testServices.assertions.fail { "Unsupported expression: $element" }

        val actual = executeOnPooledThreadInReadAction {
            copyAwareAnalyzeForTest(expression) { expressionToEvaluate ->
                val annotationValue = expressionToEvaluate.evaluateAsAnnotationValue()
                buildString {
                    appendLine("expression: ${expressionToEvaluate.text}")
                    if (annotationValue == null) {
                        appendLine("annotationValue: NOT_EVALUATED")
                    } else {
                        appendLine("annotationValue: ${annotationValue.renderAsSourceCode()}")
                        appendLine("annotationValueKind: ${renderFrontendIndependentKClassNameOf(annotationValue)}")
                        appendLine("annotationValueSource: ${annotationValue.sourcePsi}")
                        appendLine("annotationValueSourceText: ${annotationValue.sourcePsi?.text}")
                    }
                }
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }
}
