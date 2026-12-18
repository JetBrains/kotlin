/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint.diagnostics

import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.IMPORT_LAST_NAME
import org.jetbrains.kotlin.diagnostics.error1
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory

object FirErrorsKhint : KtDiagnosticsContainer() {
    /**
     * The hint for the built-in error at the same position, see `plugins/khint/DESIGN.md`.
     *
     * It is an error, because warnings are not reported for a file that has errors. The name sorts after
     * `UNRESOLVED_REFERENCE` and the other resolution errors: diagnostics at one position are printed in the order of their names.
     */
    val WHAT_TO_DO by error1<String>()

    /** [WHAT_TO_DO] for an import directive: it has to be on the name that did not resolve, as `UNRESOLVED_IMPORT` is. */
    val WHAT_TO_IMPORT by error1<String>(IMPORT_LAST_NAME)

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = FirDefaultErrorMessagesKhint
}
