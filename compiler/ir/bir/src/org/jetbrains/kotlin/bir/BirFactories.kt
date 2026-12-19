/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.name.Name

// Factory functions for new elements. Their parameters follow the IR functions of the same names without the `Bir` prefix.

fun BirCallImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    symbol: BirSimpleFunctionSymbol,
    typeArgumentsCount: Int = symbol.owner.typeParameters.size,
    origin: IrStatementOrigin? = null,
    superQualifierSymbol: BirClassSymbol? = null,
): BirCallImpl = BirCallImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.symbol = symbol
    this.origin = origin
    this.superQualifierSymbol = superQualifierSymbol
    repeat(typeArgumentsCount) { typeArguments.add(null) }
    repeat(symbol.owner.parameters.size) { arguments.add(null) }
}

fun BirConstImpl(startOffset: Int, endOffset: Int, type: IrType, kind: IrConstKind, value: Any?): BirConstImpl =
    BirConstImpl().apply {
        initOffsets(startOffset, endOffset)
        this.type = type
        this.kind = kind
        this.value = value
    }

fun BirTypeOperatorCallImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    operator: IrTypeOperator,
    typeOperand: IrType,
    argument: BirExpression,
): BirTypeOperatorCallImpl = BirTypeOperatorCallImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.operator = operator
    this.typeOperand = typeOperand
    this.argument = argument
}

fun BirGetValueImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    symbol: BirValueSymbol,
    origin: IrStatementOrigin? = null,
): BirGetValueImpl = BirGetValueImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.symbol = symbol
    this.origin = origin
}

fun BirBlockImpl(startOffset: Int, endOffset: Int, type: IrType, origin: IrStatementOrigin? = null): BirBlockImpl =
    BirBlockImpl().apply {
        initOffsets(startOffset, endOffset)
        this.type = type
        this.origin = origin
    }

fun BirCompositeImpl(startOffset: Int, endOffset: Int, type: IrType, origin: IrStatementOrigin? = null): BirCompositeImpl =
    BirCompositeImpl().apply {
        initOffsets(startOffset, endOffset)
        this.type = type
        this.origin = origin
    }

fun BirWhenImpl(startOffset: Int, endOffset: Int, type: IrType, origin: IrStatementOrigin? = null): BirWhenImpl =
    BirWhenImpl().apply {
        initOffsets(startOffset, endOffset)
        this.type = type
        this.origin = origin
    }

fun BirBranchImpl(startOffset: Int, endOffset: Int, condition: BirExpression, result: BirExpression): BirBranchImpl =
    BirBranchImpl().apply {
        initOffsets(startOffset, endOffset)
        this.condition = condition
        this.result = result
    }

fun BirElseBranchImpl(startOffset: Int, endOffset: Int, condition: BirExpression, result: BirExpression): BirElseBranchImpl =
    BirElseBranchImpl().apply {
        initOffsets(startOffset, endOffset)
        this.condition = condition
        this.result = result
    }

fun BirVariableImpl(
    startOffset: Int,
    endOffset: Int,
    origin: IrDeclarationOrigin,
    name: Name,
    type: IrType,
    isVar: Boolean,
    isConst: Boolean = false,
    isLateinit: Boolean = false,
): BirVariableImpl = BirVariableImpl().apply {
    initOffsets(startOffset, endOffset)
    markFilled()
    this.origin = origin
    this.name = name
    this.type = type
    this.isVar = isVar
    this.isConst = isConst
    this.isLateinit = isLateinit
}

fun BirBlockBodyImpl(startOffset: Int, endOffset: Int): BirBlockBodyImpl =
    BirBlockBodyImpl().apply { initOffsets(startOffset, endOffset) }

fun BirReturnImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    returnTargetSymbol: BirReturnTargetSymbol,
    value: BirExpression,
): BirReturnImpl = BirReturnImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.returnTargetSymbol = returnTargetSymbol
    this.value = value
}

fun BirDelegatingConstructorCallImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    symbol: BirConstructorSymbol,
    typeArgumentsCount: Int,
): BirDelegatingConstructorCallImpl = BirDelegatingConstructorCallImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.symbol = symbol
    repeat(typeArgumentsCount) { typeArguments.add(null) }
    repeat(symbol.owner.parameters.size) { arguments.add(null) }
}

fun BirConstructorCallImpl(
    startOffset: Int,
    endOffset: Int,
    type: IrType,
    symbol: BirConstructorSymbol,
    typeArgumentsCount: Int,
    constructorTypeArgumentsCount: Int,
    origin: IrStatementOrigin? = null,
): BirConstructorCallImpl = BirConstructorCallImpl().apply {
    initOffsets(startOffset, endOffset)
    this.type = type
    this.symbol = symbol
    this.origin = origin
    this.constructorTypeArgumentsCount = constructorTypeArgumentsCount
    this.source = org.jetbrains.kotlin.descriptors.SourceElement.NO_SOURCE
    repeat(typeArgumentsCount) { typeArguments.add(null) }
    repeat(symbol.owner.parameters.size) { arguments.add(null) }
}

fun BirGetFieldImpl(
    startOffset: Int,
    endOffset: Int,
    symbol: BirFieldSymbol,
    type: IrType,
    receiver: BirExpression? = null,
    origin: IrStatementOrigin? = null,
    superQualifierSymbol: BirClassSymbol? = null,
): BirGetFieldImpl = BirGetFieldImpl().apply {
    initOffsets(startOffset, endOffset)
    this.symbol = symbol
    this.type = type
    this.receiver = receiver
    this.origin = origin
    this.superQualifierSymbol = superQualifierSymbol
}

fun BirSetFieldImpl(
    startOffset: Int,
    endOffset: Int,
    symbol: BirFieldSymbol,
    receiver: BirExpression?,
    value: BirExpression,
    type: IrType,
    origin: IrStatementOrigin? = null,
    superQualifierSymbol: BirClassSymbol? = null,
): BirSetFieldImpl = BirSetFieldImpl().apply {
    initOffsets(startOffset, endOffset)
    this.symbol = symbol
    this.type = type
    this.receiver = receiver
    this.value = value
    this.origin = origin
    this.superQualifierSymbol = superQualifierSymbol
}

fun BirExpressionBodyImpl(startOffset: Int, endOffset: Int, expression: BirExpression): BirExpressionBodyImpl =
    BirExpressionBodyImpl().apply {
        initOffsets(startOffset, endOffset)
        this.expression = expression
    }

fun BirErrorExpressionImpl(startOffset: Int, endOffset: Int, type: IrType, description: String): BirErrorExpressionImpl =
    BirErrorExpressionImpl().apply {
        initOffsets(startOffset, endOffset)
        this.type = type
        this.description = description
    }
