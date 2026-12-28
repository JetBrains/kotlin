/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.validation.checkers.declaration

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind
import org.jetbrains.kotlin.ir.validation.checkers.IrElementChecker
import org.jetbrains.kotlin.ir.validation.checkers.context.CheckerContext

object IrClassValueClassRepresentationChecker : IrElementChecker<IrClass>(IrClass::class) {
    override fun check(element: IrClass, context: CheckerContext) {
        // An expect inline class without a primary constructor has no representation.
        if (element.isExpect) return

        val valueClassKind = element.valueClassKind
        if (valueClassKind is IrValueClassKind.Inline && valueClassKind.representation == null) {
            context.error(element, "IrClass with valueClassKind=$valueClassKind has no representation")
        }
    }
}
