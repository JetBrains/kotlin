/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.validation.checkers.declaration

import org.jetbrains.kotlin.descriptors.FullValueClassRepresentation
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind
import org.jetbrains.kotlin.ir.validation.checkers.IrElementChecker
import org.jetbrains.kotlin.ir.validation.checkers.context.CheckerContext

/**
 * Checks that [IrClass.valueClassRepresentation] corresponds to [IrClass.valueClassKind].
 */
object IrClassValueClassRepresentationChecker : IrElementChecker<IrClass>(IrClass::class) {
    override fun check(element: IrClass, context: CheckerContext) {
        val representation = element.valueClassRepresentation
        // An expect value class without a primary constructor has no representation.
        if (element.isExpect && representation == null) return

        val isConsistent = when (element.valueClassKind) {
            IrValueClassKind.REGULAR -> representation == null
            IrValueClassKind.INLINE -> representation is InlineClassRepresentation
            IrValueClassKind.FULL -> representation is FullValueClassRepresentation
        }
        if (!isConsistent) {
            context.error(
                element,
                "IrClass with valueClassKind=${element.valueClassKind} has inconsistent valueClassRepresentation: " +
                        (representation?.let { it::class.simpleName } ?: "null")
            )
        }
    }
}
