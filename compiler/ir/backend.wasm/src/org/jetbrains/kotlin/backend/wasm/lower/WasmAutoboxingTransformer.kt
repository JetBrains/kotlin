/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.lower

import org.jetbrains.kotlin.backend.wasm.WasmBackendContext
import org.jetbrains.kotlin.ir.backend.js.lower.AutoboxingTransformer
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isUnit

class WasmAutoboxingTransformer(ctx: WasmBackendContext) : AutoboxingTransformer(ctx) {
    private val voidType = ctx.wasmSymbols.voidType
    private val consumeAnyIntoVoid = ctx.wasmSymbols.consumeAnyIntoVoid
    private val createBoxIntrinsic = ctx.wasmSymbols.createBoxIntrinsic

    override fun useExpressionAsType(expression: IrExpression, actualType: IrType, expectedType: IrType): IrExpression = when {
        expectedType == voidType -> expression
        // Codegen for the call owner already pushes `Unit` instance after the call - no need to materialize it here again.
        expression is IrCall && actualType.isUnit() -> expression
        else -> super.useExpressionAsType(expression, actualType, expectedType)
    }

    override fun visitCall(expression: IrCall): IrExpression {
        if (expression.symbol == consumeAnyIntoVoid ||
            expression.symbol == createBoxIntrinsic
        ) {
            expression.apply { transformChildrenVoid() }
            return expression
        }

        val handledCall = super.visitCall(expression)
        if (handledCall !is IrCall) return handledCall
        return expression.useAs(expression.type)
    }
}
