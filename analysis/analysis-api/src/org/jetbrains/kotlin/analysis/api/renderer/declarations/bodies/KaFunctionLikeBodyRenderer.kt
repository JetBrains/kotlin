/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.renderer.declarations.bodies

import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.KaSpi
import org.jetbrains.kotlin.analysis.api.symbols.KaFunctionSymbol
import org.jetbrains.kotlin.analysis.utils.printer.PrettyPrinter

/**
 * Renders the body of a function-like declaration.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@KaSpi
@KaExperimentalApi
public interface KaFunctionLikeBodyRenderer {
    public fun renderBody(analysisSession: KaSession, symbol: KaFunctionSymbol, printer: PrettyPrinter)

    @KaExperimentalApi
    public object NO_BODY : KaFunctionLikeBodyRenderer {
        override fun renderBody(analysisSession: KaSession, symbol: KaFunctionSymbol, printer: PrettyPrinter) {}
    }
}
