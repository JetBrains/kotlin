/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.objcexport.analysisApiUtils

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.export.utilities.getPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaPropertySetterSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.allOverriddenSymbols

/**
 * Check that given [descriptor] is a so-called "base method", i.e. method
 * that doesn't override anything in a generated Objective-C interface.
 * Note that it does not mean that it has no "override" keyword.
 * Consider example:
 * ```kotlin
 * private interface I {
 *     fun f()
 * }
 *
 * class C : I {
 *     override fun f() {}
 * }
 * ```
 * Interface `I` is not exposed to the generated header, so C#f is considered to be a base method even though it has an "override" keyword.
 */
context(session: KaSession)
fun isObjCBaseCallable(symbol: KaCallableSymbol): Boolean {
    if (symbol is KaPropertySetterSymbol) {
        return getPropertySymbol(symbol).allOverriddenSymbols.none { overriddenSymbol ->
            (overriddenSymbol as? KaPropertySymbol)?.setter != null && isVisibleInObjC(overriddenSymbol)
        }
    }
    return symbol.allOverriddenSymbols.none { overriddenSymbol ->
        isVisibleInObjC(overriddenSymbol)
    }
}
