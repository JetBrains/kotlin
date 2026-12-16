/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.test.checkers

import org.jetbrains.kotlin.analysis.low.level.api.fir.symbols.id.checkDeclarationSymbolIdRestoration
import org.jetbrains.kotlin.test.model.AfterAnalysisChecker
import org.jetbrains.kotlin.test.services.TestServices

/**
 * This checker ensures that the source-based symbol IDs of non-local declarations restore exactly their original symbols after analysis.
 * See [checkDeclarationSymbolIdRestoration] for more information.
 *
 * FIR files are checked in the state they were resolved to, or built fresh and checked as raw FIR if they haven't been resolved yet.
 */
class LLDeclarationSymbolIdRestorationChecker(testServices: TestServices) : AfterAnalysisChecker(testServices) {
    override fun check(thereWereFailures: Boolean) {
        // We ignore failed assertions, in the same way as `LLSymbolIdConstraintsChecker`: incorrect restoration could lead to
        // resolution problems, so it has a higher priority than the resolution test failure itself.

        checkAllFirFiles(testServices) { firFiles ->
            checkDeclarationSymbolIdRestoration(firFiles)
        }
    }
}
