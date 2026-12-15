/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.codebaseTest

import org.jetbrains.kotlin.AbstractAnalysisApiPublicDeclarationMarkersTest
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.KT_IMPLEMENTATION_DETAIL_ANNOTATION
import org.jetbrains.kotlin.AnalysisApiNonPublicMarkers.PSI_NON_PUBLIC_MARKER_ANNOTATIONS
import org.jetbrains.kotlin.psi.KtDeclaration
import org.junit.jupiter.api.Test

/**
 * Verifies that every public declaration in `analysis/decompiled/decompiler/src` is marked with one of the Kotlin PSI markers. Suggests
 * `@KtImplementationDetail` for unmarked declarations.
 *
 * See [AbstractAnalysisApiPublicDeclarationMarkersTest] for the precise rules and rationale.
 */
class DecompilerPublicDeclarationMarkersTest : AbstractAnalysisApiPublicDeclarationMarkersTest() {
    @Test
    fun testPublicDeclarationMarkers() = doTest()

    override val sourceDirectories: List<SourceDirectory.ForValidation> =
        listOf(SourceDirectory.ForValidation(sourcePaths = listOf("src")))

    override val nonPublicMarkers: Set<String>
        get() = PSI_NON_PUBLIC_MARKER_ANNOTATIONS

    override fun suggestedAnnotation(declaration: KtDeclaration): String = KT_IMPLEMENTATION_DETAIL_ANNOTATION
}
