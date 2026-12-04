/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.backend.js.JsIrBackendContext
import org.jetbrains.kotlin.ir.backend.js.ir.JsIrBuilder
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * Uses `undefined` as the sentinel of an unassigned `lateinit val`: replaces calls of `getUninitializedSentinelObject` with it and removes
 * the stores of the sentinel from constructors and field initializers, because a field that was never assigned already reads as
 * `undefined`.
 *
 * TODO(KT-90717): Temporary. The JS backend is expected to decide how it represents the sentinel.
 */
class JsLateinitValSentinelLowering(private val context: JsIrBackendContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        irFile.transformChildrenVoid(
            object : IrElementTransformerVoid() {
                override fun visitConstructor(declaration: IrConstructor): IrStatement {
                    (declaration.body as? IrBlockBody)?.statements?.removeAll { it is IrSetField && it.value.isSentinelCall() }
                    return super.visitConstructor(declaration)
                }

                override fun visitField(declaration: IrField): IrStatement {
                    if (declaration.initializer?.expression?.isSentinelCall() == true) declaration.initializer = null
                    return super.visitField(declaration)
                }

                override fun visitCall(expression: IrCall): IrExpression {
                    if (!expression.isSentinelCall()) return super.visitCall(expression)
                    val voidGetter = context.symbols.void.owner.getter!!
                    return JsIrBuilder.buildCall(voidGetter.symbol, voidGetter.returnType)
                }
            }
        )
    }

    private fun IrExpression.isSentinelCall(): Boolean =
        this is IrCall && symbol == context.symbols.getUninitializedSentinelObject
}
