/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.lower

import org.jetbrains.kotlin.backend.common.ir.BackendKlibSymbols
import org.jetbrains.kotlin.backend.common.lower.SharedVariablesLowering
import org.jetbrains.kotlin.backend.common.lower.SharedVariablesPrimitiveBoxSpecializationLowering
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.wasm.WasmBackendContext
import org.jetbrains.kotlin.backend.wasm.utils.getMostDeepValueClassUnderlyingType
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.reinterpretCastIfNeededTo

/**
 * Replaces the usages of `SharedVariableBox<Int>` types with `SharedVariableBoxInt` to avoid double boxing for shared variables
 * of primitive types.
 */
@PhasePrerequisites(SharedVariablesLowering::class)
class WasmSharedVariablesPrimitiveBoxSpecializationLowering(
    private val context: WasmBackendContext,
    symbols: BackendKlibSymbols,
) : SharedVariablesPrimitiveBoxSpecializationLowering(context, symbols) {

    override fun getUnderlyingTypeFor(type: IrType): IrType =
        type.getMostDeepValueClassUnderlyingType(context, false)

    override fun castUnderlyingTypeIfNeeded(expression: IrExpression, type: IrType): IrExpression =
        expression.reinterpretCastIfNeededTo(type)
}
