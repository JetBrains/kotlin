/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer.Severity
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.compilationErrorMessage
import kotlin.test.Test
import kotlin.test.assertEquals

class CompilationErrorMessageTest {

    private fun error(message: String) = CompilerDiagnostic(Severity.ERROR, message, location = null, diagnosticId = null)

    @Test
    fun `single error message is used as is`() {
        assertEquals("only error", compilationErrorMessage(listOf(error("only error"))))
    }

    @Test
    fun `multiple error messages are combined under a header`() {
        assertEquals(
            """
            Multiple Kotlin compilation errors:
            warnings found and -Werror specified
            'fun old(): Unit' is deprecated.
            """.trimIndent(),
            compilationErrorMessage(
                listOf(
                    error("warnings found and -Werror specified"),
                    error("'fun old(): Unit' is deprecated."),
                )
            )
        )
    }
}
