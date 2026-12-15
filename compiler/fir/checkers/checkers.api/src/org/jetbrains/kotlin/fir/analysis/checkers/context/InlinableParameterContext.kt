/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.checkers.context

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.isInlinable
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol

class InlinableParameterContext(
    val inlineFunction: FirFunctionSymbol<*>,
    session: FirSession,
) {
    /**
     * Inlinable parameters of [inlineFunction].
     * Computed once per inline function instead of once per each checked expression in its body.
     */
    val inlinableParameters: List<FirValueParameterSymbol> by lazy(LazyThreadSafetyMode.NONE) {
        inlineFunction.valueParameterSymbols.filter { it.isInlinable(session) }
    }
}

fun createInlinableParameterContext(
    function: FirFunctionSymbol<*>,
    session: FirSession,
): InlinableParameterContext {
    return InlinableParameterContext(function, session)
}
