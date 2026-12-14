/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.containingDeclarationProvider

import org.jetbrains.kotlin.analysis.api.symbols.KaPackageSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingSymbol
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions

abstract class AbstractContainingSymbolByFileTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val actualString = copyAwareAnalyzeForTest(mainFile) { contextFile ->
            @Suppress("DEPRECATION")
            val containingSymbolString = when (val containingSymbol = contextFile.symbol.containingSymbol) {
                is KaPackageSymbol -> "package " + containingSymbol.fqName.asString().ifEmpty { "<root>" }
                null -> "null"
                else -> containingSymbol.toString()
            }

            buildString {
                append("File: ").appendLine(contextFile.name)
                append("Containing symbol: ").append(containingSymbolString)
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actualString)
    }
}
