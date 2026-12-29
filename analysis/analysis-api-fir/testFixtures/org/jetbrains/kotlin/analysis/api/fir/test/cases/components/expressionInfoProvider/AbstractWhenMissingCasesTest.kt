/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.components.expressionInfoProvider

import org.jetbrains.kotlin.analysis.api.components.computeMissingCases
import org.jetbrains.kotlin.analysis.api.expressions.KaWhenMissingCase
import org.jetbrains.kotlin.analysis.api.expressions.missingCases
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.analysis.test.framework.utils.executeOnPooledThreadInReadAction
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtWhenExpression
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.analysis.api.components.KaWhenMissingCase as KaLegacyWhenMissingCase

abstract class AbstractWhenMissingCasesTest : AbstractAnalysisApiBasedTest() {
    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val whenExpression = testServices.expressionMarkerProvider.getBottommostElementOfTypeAtCaret<KtWhenExpression>(mainFile)

        val actual = executeOnPooledThreadInReadAction {
            copyAwareAnalyzeForTest(whenExpression) { contextWhenExpression ->
                val missingCases = contextWhenExpression.missingCases.map { it.render() }

                @Suppress("DEPRECATION")
                val legacyMissingCases = contextWhenExpression.computeMissingCases().map { it.render() }
                testServices.assertions.assertEquals(missingCases, legacyMissingCases) {
                    "The legacy 'computeMissingCases' must report the same cases as 'missingCases'"
                }

                missingCases.joinToString(separator = "") { "$it\n" }
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }

    private fun KaWhenMissingCase.render(): String = when (this) {
        KaWhenMissingCase.NullCase -> "NullCase"
        is KaWhenMissingCase.BooleanCase -> "BooleanCase($value)"
        is KaWhenMissingCase.TypeCase -> "TypeCase(${renderType(classId, isObject, ownTypeParameterCount)})"
        is KaWhenMissingCase.EnumEntryCase -> "EnumEntryCase($callableId)"
        KaWhenMissingCase.UnknownCase -> "UnknownCase"
        else -> error("Unexpected missing case: $this")
    }

    @Suppress("DEPRECATION")
    private fun KaLegacyWhenMissingCase.render(): String = when (this) {
        is KaLegacyWhenMissingCase.ExpectTypeCase -> "ExpectTypeCase"
        KaLegacyWhenMissingCase.NullCase -> "NullCase"
        is KaLegacyWhenMissingCase.BooleanCase -> "BooleanCase($value)"
        is KaLegacyWhenMissingCase.TypeCase -> "TypeCase(${renderType(classId, isObject, ownTypeParameterCount)})"
        is KaLegacyWhenMissingCase.EnumEntryCase -> "EnumEntryCase($callableId)"
        KaLegacyWhenMissingCase.UnknownCase -> "UnknownCase"
    }

    private fun renderType(classId: ClassId, isObject: Boolean, ownTypeParameterCount: Int): String = buildString {
        if (isObject) append("object ")
        append(classId)
        if (ownTypeParameterCount > 0) {
            (0..<ownTypeParameterCount).joinTo(this, prefix = "<", postfix = ">") { "*" }
        }
    }
}
