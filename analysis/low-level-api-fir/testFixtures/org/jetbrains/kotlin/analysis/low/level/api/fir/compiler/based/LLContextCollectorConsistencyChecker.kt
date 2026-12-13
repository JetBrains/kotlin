/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.compiler.based

import org.jetbrains.kotlin.analysis.low.level.api.fir.ContextCollectorConsistencyChecker
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLResolutionFacadeService
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.ktTestModuleStructure
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.model.AfterAnalysisChecker
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure

/**
 * Checks that [ContextCollector][org.jetbrains.kotlin.analysis.low.level.api.fir.util.ContextCollector] agrees with the compiler in the
 * files of the main test modules. See [ContextCollectorConsistencyChecker].
 */
class LLContextCollectorConsistencyChecker(testServices: TestServices) : AfterAnalysisChecker(testServices) {
    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(ContextCollectorConsistencyChecker.Directives)

    override fun check(thereWereFailures: Boolean) {
        if (thereWereFailures) {
            return
        }

        val project = testServices.ktTestModuleStructure.project
        val inconsistencies = testServices.ktTestModuleStructure.mainModules.flatMap { testModule ->
            val resolutionFacade = LLResolutionFacadeService.getInstance(project).getResolutionFacade(testModule.ktModule)
            testModule.ktFiles
                // A test may exclude some files from the module's content scope, and then they aren't analyzed
                .filter { ktFile -> ktFile.virtualFile in testModule.ktModule.contentScope }
                .flatMap { ktFile -> ContextCollectorConsistencyChecker.findInconsistencies(ktFile, resolutionFacade) }
        }

        ContextCollectorConsistencyChecker.assertConsistency(
            inconsistencies,
            testServices.moduleStructure.allDirectives,
            testServices.assertions,
        )
    }
}
