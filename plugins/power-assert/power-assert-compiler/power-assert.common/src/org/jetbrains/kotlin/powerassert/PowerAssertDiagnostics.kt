/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.powerassert

import org.jetbrains.kotlin.diagnostics.*
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.TO_STRING
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.name.FqName

object PowerAssertDiagnostics : KtDiagnosticsContainer() {
    override fun getRendererFactory(): BaseDiagnosticRendererFactory = PowerAssertRenderFactory

    // ===== ERRORS ===== //

    val POWER_ASSERT_ILLEGAL_EXPLANATION_ACCESS by error0()
    val POWER_ASSERT_ILLEGAL_OVERRIDE by error0()
    val POWER_ASSERT_ILLEGAL_ACTUAL by error0()

    // ===== WARNINGS ===== //

    val POWER_ASSERT_RUNTIME_UNAVAILABLE by warning0()
    val POWER_ASSERT_FUNCTION_NOT_TRANSFORMED: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<FqName> by warning1<FqName>()
    val POWER_ASSERT_CAPABLE_OVERLOAD_MISSING: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory3<FqName, String, String> by warning3<FqName, String, String>()

    // ===== INFOS ===== //

    val POWER_ASSERT_CONSTANT by DiagnosticFactory0DelegateProvider(
        Severity.INFO, PositioningStrategyKinds.DEFAULT, this
    )
}

object PowerAssertRenderFactory : BaseDiagnosticRendererFactory() {
    override val MAP: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("Power-Assert") { map ->
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_ILLEGAL_EXPLANATION_ACCESS,
            message = "'PowerAssert.explanation' can only be accessed from within a function annotated with '@PowerAssert'.",
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_ILLEGAL_OVERRIDE,
            message = "'PowerAssert' annotation is not allowed on an overriding function unless the base function is annotated.",
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_ILLEGAL_ACTUAL,
            message = "'PowerAssert' annotation is not allowed on an 'actual' function unless the corresponding 'expect' function is annotated.",
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_RUNTIME_UNAVAILABLE,
            message = "Cannot transform function call because the Power-Assert runtime library is not available.",
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_FUNCTION_NOT_TRANSFORMED,
            message = "Called function ''{0}'' was not compiled with the Power-Assert compiler plugin.",
            TO_STRING,
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_CAPABLE_OVERLOAD_MISSING,
            message = """
                Unable to find overload of function ''{0}'' for Power-Assert transformation callable as:
                 - {0}({1}String)
                 - {0}({1}() -> String)
                 - {0}({2}String)
                 - {0}({2}() -> String)
            """.trimIndent(),
            TO_STRING, TO_STRING, TO_STRING,
        )
        map.put(
            factory = PowerAssertDiagnostics.POWER_ASSERT_CONSTANT,
            message = "Expression is constant and will not be transformed by Power-Assert.",
        )
    }
}
