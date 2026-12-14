/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.configuration

import org.jetbrains.kotlin.test.builders.TestConfigurationBuilderBase
import org.jetbrains.kotlin.test.directives.DiagnosticsDirectives.DIAGNOSTICS
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_DUMP
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.RENDER_SPECIFIC_FIR_DECLARATION_ATTRIBUTES

fun TestConfigurationBuilderBase<*, *>.commonCodegenConfiguration() {
    // Enables FIR dump for tests inside `compiler/testData/codegen/box/evaluate`
    forTestsMatching("compiler/testData/codegen/box(?:Jvm)?/evaluate/*") {
        defaultDirectives {
            +FIR_DUMP
            RENDER_SPECIFIC_FIR_DECLARATION_ATTRIBUTES with listOf("EvaluatedValue")
        }
    }
}

fun TestConfigurationBuilderBase<*, *>.defaultDiagnosticsDirectivesForCodegenTest(
    vararg additionalPatternsOfTestsWithWarnings: String,
) {
    val patternsOfTestsWithWarnings = listOf(
        "compiler/testData/codegen/box/diagnostics/functions/tailRecursion/*",
        "compiler/testData/diagnostics/*",
    ) + additionalPatternsOfTestsWithWarnings
    forTestsNotMatching(patternsOfTestsWithWarnings.reduce { patterns, pattern -> patterns or pattern }) {
        defaultDirectives {
            DIAGNOSTICS with "-warnings"
        }
    }
}
