/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.LoweringContext
import org.jetbrains.kotlin.config.runLoweringsUnconditionally
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeAlias
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import java.util.EnumSet

internal enum class JvmLoweringTrigger {
    TAILREC_FUNCTION,
    SAM_CONVERSION,
    DELEGATED_PROPERTY,
    FOR_LOOP,
    IN_CALL,
    LATEINIT,
    ANNOTATED_TYPE_ALIAS,
    WHEN_BLOCK,
    IMPLICIT_NOT_NULL,
}

private var IrFile.loweringTriggers: Set<JvmLoweringTrigger>? by irAttribute(copyByDefault = false)

internal fun IrFile.shouldSkipByAbsenceOfTriggers(context: LoweringContext, trigger: JvmLoweringTrigger): Boolean =
    !context.configuration.runLoweringsUnconditionally && loweringTriggers?.contains(trigger) == false

internal class JvmLoweringTriggerCollector(private val context: JvmBackendContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        if (context.configuration.runLoweringsUnconditionally) return

        val visitor = TriggerCollectingVisitor()
        irFile.acceptChildrenVoid(visitor)
        irFile.loweringTriggers = visitor.triggers
    }
}

private class TriggerCollectingVisitor : IrVisitorVoid() {
    val triggers: EnumSet<JvmLoweringTrigger> = EnumSet.noneOf(JvmLoweringTrigger::class.java)

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        if (declaration.isTailrec) {
            triggers += JvmLoweringTrigger.TAILREC_FUNCTION
        }
        super.visitSimpleFunction(declaration)
    }

    override fun visitTypeOperator(expression: IrTypeOperatorCall) {
        if (expression.operator == IrTypeOperator.SAM_CONVERSION) {
            triggers += JvmLoweringTrigger.SAM_CONVERSION
        }
        if (expression.operator == IrTypeOperator.IMPLICIT_NOTNULL) {
            triggers += JvmLoweringTrigger.IMPLICIT_NOT_NULL
        }
        super.visitTypeOperator(expression)
    }

    override fun visitProperty(declaration: IrProperty) {
        if (declaration.isLateinit && !declaration.isFakeOverride) {
            triggers += JvmLoweringTrigger.LATEINIT
        }
        if (declaration.isDelegated && !declaration.isFakeOverride) {
            triggers += JvmLoweringTrigger.DELEGATED_PROPERTY
        }
        super.visitProperty(declaration)
    }

    override fun visitVariable(declaration: IrVariable) {
        if (declaration.isLateinit) {
            triggers += JvmLoweringTrigger.LATEINIT
        }
        super.visitVariable(declaration)
    }

    override fun visitTypeAlias(declaration: IrTypeAlias) {
        if (declaration.annotations.isNotEmpty()) {
            triggers += JvmLoweringTrigger.ANNOTATED_TYPE_ALIAS
        }
        super.visitTypeAlias(declaration)
    }

    override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
        triggers += JvmLoweringTrigger.DELEGATED_PROPERTY
        super.visitLocalDelegatedProperty(declaration)
    }

    override fun visitBlock(expression: IrBlock) {
        if (expression.origin == IrStatementOrigin.FOR_LOOP) {
            triggers += JvmLoweringTrigger.FOR_LOOP
        }
        if (expression.origin == IrStatementOrigin.WHEN) {
            triggers += JvmLoweringTrigger.WHEN_BLOCK
        }
        super.visitBlock(expression)
    }

    override fun visitCall(expression: IrCall) {
        val origin = expression.origin
        if (origin == IrStatementOrigin.IN || origin == IrStatementOrigin.NOT_IN) {
            triggers += JvmLoweringTrigger.IN_CALL
        }
        super.visitCall(expression)
    }
}
