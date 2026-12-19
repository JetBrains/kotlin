/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.name.Name

/**
 * Builds BIR expressions the way the IR builder functions of the same names build IR expressions.
 * A scope is not needed: the parent of a new declaration follows from the place it is put into.
 */
open class BirBuilder(
    val session: BirSession,
    val irBuiltIns: IrBuiltIns,
    var startOffset: Int,
    var endOffset: Int,
) {
    private var lastTemporaryIndex = 0

    fun at(element: BirElement): BirBuilder {
        startOffset = element.startOffset
        endOffset = element.endOffset
        return this
    }

    fun bir(symbol: IrSimpleFunctionSymbol): BirSimpleFunction = session.birOf(symbol.owner) as BirSimpleFunction

    fun irGet(variable: BirValueDeclaration, type: IrType = variable.type): BirGetValue =
        BirGetValueImpl(startOffset, endOffset, type, variable.symbol)

    fun irCall(callee: BirSimpleFunctionSymbol, type: IrType = callee.owner.returnType): BirCall =
        BirCallImpl(startOffset, endOffset, type, callee)

    fun irCall(callee: IrSimpleFunctionSymbol): BirCall = irCall(bir(callee))

    fun irCall(callee: IrSimpleFunctionSymbol, type: IrType): BirCall = irCall(bir(callee), type)

    fun irNull(type: IrType = irBuiltIns.nothingNType): BirConst =
        BirConstImpl(startOffset, endOffset, type, IrConstKind.Null, null)

    fun irString(value: String): BirConst = BirConstImpl(startOffset, endOffset, irBuiltIns.stringType, IrConstKind.String, value)

    fun irInt(value: Int, type: IrType = irBuiltIns.intType): BirConst =
        BirConstImpl(startOffset, endOffset, type, IrConstKind.Int, value)

    fun irBoolean(value: Boolean): BirConst = constBoolean(startOffset, endOffset, value)

    private fun constBoolean(startOffset: Int, endOffset: Int, value: Boolean): BirConst =
        BirConstImpl(startOffset, endOffset, irBuiltIns.booleanType, IrConstKind.Boolean, value)

    fun typeOperator(resultType: IrType, argument: BirExpression, operator: IrTypeOperator, typeOperand: IrType): BirTypeOperatorCall =
        BirTypeOperatorCallImpl(startOffset, endOffset, resultType, operator, typeOperand, argument)

    fun irIs(argument: BirExpression, type: IrType): BirTypeOperatorCall =
        typeOperator(irBuiltIns.booleanType, argument, IrTypeOperator.INSTANCEOF, type)

    fun irAs(argument: BirExpression, type: IrType): BirTypeOperatorCall =
        typeOperator(type, argument, IrTypeOperator.CAST, type)

    fun irImplicitCast(argument: BirExpression, type: IrType): BirTypeOperatorCall =
        typeOperator(type, argument, IrTypeOperator.IMPLICIT_CAST, type)

    private fun primitiveOp(symbol: IrSimpleFunctionSymbol, type: IrType, origin: IrStatementOrigin, vararg arguments: BirExpression): BirCall =
        BirCallImpl(startOffset, endOffset, type, bir(symbol), typeArgumentsCount = 0, origin = origin).apply {
            for ([index, argument] in arguments.withIndex()) {
                this.arguments[index] = argument
            }
        }

    fun irEquals(arg1: BirExpression, arg2: BirExpression, origin: IrStatementOrigin = IrStatementOrigin.EQEQ): BirCall =
        primitiveOp(irBuiltIns.eqeqSymbol, irBuiltIns.booleanType, origin, arg1, arg2)

    fun irEqualsNull(argument: BirExpression): BirCall = irEquals(argument, irNull())

    fun irNotEquals(arg1: BirExpression, arg2: BirExpression): BirCall =
        primitiveOp(
            irBuiltIns.booleanNotSymbol, irBuiltIns.booleanType, IrStatementOrigin.EXCLEQ,
            irEquals(arg1, arg2, origin = IrStatementOrigin.EXCLEQ)
        )

    fun irNot(argument: BirExpression): BirCall =
        primitiveOp(irBuiltIns.booleanNotSymbol, irBuiltIns.booleanType, IrStatementOrigin.EXCL, argument)

    private fun elseBranch(expression: BirExpression): BirElseBranch {
        val start = expression.startOffset
        val end = expression.endOffset
        return BirElseBranchImpl(start, end, constBoolean(start, end, true), expression)
    }

    fun irIfThenElse(
        type: IrType,
        condition: BirExpression,
        thenPart: BirExpression,
        elsePart: BirExpression,
        origin: IrStatementOrigin? = null,
    ): BirWhen = BirWhenImpl(startOffset, endOffset, type, origin).apply {
        branches.add(BirBranchImpl(startOffset, endOffset, condition, thenPart))
        branches.add(BirElseBranchImpl(startOffset, endOffset, irBoolean(true), elsePart))
    }

    fun irIfNull(type: IrType, subject: BirExpression, thenPart: BirExpression, elsePart: BirExpression): BirWhen =
        irIfThenElse(type, irEqualsNull(subject), thenPart, elsePart)

    /** `a || b` as `if (a) true else b`. */
    fun oror(a: BirExpression, b: BirExpression, origin: IrStatementOrigin = IrStatementOrigin.OROR): BirWhen =
        BirWhenImpl(b.startOffset, b.endOffset, irBuiltIns.booleanType, origin).apply {
            branches.add(BirBranchImpl(a.startOffset, a.endOffset, a, constBoolean(a.startOffset, a.endOffset, true)))
            branches.add(elseBranch(b))
        }

    fun inventNameForTemporary(nameHint: String? = null): String {
        val index = lastTemporaryIndex++
        return if (nameHint != null) "tmp${index}_$nameHint" else "tmp$index"
    }

    fun createTemporaryVariable(
        value: BirExpression,
        nameHint: String? = null,
        isMutable: Boolean = false,
        origin: IrDeclarationOrigin = IrDeclarationOrigin.IR_TEMPORARY_VARIABLE,
        irType: IrType? = null,
        inventUniqueName: Boolean = true,
    ): BirVariable {
        val name = if (inventUniqueName) inventNameForTemporary(nameHint) else nameHint ?: "tmp"
        return BirVariableImpl(value.startOffset, value.endOffset, origin, Name.identifier(name), irType ?: value.type, isMutable).apply {
            initializer = value
        }
    }

    inline fun irLetS(
        value: BirExpression,
        origin: IrStatementOrigin? = null,
        nameHint: String? = null,
        irType: IrType? = null,
        body: (BirValueDeclaration) -> BirExpression,
    ): BirExpression {
        val temporary: BirVariable?
        val variable: BirValueDeclaration
        if (value is BirGetValue && value.symbol.owner.isImmutable) {
            temporary = null
            variable = value.symbol.owner
        } else {
            temporary = createTemporaryVariable(value, nameHint, irType = irType)
            variable = temporary
        }
        val result = body(variable)
        if (temporary == null) return result
        val block = BirBlockImpl(startOffset, endOffset, result.type, origin)
        block.statements.add(temporary)
        if (result is BirStatementContainer) {
            block.statements.addAll(result.statements.toList())
        } else {
            block.statements.add(result)
        }
        return block
    }

    inline fun irBlock(origin: IrStatementOrigin? = null, resultType: IrType? = null, body: StatementList.() -> Unit): BirBlock {
        val statements = StatementList().apply(body)
        val block = BirBlockImpl(startOffset, endOffset, resultType ?: statements.resultType() ?: irBuiltIns.unitType, origin)
        block.statements.addAll(statements.list)
        return block
    }

    inline fun irComposite(origin: IrStatementOrigin? = null, resultType: IrType? = null, body: StatementList.() -> Unit): BirComposite {
        val statements = StatementList().apply(body)
        val composite = BirCompositeImpl(startOffset, endOffset, resultType ?: statements.resultType() ?: irBuiltIns.unitType, origin)
        composite.statements.addAll(statements.list)
        return composite
    }

    class StatementList {
        val list = ArrayList<BirStatement>()

        operator fun BirStatement.unaryPlus() {
            list.add(this)
        }

        fun resultType(): IrType? = (list.lastOrNull() as? BirExpression)?.type
    }
}

val BirValueDeclaration.isImmutable: Boolean
    get() = this is BirValueParameter || this is BirVariable && !isVar
