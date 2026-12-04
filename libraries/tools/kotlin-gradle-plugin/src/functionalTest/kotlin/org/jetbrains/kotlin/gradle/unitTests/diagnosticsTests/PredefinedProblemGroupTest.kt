/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests.diagnosticsTests

import org.jetbrains.kotlin.gradle.plugin.diagnostics.DiagnosticGroup
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.PredefinedProblemGroup
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.defaultPredefinedProblemGroup
import kotlin.test.Test
import kotlin.test.assertEquals

class PredefinedProblemGroupTest {

    @Test
    fun `default predefined problem group is derived from the diagnostic group`() {
        assertEquals(PredefinedProblemGroup.BUILD_DEFINITION, DiagnosticGroup.KotlinDiagnosticGroup.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.BUILD_DEFINITION, DiagnosticGroup.Kgp.Default.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.BUILD_DEFINITION, DiagnosticGroup.Kgp.Misconfiguration.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.OTHERS_DEPRECATION, DiagnosticGroup.Kgp.Deprecation.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.BUILD_DEFINITION, DiagnosticGroup.Kgp.Experimental.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.COMPILATION_KOTLIN, DiagnosticGroup.Compiler.Default.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.COMPILATION_KOTLIN, DiagnosticGroup.Compiler.Error.defaultPredefinedProblemGroup)
        assertEquals(PredefinedProblemGroup.COMPILATION_KOTLIN, DiagnosticGroup.Compiler.Warning.defaultPredefinedProblemGroup)
    }

    @Test
    fun `diagnostic id uses the default predefined problem group when not specified`() {
        assertEquals(
            PredefinedProblemGroup.BUILD_DEFINITION,
            ToolingDiagnostic.ID("id", "name", DiagnosticGroup.Kgp.Misconfiguration).problemGroup
        )
        assertEquals(
            PredefinedProblemGroup.COMPILATION_KOTLIN,
            ToolingDiagnostic.ID("id", "name", DiagnosticGroup.Compiler.Warning).problemGroup
        )
    }

    @Test
    fun `diagnostic factory without explicit predefined problem group reports into build definition`() {
        assertEquals(
            PredefinedProblemGroup.BUILD_DEFINITION,
            KotlinToolingDiagnostics.NoKotlinTargetsDeclared("project", ":project").identifier.problemGroup
        )
    }

    @Test
    fun `diagnostic factory with explicit predefined problem group reports into it`() {
        assertEquals(
            PredefinedProblemGroup.DELIVERY_PUBLISHING,
            KotlinToolingDiagnostics.PomMisconfigured("description", "solution").identifier.problemGroup
        )
        assertEquals(
            PredefinedProblemGroup.PACKAGING_SIGNING,
            KotlinToolingDiagnostics.SigningMisconfigured("description", "solution").identifier.problemGroup
        )
    }
}
