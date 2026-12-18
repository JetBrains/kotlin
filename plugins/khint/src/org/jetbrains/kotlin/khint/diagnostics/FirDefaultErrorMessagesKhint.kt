/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint.diagnostics

import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.TO_STRING
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.khint.diagnostics.FirErrorsKhint.WHAT_TO_DO
import org.jetbrains.kotlin.khint.diagnostics.FirErrorsKhint.WHAT_TO_IMPORT

object FirDefaultErrorMessagesKhint : BaseDiagnosticRendererFactory() {
    override val MAP by KtDiagnosticFactoryToRendererMap("Khint") { map ->
        // The text of the hint is built in 'HintFinder'.
        map.put(WHAT_TO_DO, "Hint: {0}", TO_STRING)
        map.put(WHAT_TO_IMPORT, "Hint: {0}", TO_STRING)
    }
}
