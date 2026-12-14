/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.annotations

import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotation
import org.jetbrains.kotlin.analysis.api.diagnostics.diagnostics
import org.jetbrains.kotlin.analysis.api.symbols.KaDebugRenderer
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaAnnotatedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.directives.model.singleValue
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractAnalysisApiSpecificAnnotationOnDeclarationTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val ktDeclaration = testServices.expressionMarkerProvider.getBottommostElementOfTypeAtCaret<KtDeclaration>(mainFile)
        val classIdString = mainModule.testModule.directives.singleValue(Directives.CLASS_ID)

        val actual = copyAwareAnalyzeForTest(ktDeclaration) { contextDeclaration ->
            val declarationSymbol = contextDeclaration.symbol as KaAnnotatedSymbol
            val annotationList = declarationSymbol.annotations
            val classId = ClassId.fromString(classIdString)
            val renderer = KaDebugRenderer()
            fun renderAnnotation(application: KaAnnotation): String = buildString {
                appendLine("${KtDeclaration::class.simpleName}: ${contextDeclaration::class.simpleName} ${contextDeclaration.name}")
                append(renderer.renderAnnotationApplication(application))
            }

            testServices.assertions.assertTrue(classId in annotationList) {
                "ClassId $classId is not found in the annotation list"
            }

            val rawList = renderAnnotation(annotationList[classId].single())
            val resolvedList = renderAnnotation(annotationList.single { it.classId == classId })
            testServices.assertions.assertEquals(resolvedList, rawList) {
                "Result before and after resolve are different"
            }

            // The lookups above stay before the annotation arguments phase, and collecting the diagnostics resolves the declaration fully
            val _ = contextDeclaration.diagnostics().toList()
            val fullyResolvedList = renderAnnotation(declarationSymbol.annotations.single { it.classId == classId })
            val directive = Directives.IGNORE_FULL_RESOLVE_CONSISTENCY
            if (directive in mainModule.testModule.directives) {
                testServices.assertions.assertNotEquals(fullyResolvedList, resolvedList) {
                    "Results before and after full resolve are the same, remove the `${directive.name}` directive"
                }
            } else {
                testServices.assertions.assertEquals(fullyResolvedList, resolvedList) {
                    "Results before and after full resolve are different"
                }
            }

            resolvedList
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }

    private object Directives : SimpleDirectivesContainer() {
        val CLASS_ID by stringDirective("ClassId of expected annotation")

        val IGNORE_FULL_RESOLVE_CONSISTENCY by stringDirective(
            "Disables the check that the annotation is the same after full resolve for a known difference. YT ticket must be provided"
        )
    }
}
