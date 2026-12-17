/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.BodyLoweringPass
import org.jetbrains.kotlin.backend.common.ir.PreSerializationSymbols
import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.lower.LateinitLowering
import org.jetbrains.kotlin.backend.common.lower.SharedVariablesLowering
import org.jetbrains.kotlin.backend.common.lower.UpgradeCallableReferences
import org.jetbrains.kotlin.backend.common.lower.inline.LocalClassesInInlineLambdasLowering
import org.jetbrains.kotlin.backend.konan.NativeLoweringContext
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.inline.InlineFunctionResolverReplacingCoroutineIntrinsics
import org.jetbrains.kotlin.backend.common.InlineMode
import org.jetbrains.kotlin.ir.inline.OuterThisInInlineFunctionsSpecialAccessorLowering
import org.jetbrains.kotlin.ir.inline.SyntheticAccessorLowering

internal class NativeInlineFunctionResolver(
        context: NativeLoweringContext,
        inlineMode: InlineMode,
) : InlineFunctionResolverReplacingCoroutineIntrinsics<NativeLoweringContext>(context, inlineMode)

// Inline functions loaded for 2-nd stage inlining that come from cached Klibs are not included in the module lowerings
// (as cached Klibs are not lowered), so they need to undergo the pre-inliner lowerings separately.
internal fun lowerCachedInlineFunction(context: NativeLoweringContext, function: IrSimpleFunction) {
    if (function.body == null) return

    UpgradeCallableReferences(context).lower(function)

    NativeAssertionWrapperLowering(context).lower(function)

    LateinitLowering(context).run { function.runOnAllBodies { lower(it) }}

    SharedVariablesLowering(context).lower(function)

    LocalClassesInInlineLambdasLowering(context).lower(function)

    ArrayConstructorLowering(context).lower(function)

    NativePrivateFunctionInlining(context).lower(function)

    OuterThisInInlineFunctionsSpecialAccessorLowering(context).lowerWithoutAddingAccessorsToParents(function)
    SyntheticAccessorLowering(context).lowerWithoutAddingAccessorsToParents(function)
}

private inline fun IrFunction.runOnAllBodies(fn: (IrBody) -> Unit) {
    body?.let { fn(it) }
    for (p in parameters) {
        p.defaultValue?.let { fn(it) }
    }
}

private fun BodyLoweringPass.lower(function: IrFunction) {
    function.runOnAllBodies { lower(it, function)}
}
