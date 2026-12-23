/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.lower.LateinitLowering
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.backend.js.ir.JsIrBuilder
import org.jetbrains.kotlin.ir.builders.IrBuilderWithScope
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSetField

/**
 * Uses `undefined` as the sentinel of an unassigned `lateinit val`. A field that was never assigned already reads as `undefined`, so
 * the sentinel is never stored.
 *
 * A `lateinit val` that was lowered on the first stage calls `getUninitializedSentinelObject` and stores its result in constructors and
 * field initializers. These calls are replaced with `undefined` and the stores are removed.
 */
class JsLateinitLowering(private val context: JsIrBackendContext) : LateinitLowering(context) {
    override fun initializeWithSentinel(property: IrProperty, backingField: IrField) {}

    override fun IrBuilderWithScope.irLateinitValSentinel(): IrExpression = undefined()

    override fun visitConstructor(declaration: IrConstructor): IrStatement {
        (declaration.body as? IrBlockBody)?.statements?.removeAll { it is IrSetField && it.value.isSentinelCall() }
        return super.visitConstructor(declaration)
    }

    override fun visitField(declaration: IrField): IrStatement {
        if (declaration.initializer?.expression?.isSentinelCall() == true) declaration.initializer = null
        return super.visitField(declaration)
    }

    override fun visitCall(expression: IrCall): IrExpression {
        if (expression.isSentinelCall()) return undefined()
        return super.visitCall(expression)
    }

    private fun undefined(): IrExpression {
        val voidGetter = context.symbols.void.owner.getter!!
        return JsIrBuilder.buildCall(voidGetter.symbol, voidGetter.returnType)
    }

    private fun IrExpression.isSentinelCall(): Boolean =
        this is IrCall && symbol == context.symbols.getUninitializedSentinelObject
}
