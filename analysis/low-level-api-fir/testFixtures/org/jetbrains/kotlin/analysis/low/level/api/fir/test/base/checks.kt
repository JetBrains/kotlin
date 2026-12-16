/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.test.base

import org.jetbrains.kotlin.analysis.low.level.api.fir.test.checkers.LLDistinctSourceElementsChecker
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.checkers.LLSymbolIdConstraintsChecker
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.checkers.LLDeclarationSymbolIdRestorationChecker
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder

fun TestConfigurationBuilder.configureFirConsistencyChecks() {
    useAfterAnalysisCheckers(::LLDistinctSourceElementsChecker)
    useAfterAnalysisCheckers(::LLSymbolIdConstraintsChecker)
    useAfterAnalysisCheckers(::LLDeclarationSymbolIdRestorationChecker)
}
