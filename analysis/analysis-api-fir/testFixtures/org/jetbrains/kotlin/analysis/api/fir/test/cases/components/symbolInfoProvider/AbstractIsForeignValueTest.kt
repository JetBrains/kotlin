/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.symbolInfoProvider

import org.jetbrains.kotlin.analysis.api.resolution.resolveSuccessfulSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaVariableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.foreignValueDescriptor
import org.jetbrains.kotlin.analysis.api.symbols.isForeignValue
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractIsForeignValueTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val actual = copyAwareAnalyzeForTest(mainFile) { contextFile ->
            buildString {
                for (expression in contextFile.collectDescendantsOfType<KtNameReferenceExpression>()) {
                    val variableSymbol = expression.resolveSuccessfulSymbol() as? KaVariableSymbol ?: continue
                    appendLine(expression.text)
                    appendLine("    isForeignValue: ${variableSymbol.isForeignValue}")
                    appendLine("    foreignValueDescriptor: ${variableSymbol.foreignValueDescriptor}")
                }
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }
}
