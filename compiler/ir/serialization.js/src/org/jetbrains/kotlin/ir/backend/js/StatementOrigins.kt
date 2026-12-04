/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.ir.declarations.IrDeclarationOriginImpl
import org.jetbrains.kotlin.ir.expressions.IrStatementOriginImpl

object JsStatementOrigins {
    val BIND_CALL: IrStatementOriginImpl by IrStatementOriginImpl
    val STATEMENT_ORIGIN_COROUTINE_IMPL = IrStatementOriginImpl("COROUTINE_IMPL")
    val SYNTHESIZED_STATEMENT: IrStatementOriginImpl by IrStatementOriginImpl
    val CALLABLE_REFERENCE_CREATE: IrStatementOriginImpl by IrStatementOriginImpl
    val CALLABLE_REFERENCE_INVOKE: IrStatementOriginImpl by IrStatementOriginImpl
    val EXPLICIT_INVOKE: IrStatementOriginImpl by IrStatementOriginImpl

    val FACTORY_ORIGIN: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular

    val COROUTINE_ROOT_LOOP: IrStatementOriginImpl by IrStatementOriginImpl
    val COROUTINE_SWITCH: IrStatementOriginImpl by IrStatementOriginImpl
    val CLASS_REFERENCE: IrStatementOriginImpl by IrStatementOriginImpl
    val IMPLEMENTATION_DELEGATION_CALL: IrStatementOriginImpl by IrStatementOriginImpl
}
