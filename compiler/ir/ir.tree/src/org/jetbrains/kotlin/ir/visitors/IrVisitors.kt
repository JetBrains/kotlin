/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.visitors

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrElementBase

fun IrElement.acceptVoid(visitor: IrVisitorVoid) {
    // Cast to IrElementBase to avoid invokeinterface, which is slow.
    (this as IrElementBase).accept(visitor, null)
}

fun IrElement.acceptVoid(visitor: IrTypeVisitorVoid) {
    accept(visitor, null)
}

fun IrElement.acceptVoid(visitor: IrTypeTransformerVoid) {
    accept(visitor, null)
}

fun IrElement.acceptChildrenVoid(visitor: IrVisitorVoid) {
    // Cast to IrElementBase to avoid invokeinterface, which is slow.
    (this as IrElementBase).acceptChildren(visitor, null)
}

fun IrElement.acceptChildrenVoid(visitor: IrTypeVisitorVoid) {
    acceptChildren(visitor, null)
}

fun IrElement.acceptChildrenVoid(visitor: IrTypeTransformerVoid) {
    acceptChildren(visitor, null)
}
