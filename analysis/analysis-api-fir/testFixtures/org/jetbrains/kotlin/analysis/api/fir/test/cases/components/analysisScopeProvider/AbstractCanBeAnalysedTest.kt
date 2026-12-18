/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.analysisScopeProvider

import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.session.canBeAnalysed
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.ktTestModuleStructure
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.analysis.test.framework.targets.getTestTargetKtElements
import org.jetbrains.kotlin.analysis.utils.printer.prettyPrint
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure

/**
 * Checks [canBeAnalysed][org.jetbrains.kotlin.analysis.api.components.KaAnalysisScopeProvider.canBeAnalysed] on a specific PSI element in a
 * specific use-site analysis session. The checked element is determined by the caret, a
 * [TestSymbolTarget][org.jetbrains.kotlin.analysis.test.framework.targets.TestSymbolTarget] (in case of library elements), or the
 * [Directives.TARGET_PACKAGE] directive, while the use-site analysis session is determined by the [Directives.USE_SITE_MODULE] directive.
 */
abstract class AbstractCanBeAnalysedTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    object Directives : SimpleDirectivesContainer() {
        val USE_SITE_MODULE by directive("Determines the module of the use-site analysis session from which `canBeAnalysed` is called.")

        val TARGET_PACKAGE by stringDirective("The fully qualified name of a package whose PSI is checked instead of a Kotlin element.")
    }

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val targetPackage = testServices.moduleStructure.allDirectives[Directives.TARGET_PACKAGE].singleOrNull()
        val targetElement: PsiElement = targetPackage?.let { fqName ->
            JavaPsiFacade.getInstance(mainFile.project).findPackage(fqName) ?: error("Package `$fqName` is not found.")
        }
            ?: testServices.expressionMarkerProvider.getBottommostElementsOfTypeAtCarets<KtElement>(testServices).singleOrNull()?.first
            ?: getTestTargetKtElements(testDataPath, mainFile).singleOrNull()
            ?: error("Expected exactly one test target element.")

        val useSiteModule =
            testServices.ktTestModuleStructure.mainModules
                .singleOrNull { Directives.USE_SITE_MODULE in it.testModule.directives }
                ?: error("No use-site module specified. Please add the ${Directives.USE_SITE_MODULE.name} directive to one test module.")

        val actualText = analyze(useSiteModule.ktModule) {
            prettyPrint {
                val result = targetElement.canBeAnalysed()
                appendLine("canBeAnalysed: $result")
            }
        }
        testServices.assertions.assertEqualsToTestOutputFile(actualText)
    }
}
