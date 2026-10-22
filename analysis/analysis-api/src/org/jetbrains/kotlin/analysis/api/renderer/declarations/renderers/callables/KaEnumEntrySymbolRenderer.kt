/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations.renderers.callables

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.renderer.declarations.KaDeclarationRenderer
import org.jetbrains.kotlin.analysis.api.renderer.declarations.renderAnnotationsModifiersAndContextParameters
import org.jetbrains.kotlin.analysis.api.symbols.KaEnumEntrySymbol
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter

/**
 * Renders a [KaEnumEntrySymbol].
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaSpi
@KaExperimentalApi
public interface KaEnumEntrySymbolRenderer {
    public fun renderSymbol(
        analysisSession: KaSession,
        symbol: KaEnumEntrySymbol,
        declarationRenderer: KaDeclarationRenderer,
        printer: PrettyPrinter,
    )

    @KaExperimentalApi
    public object AS_SOURCE : KaEnumEntrySymbolRenderer {
        override fun renderSymbol(
            analysisSession: KaSession,
            symbol: KaEnumEntrySymbol,
            declarationRenderer: KaDeclarationRenderer,
            printer: PrettyPrinter,
        ): Unit = printer {
            " ".separated(
                { renderAnnotationsModifiersAndContextParameters(analysisSession, symbol, declarationRenderer, printer) },
                { declarationRenderer.nameRenderer.renderName(analysisSession, symbol, declarationRenderer, printer) },
                {
                    symbol.initializer?.let {
                        declarationRenderer.classifierBodyRenderer.renderBody(
                            analysisSession,
                            it,
                            declarationRenderer,
                            printer
                        )
                    }
                },
            )
        }
    }
}
