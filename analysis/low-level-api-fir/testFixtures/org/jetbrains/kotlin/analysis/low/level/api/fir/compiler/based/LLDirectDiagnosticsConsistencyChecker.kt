/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.compiler.based

import com.intellij.psi.PsiElement
import com.intellij.psi.SyntaxTraverser
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLResolutionFacadeService
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.DiagnosticCheckerFilter
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLDiagnostic
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.LLResolutionFacade
import org.jetbrains.kotlin.analysis.low.level.api.fir.api.diagnostics
import org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics.fir.psi
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.LLFirResolvableModuleSession
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.ktTestModuleStructure
import org.jetbrains.kotlin.diagnostics.PsiDiagnosticUtils
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.model.AfterAnalysisChecker
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure

/**
 * Checks that the direct diagnostics of all PSI elements of a file, leaves included, are exactly the diagnostics of the whole file, as
 * a multiset. For a leaf, the direct and the recursive diagnostics must be the same.
 *
 * A diagnostic which a declaration reports on the PSI of an unrelated declaration (e.g., on a member of a supertype) cannot be found by
 * the direct query of that PSI, so such tests are marked with [Directives.IGNORE_DIRECT_DIAGNOSTICS_CONSISTENCY].
 */
class LLDirectDiagnosticsConsistencyChecker(testServices: TestServices) : AfterAnalysisChecker(testServices) {
    object Directives : SimpleDirectivesContainer() {
        val IGNORE_DIRECT_DIAGNOSTICS_CONSISTENCY by stringDirective(
            "Disables the check that the direct diagnostics of all PSI elements are the diagnostics of the whole file. YT ticket must be provided"
        )
    }

    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(Directives)

    override fun check(thereWereFailures: Boolean) {
        if (thereWereFailures) {
            return
        }

        val project = testServices.ktTestModuleStructure.project
        val inconsistencies = testServices.ktTestModuleStructure.mainModules.flatMap { testModule ->
            val resolutionFacade = LLResolutionFacadeService.getInstance(project).getResolutionFacade(testModule.ktModule)
            val filter = DiagnosticCheckerFilter(
                runDefaultCheckers = true,
                runExtraCheckers = FirDiagnosticsDirectives.WITH_EXTRA_CHECKERS in testModule.testModule.directives,
                runExperimentalCheckers = FirDiagnosticsDirectives.WITH_EXPERIMENTAL_CHECKERS in testModule.testModule.directives,
            )

            testModule.ktFiles
                // A test may exclude some files from the module's content scope, and then they aren't analyzed
                .filter { ktFile -> ktFile.virtualFile in testModule.ktModule.contentScope }
                .flatMap { ktFile -> findInconsistencies(ktFile, resolutionFacade, filter) }
        }

        val directive = Directives.IGNORE_DIRECT_DIAGNOSTICS_CONSISTENCY
        if (directive in testServices.moduleStructure.allDirectives) {
            testServices.assertions.assertTrue(inconsistencies.isNotEmpty()) {
                "Direct diagnostics of PSI elements are consistent with the diagnostics of the file, remove the `${directive.name}` directive"
            }
        } else {
            testServices.assertions.assertTrue(inconsistencies.isEmpty()) {
                "Direct diagnostics of PSI elements are inconsistent with the diagnostics of the file:\n" +
                        inconsistencies.joinToString(separator = "\n")
            }
        }
    }

    private fun findInconsistencies(
        ktFile: KtFile,
        resolutionFacade: LLResolutionFacade,
        filter: DiagnosticCheckerFilter,
    ): List<String> {
        // `LLDiagnostic` has the identity equality, so the multisets are compared by the diagnostic instances. The instances are kept by
        // the file structure, which its cache holds on a soft reference, so the check holds the file structure until its end.
        val session = resolutionFacade.getSessionFor(resolutionFacade.useSiteModule) as LLFirResolvableModuleSession
        val fileStructureCache = session.moduleComponents.fileStructureCache
        val fileStructure = fileStructureCache.getFileStructure(ktFile)
        val inconsistencies = findInconsistenciesByIdentity(ktFile, resolutionFacade, filter)
        check(fileStructureCache.getCachedFileStructure(ktFile) === fileStructure) { "The file structure was rebuilt during the check" }
        return inconsistencies
    }

    private fun findInconsistenciesByIdentity(
        ktFile: KtFile,
        resolutionFacade: LLResolutionFacade,
        filter: DiagnosticCheckerFilter,
    ): List<String> {
        val inconsistencies = mutableListOf<String>()

        val counts = HashMap<LLDiagnostic, Int>()
        for (diagnostic in ktFile.diagnostics(resolutionFacade, filter, isRecursive = true)) {
            counts.merge(diagnostic, 1, Int::plus)
        }

        for (element in SyntaxTraverser.psiTraverser(ktFile)) {
            val direct = element.diagnostics(resolutionFacade, filter, isRecursive = false).toList()
            for (diagnostic in direct) {
                val count = counts[diagnostic]
                if (count == null) {
                    inconsistencies += "Not in the file diagnostics: ${render(diagnostic)}, from ${render(element)}"
                } else if (count == 1) {
                    counts.remove(diagnostic)
                } else {
                    counts[diagnostic] = count - 1
                }
            }

            if (element.firstChild == null) {
                val recursive = element.diagnostics(resolutionFacade, filter, isRecursive = true).toList()
                if (recursive.toSet() != direct.toSet() || recursive.size != direct.size) {
                    inconsistencies += "Recursive and direct diagnostics differ for the leaf ${render(element)}:" +
                            " recursive ${recursive.map(::render)}, direct ${direct.map(::render)}"
                }
            }
        }

        for (entry in counts) {
            inconsistencies += "Not in the direct diagnostics of any element (${entry.value}): ${render(entry.key)}"
        }

        return inconsistencies
    }

    private fun render(diagnostic: LLDiagnostic): String {
        return "${diagnostic.diagnostic.factoryName} on ${render(diagnostic.diagnostic.psi)}"
    }

    private fun render(element: PsiElement): String {
        val range = PsiDiagnosticUtils.getLineAndColumnRangeInPsiFile(element.containingFile, element.textRange)
        return "${element::class.simpleName} at ${element.containingFile.name}:$range"
    }
}
