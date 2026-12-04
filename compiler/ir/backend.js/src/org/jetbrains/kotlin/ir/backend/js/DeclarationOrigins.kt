/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOriginImpl

object JsLoweredDeclarationOrigin {
    val JS_INTRINSICS_STUB: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val JS_CLOSURE_BOX_CLASS_DECLARATION: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val BRIDGE_WITH_STABLE_NAME: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val BRIDGE_WITHOUT_STABLE_NAME: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val BRIDGE_PROPERTY_ACCESSOR: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val OBJECT_GET_INSTANCE_FUNCTION: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val JS_SUPER_CONTEXT_PARAMETER: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val JS_SHADOWED_DEFAULT_PARAMETER: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val ENUM_GET_INSTANCE_FUNCTION: IrDeclarationOrigin by IrDeclarationOriginImpl.Regular

    fun isBridgeDeclarationOrigin(origin: IrDeclarationOrigin) = when (origin) {
        BRIDGE_WITH_STABLE_NAME -> true
        BRIDGE_WITHOUT_STABLE_NAME -> true
        BRIDGE_PROPERTY_ACCESSOR -> true
        else -> false
    }
}
