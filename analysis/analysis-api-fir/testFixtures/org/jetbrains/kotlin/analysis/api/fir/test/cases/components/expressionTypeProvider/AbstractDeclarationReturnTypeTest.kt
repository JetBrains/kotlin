/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.expressionTypeProvider

import org.jetbrains.kotlin.analysis.api.expressions.returnType
import org.jetbrains.kotlin.analysis.api.fir.test.cases.symbols.dropBackingPsi
import org.jetbrains.kotlin.analysis.api.fir.test.cases.symbols.hasBuiltFirSymbol
import org.jetbrains.kotlin.analysis.api.renderer.render
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.utils.getNameWithPositionString
import org.jetbrains.kotlin.analysis.test.framework.utils.ignoreExceptionIfIgnoreDirectivePresent
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.types.Variance

abstract class AbstractDeclarationReturnTypeTest : AbstractAnalysisApiBasedTest() {
    private object Directives : SimpleDirectivesContainer() {
        val IGNORE_DECLARATION_RETURN_TYPE by stringDirective("Temporary disable test until the issue is fixed")
    }

    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + Directives

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        var actual: String? = null
        testServices.moduleStructure.allDirectives.ignoreExceptionIfIgnoreDirectivePresent(Directives.IGNORE_DECLARATION_RETURN_TYPE) {
            actual = render(mainFile, testServices)
        }

        // The rendering failed as the directive expects
        val rendered = actual ?: return
        testServices.assertions.assertEqualsToTestOutputFile(rendered)
    }

    private fun render(mainFile: KtFile, testServices: TestServices): String {
        return copyAwareAnalyzeForTest(mainFile) { contextFile ->
            buildString {
                contextFile.accept(object : KtTreeVisitor<Int>() {
                    override fun visitDeclaration(declaration: KtDeclaration, indent: Int): Void? {
                        if (declaration is KtTypeParameter) return null

                        // Enum entries are class-like declarations with a return type
                        if (declaration is KtClassLikeDeclaration && declaration !is KtEnumEntry) {
                            append(" ".repeat(indent))
                            appendLine(declaration.getNameWithPositionString())
                        } else if (declaration is KtDeclarationWithReturnType) {
                            val returnType = declaration.returnType.render(position = Variance.INVARIANT)
                            append(" ".repeat(indent))
                            append(declaration.getNameWithPositionString())
                            append(" : ")
                            append(returnType)

                            // Function type parameters have no symbol
                            val symbol = if (declaration is KtParameter && declaration.isFunctionTypeParameter) null else declaration.symbol
                            if (symbol is KaCallableSymbol) {
                                val symbolReturnType = symbol.returnType.render(position = Variance.INVARIANT)
                                if (symbolReturnType != returnType) {
                                    append(" (symbol: $symbolReturnType)")
                                }

                                if (!symbol.hasBuiltFirSymbol) {
                                    append(" (by PSI)")
                                }

                                // The symbol may infer its return type from PSI, so check that it is consistent with the FIR-based one
                                symbol.dropBackingPsi()
                                testServices.assertions.assertEquals(
                                    expected = symbol.returnType.render(position = Variance.INVARIANT),
                                    actual = symbolReturnType,
                                ) {
                                    "The return type of ${declaration.getNameWithPositionString()} must be the same without the backing PSI"
                                }
                            }

                            appendLine()
                        }

                        return super.visitDeclaration(declaration, indent + 2)
                    }

                    // Function literals are not visited as declarations by default
                    override fun visitLambdaExpression(expression: KtLambdaExpression, indent: Int): Void? {
                        return visitDeclaration(expression.functionLiteral, indent)
                    }
                }, 0)
            }
        }
    }
}
