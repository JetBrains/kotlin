/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types

import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.symbols.KaDebugRenderer
import org.jetbrains.kotlin.analysis.api.types.KaTypePointer
import org.jetbrains.kotlin.analysis.api.types.directSupertypes
import org.jetbrains.kotlin.analysis.api.types.restore
import org.jetbrains.kotlin.analysis.api.types.type
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractTypePointerConsistencyTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val targetExpression = testServices.expressionMarkerProvider.getTopmostSelectedElementOfTypeByDirective(mainFile, mainModule)
        val restoreAt = testServices.expressionMarkerProvider.getBottommostElementsOfTypeAtCarets<KtElement>(
            testServices,
            qualifier = "restoreAt"
        ).takeIf { it.isNotEmpty() }?.single()?.first
            ?: mainFile

        val renderer = KaDebugRenderer(renderTypeByProperties = true)

        lateinit var beforeString: String
        lateinit var typePointer: KaTypePointer<*>

        analyzeForTest(mainFile) {
            val selectedType = when (targetExpression) {
                is KtTypeReference -> targetExpression.type
                is KtExpression -> targetExpression.expressionType ?: error("$targetExpression does not have a type")
                else -> error("Unsupported expression type: $targetExpression")
            }

            var type = if (Directives.DIRECT_SUPERTYPE in mainModule.testModule.directives) {
                selectedType.directSupertypes.single()
            } else {
                selectedType
            }

            type = if (Directives.POINTER_TO_ABBREVIATION in mainModule.testModule.directives) {
                type.abbreviation ?: error("$type does not have an abbreviation")
            } else {
                type
            }

            beforeString = renderer.renderType(type)
            typePointer = type.createPointer()
        }

        val afterString = analyzeForTest(restoreAt) {
            val restoredType = typePointer.restore()
            if (restoredType != null) {
                renderer.renderType(restoredType)
            } else {
                "Type pointer restoration failed"
            }
        }

        val actualText = if (beforeString == afterString) {
            buildString {
                appendLine("Restored type is the same as the original one").appendLine()
                append(beforeString)
            }
        } else {
            buildString {
                appendLine("Type has changed on restoration").appendLine()
                appendLine("Before:").appendLine()
                appendLine(beforeString).appendLine()
                appendLine("After:").appendLine()
                append(afterString)
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actualText)
    }

    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    object Directives : SimpleDirectivesContainer() {
        val DIRECT_SUPERTYPE by directive("Checks the single direct supertype of the selected type instead of the type itself")
        val POINTER_TO_ABBREVIATION by directive("Create the pointer from the abbreviation of the target type instead of the type itself")
    }
}
