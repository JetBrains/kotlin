/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.platform.codebaseTest

import org.jetbrains.kotlin.AbstractAnalysisApiPublicDeclarationMarkersTest
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KA_PLATFORM_INTERFACE
import org.jetbrains.kotlin.psi.KtDeclaration
import org.junit.jupiter.api.Test

/**
 * Verifies that every public declaration in `analysis/analysis-api-platform-interface/src` is marked. Suggests `@KaPlatformInterface`
 * for unmarked declarations.
 *
 * See [AbstractAnalysisApiPublicDeclarationMarkersTest] for the precise rules and rationale.
 */
class AnalysisApiPlatformInterfacePublicDeclarationMarkersTest : AbstractAnalysisApiPublicDeclarationMarkersTest() {
    @Test
    fun testPublicDeclarationMarkers() = doTest()

    override val sourceDirectories: List<SourceDirectory.ForValidation> =
        listOf(SourceDirectory.ForValidation(sourcePaths = listOf("src")))

    override fun suggestedAnnotation(declaration: KtDeclaration): String = "@$KA_PLATFORM_INTERFACE"
}
