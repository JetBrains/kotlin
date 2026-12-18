/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.analysis.low.level.api.fir.lazy.resolve.FirLazyBodiesCalculator
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.AnalysisApiFirOutOfContentRootTestConfigurator
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.LLSourceLikeTestConfigurator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.utils.ignoreExceptionIfIgnoreDirectivePresent
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.builder.buildLazyBlock
import org.jetbrains.kotlin.fir.psi
import org.jetbrains.kotlin.fir.builder.BodyBuildingMode
import org.jetbrains.kotlin.fir.builder.PsiRawFirBuilder
import org.jetbrains.kotlin.fir.contracts.FirLazyContractDescription
import org.jetbrains.kotlin.fir.expressions.FirLazyBlock
import org.jetbrains.kotlin.fir.expressions.FirLazyExpression
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.scopes.kotlinScopeProvider
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.psi.KtAnonymousInitializer
import org.jetbrains.kotlin.psi.KtBlockExpression
import org.jetbrains.kotlin.psi.KtDeclarationWithBody
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.junit.jupiter.api.Assertions

abstract class AbstractLLLazyBodiesCalculatorTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(Directives)

    private val lazyChecker = object : FirVisitorVoid() {
        override fun visitElement(element: FirElement) {
            Assertions.assertFalse(
                element is FirLazyBlock,
                "${FirLazyBlock::class.simpleName} should not present in the tree",
            )

            Assertions.assertFalse(
                element is FirLazyExpression,
                "${FirLazyExpression::class.simpleName} should not present in the tree",
            )

            Assertions.assertFalse(
                element is FirLazyContractDescription,
                "${FirLazyContractDescription::class.simpleName} should not present in the tree",
            )

            element.acceptChildren(this)
        }
    }

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        mainModule.testModule.directives.ignoreExceptionIfIgnoreDirectivePresent(Directives.IGNORE_BODY_CALCULATOR) {
            withResolutionFacade(mainFile) { resolutionFacade ->
                val session = resolutionFacade.useSiteFirSession
                val provider = session.kotlinScopeProvider

                val laziedFirFile = PsiRawFirBuilder(
                    session,
                    provider,
                    bodyBuildingMode = BodyBuildingMode.LAZY_BODIES
                ).buildFirFile(mainFile)

                FirLazyBodiesCalculator.calculateAllLazyExpressionsInFile(laziedFirFile)
                laziedFirFile.accept(lazyChecker)
                val laziedFirFileDump = FirRenderer().renderElementAsString(laziedFirFile)

                val fullFirFile = PsiRawFirBuilder(
                    session,
                    provider,
                    bodyBuildingMode = BodyBuildingMode.NORMAL
                ).buildFirFile(mainFile)

                val fullFirFileDump = FirRenderer().renderElementAsString(fullFirFile)

                Assertions.assertEquals(/* expected = */ fullFirFileDump, /* actual = */ laziedFirFileDump)

                val partiallyCalculatedFirFile = PsiRawFirBuilder(
                    session,
                    provider,
                    bodyBuildingMode = BodyBuildingMode.LAZY_BODIES
                ).buildFirFile(mainFile)

                checkPartiallyAnalyzedBodies(partiallyCalculatedFirFile, fullFirFile)
            }
        }
    }

    /**
     * Checks that a body calculated as on resuming a partial body analysis, with only the statements after the analyzed ones built,
     * consists of the same statements as the fully built body.
     */
    private fun checkPartiallyAnalyzedBodies(lazyFirFile: FirFile, fullFirFile: FirFile) {
        val fullBodies = HashMap<PsiElement, FirBlock>()
        collectPartiallyAnalyzableDeclarations(fullFirFile) { _, declaration ->
            val body = declaration.bodyBlock
            val psi = declaration.psi
            if (body != null && psi != null) {
                fullBodies[psi] = body
            }
        }

        collectPartiallyAnalyzableDeclarations(lazyFirFile) { path, declaration ->
            val psiBody = when (val psi = declaration.psi) {
                is KtDeclarationWithBody -> psi.bodyBlockExpression
                is KtAnonymousInitializer -> psi.body as? KtBlockExpression
                else -> null
            } ?: return@collectPartiallyAnalyzableDeclarations

            val psiStatements = psiBody.statements
            val fullStatements = fullBodies.getValue(declaration.psi!!).statements
            val expectedStatementsDump = fullStatements.joinToString("\n") { FirRenderer().renderElementAsString(it) }

            for (analyzedPsiStatementCount in 1..<psiStatements.size) {
                val analyzedPsiStatements = psiStatements.subList(0, analyzedPsiStatementCount)
                val analyzedFirStatementCount = fullStatements.count { statement ->
                    val statementPsi = statement.psi ?: error("No PSI for ${statement::class.simpleName}")
                    analyzedPsiStatements.any { PsiTreeUtil.isAncestor(it, statementPsi, false) }
                }

                val analyzedStatements = fullStatements.subList(0, analyzedFirStatementCount)
                declaration.replaceBodyBlock(buildLazyBlock())
                FirLazyBodiesCalculator.calculatePartiallyAnalyzedBody(path, declaration, analyzedPsiStatementCount, analyzedStatements)

                val newStatements = declaration.bodyBlock!!.statements
                val description = "${declaration.psi?.text?.lineSequence()?.first()} with $analyzedPsiStatementCount analyzed statements"
                Assertions.assertEquals(fullStatements.size, newStatements.size, description)
                Assertions.assertEquals(analyzedStatements, newStatements.subList(0, analyzedFirStatementCount), description)

                val actualStatementsDump = newStatements.joinToString("\n") { FirRenderer().renderElementAsString(it) }
                Assertions.assertEquals(expectedStatementsDump, actualStatementsDump, description)
            }
        }
    }

    private fun collectPartiallyAnalyzableDeclarations(
        firFile: FirFile,
        consumer: (path: List<FirDeclaration>, declaration: FirDeclaration) -> Unit,
    ) {
        fun visit(path: List<FirDeclaration>, declaration: FirDeclaration) {
            when (declaration) {
                is FirFile -> declaration.declarations.forEach { visit(path + declaration, it) }
                is FirScript -> declaration.declarations.forEach { visit(path + declaration, it) }
                is FirRegularClass -> declaration.declarations.forEach { visit(path + declaration, it) }
                is FirNamedFunction, is FirAnonymousInitializer -> consumer(path, declaration)
                is FirConstructor -> if (!declaration.isPrimary) consumer(path, declaration)
                else -> {}
            }
        }

        visit(emptyList(), firFile)
    }

    private val FirDeclaration.bodyBlock: FirBlock?
        get() = when (this) {
            is FirFunction -> body
            is FirAnonymousInitializer -> body
            else -> null
        }

    private fun FirDeclaration.replaceBodyBlock(newBody: FirBlock) {
        when (this) {
            is FirFunction -> replaceBody(newBody)
            is FirAnonymousInitializer -> replaceBody(newBody)
            else -> error("Unexpected declaration: ${this::class.simpleName}")
        }
    }

    private object Directives : SimpleDirectivesContainer() {
        val IGNORE_BODY_CALCULATOR by stringDirective("Ignore body calculator")
    }
}

abstract class AbstractLLSourceLikeLazyBodiesCalculatorTest : AbstractLLLazyBodiesCalculatorTest() {
    override val configurator = LLSourceLikeTestConfigurator()
}

abstract class AbstractFirOutOfContentRootLazyBodiesCalculatorTest : AbstractLLLazyBodiesCalculatorTest() {
    override val configurator = AnalysisApiFirOutOfContentRootTestConfigurator
}
