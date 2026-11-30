/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.irFlag

var IrFunction.isCalledFromExportedInlineFunction: Boolean by irFlag(copyByDefault = false)

var IrClass.isConstructedFromExportedInlineFunctions: Boolean by irFlag(copyByDefault = false)

/**
 * Whether this function of a non-exported class is a fake override target of a function of an exported class.
 */
var IrFunction.isImplementationOfExportedFakeOverride: Boolean by irFlag(copyByDefault = false)

/**
 * Whether this non-exported interface is implemented by an exported class that can be inherited from:
 * an inheritor lists all the interfaces it implements in its own type info.
 */
var IrClass.isImplementedByExportedInheritableClass: Boolean by irFlag(copyByDefault = false)