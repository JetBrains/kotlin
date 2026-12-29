/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations.bodies

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.renderer.declarations.KaDeclarationRenderer
import org.jetbrains.kotlin.analysis.api.symbols.KaScriptSymbol
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter

/**
 * Renders the initializer of a script, i.e., its top-level statements.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaSpi
@KaExperimentalApi
public interface KaScriptInitializerRenderer {
    public fun renderInitializer(
        analysisSession: KaSession,
        symbol: KaScriptSymbol,
        declarationRenderer: KaDeclarationRenderer,
        printer: PrettyPrinter,
    )

    @KaExperimentalApi
    public object NO_INITIALIZER : KaScriptInitializerRenderer {
        override fun renderInitializer(
            analysisSession: KaSession,
            symbol: KaScriptSymbol,
            declarationRenderer: KaDeclarationRenderer,
            printer: PrettyPrinter
        ) {}
    }
}
