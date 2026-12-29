/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js.utils

import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.js.backend.ast.JsName
import org.jetbrains.kotlin.js.backend.ast.JsNameRef

interface IrNamer {
    fun getNameForMemberFunction(function: IrSimpleFunction): JsName
    fun getNameForMemberField(field: IrField): JsName
    fun getNameForStaticDeclaration(declaration: IrDeclarationWithName): JsName
    fun getNameForStaticFunction(function: IrSimpleFunction): JsName
    fun getNameForField(field: IrField): JsName
    fun getNameForConstructor(constructor: IrConstructor): JsName
    fun getNameForClass(klass: IrClass): JsName
    fun getRefForExternalClass(klass: IrClass): JsNameRef
    fun getNameForProperty(property: IrProperty): JsName
}
