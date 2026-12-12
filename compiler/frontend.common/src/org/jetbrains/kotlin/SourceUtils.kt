/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.util.OperatorNameConventions

/**
 * Marks an API that returns a meaningful result only for PSI-based sources.
 * It's only acceptable for auxiliary purposes, e.g., for a more detailed message of an internal error.
 */
@RequiresOptIn("This API works only for PSI-based sources. Prefer a parse tree agnostic API if possible.")
annotation class PsiSpecificApi

fun sourceKindForIncOrDec(operation: Name, isPrefix: Boolean) = when (operation) {
    OperatorNameConventions.INC -> if (isPrefix) {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PrefixInc()
    } else {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PostfixInc()
    }
    OperatorNameConventions.DEC -> if (isPrefix) {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PrefixDec()
    } else {
        KtFakeSourceElementKind.DesugaredIncrementOrDecrement.PostfixDec()
    }
    else -> error("Unexpected operator: ${operation.identifier}")
}
