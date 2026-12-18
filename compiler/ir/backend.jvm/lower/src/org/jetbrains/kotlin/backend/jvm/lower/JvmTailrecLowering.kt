/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.TailrecCheckerLowering
import org.jetbrains.kotlin.backend.common.lower.TailrecLowering
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.JvmLoweringTrigger
import org.jetbrains.kotlin.backend.jvm.ir.defaultValue
import org.jetbrains.kotlin.backend.jvm.shouldSkipByAbsenceOfTriggers
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.types.IrType

internal class JvmTailrecLowering(context: JvmBackendContext) : TailrecLowering(context) {
    override fun lower(irFile: IrFile) {
        if (irFile.shouldSkipByAbsenceOfTriggers(context, JvmLoweringTrigger.TAILREC_FUNCTION)) return
        super.lower(irFile)
    }

    override fun followRichFunctionReference(reference: IrRichFunctionReference): Boolean =
        reference.origin == IrStatementOrigin.INLINE_LAMBDA

    override fun nullConst(startOffset: Int, endOffset: Int, type: IrType): IrExpression =
        type.defaultValue(startOffset, endOffset, context as JvmBackendContext)
}

internal class JvmTailrecCheckerLowering(context: JvmBackendContext) : TailrecCheckerLowering<JvmBackendContext>(context) {
    override fun lower(irFile: IrFile) {
        if (irFile.shouldSkipByAbsenceOfTriggers(context, JvmLoweringTrigger.TAILREC_FUNCTION)) return
        super.lower(irFile)
    }

    override fun followRichFunctionReference(reference: IrRichFunctionReference): Boolean =
        // this condition mimics one in JvmTailrecLowering.followRichFunctionReference()
        reference.origin == IrStatementOrigin.INLINE_LAMBDA
}
