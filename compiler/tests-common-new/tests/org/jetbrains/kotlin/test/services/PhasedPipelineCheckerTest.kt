/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PhasedPipelineCheckerTest {
    @Test
    fun `withRunPipelineTill sets the directives of the targeted phase in any accepted spelling`() {
        assertEquals(
            """
                // RUN_PIPELINE_TILL: FRONTEND
                // MODULE: a
                // RUN_PIPELINE_TILL: FRONTEND
                // MODULE: b
                // RUN_PIPELINE_TILL: FRONTEND
            """.trimIndent(),
            """
                // RUN_PIPELINE_TILL: CODEGEN
                // MODULE: a
                // RUN_PIPELINE_TILL:${"\t"}CODEGEN
                // MODULE: b
                // RUN_PIPELINE_TILL:   CODEGEN${" \t"}
            """.trimIndent().withRunPipelineTill(targetedPhase = TestPhase.CODEGEN, phase = TestPhase.FRONTEND),
        )
    }

    @Test
    fun `withRunPipelineTill keeps the directives of other phases and other spellings`() {
        val testData = """
            // RUN_PIPELINE_TILL: FIR2IR
            //RUN_PIPELINE_TILL: CODEGEN
              // RUN_PIPELINE_TILL: CODEGEN
            // RUN_PIPELINE_TILL: CODEGEN_
            fun foo() {} // RUN_PIPELINE_TILL: CODEGEN
        """.trimIndent()
        assertEquals(testData, testData.withRunPipelineTill(targetedPhase = TestPhase.CODEGEN, phase = TestPhase.FRONTEND))
    }
}
