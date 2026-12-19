/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.jvm.ir.isInlineClassType
import org.jetbrains.kotlin.bir.*
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.ir.util.getArrayElementType
import org.jetbrains.kotlin.ir.util.isBoxedArray
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.util.isReifiedTypeParameter
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.utils.StringUtilsKt
import java.util.IdentityHashMap

internal class BirTypeOperatorLowering(context: BirJvmContext) : BirLoweringPhase(context) {
    override val replaces: String get() = "TypeOperatorLowering"

    private val typeOperators = key<BirTypeOperatorCall>()

    private val backendContext = context.irContext
    private val irBuiltIns = context.irBuiltIns
    private val checkNotNullOwner = irBuiltIns.checkNotNullSymbol.owner
    private lateinit var builder: BirBuilder

    private val throwTypeCastException: IrSimpleFunctionSymbol =
        backendContext.symbols.throwTypeCastException

    private val checkExpressionValueIsNotNull: IrSimpleFunctionSymbol =
        if (backendContext.config.unifiedNullChecks)
            backendContext.symbols.checkNotNullExpressionValue
        else
            backendContext.symbols.checkExpressionValueIsNotNull

    override fun lower(file: BirFile) {
        val all = session.snapshotInTreeOrder(typeOperators)
        val size = all.size
        if (size == 0) return

        // The IR lowering has one builder per function, field, initializer or enum entry, which it positions at every
        // type operator it enters, and it reads the position after it has visited the operand. So the offsets of the new
        // expressions are those of the last type operator inside the operand that belongs to the same declaration.
        val owners = Array(size) { all[it].builderOwner() }
        val lastInside = IntArray(size)
        val lastOfSameOwner = IntArray(size)
        for (i in size - 1 downTo 0) {
            var last = i
            var lastSame = i
            var next = i + 1
            while (next < size && all[next].isInside(all[i])) {
                if (owners[next] === owners[i]) lastSame = lastOfSameOwner[next]
                last = lastInside[next]
                next = last + 1
            }
            lastInside[i] = last
            lastOfSameOwner[i] = lastSame
        }

        // Operands are lowered before the operators they belong to; siblings keep their order.
        val builders = IdentityHashMap<BirElement, BirBuilder>()
        val before = arrayOfNulls<Any>(size)
        val stack = IntArray(size)
        var depth = 0
        fun lowerAt(index: Int) {
            builder = builders.getOrPut(owners[index]) { context.builder(UNDEFINED_OFFSET, UNDEFINED_OFFSET) }
            lower(all[index], all[lastOfSameOwner[index]], before[index])
        }
        for (i in 0 until size) {
            while (depth > 0 && lastInside[stack[depth - 1]] < i) lowerAt(stack[--depth])
            before[i] = stateBeforeOperandIsLowered(all[i])
            stack[depth++] = i
        }
        while (depth > 0) lowerAt(stack[--depth])
    }

    private fun BirElement.builderOwner(): BirElement {
        var element = treeParent
        while (element != null) {
            if (element is BirFunction || element is BirField || element is BirAnonymousInitializer || element is BirEnumEntry) return element
            element = element.treeParent
        }
        error("A type operator outside of a declaration with a body")
    }

    private fun BirElement.isInside(ancestor: BirElement): Boolean {
        var element = treeParent
        while (element != null) {
            if (element === ancestor) return true
            element = element.treeParent
        }
        return false
    }

    private fun stateBeforeOperandIsLowered(expression: BirTypeOperatorCall): Any? = when (expression.operator) {
        IrTypeOperator.IMPLICIT_NOTNULL -> computeNotNullAssertionText(expression)
        IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> expression.argument.type
        else -> null
    }

    /**
     * [lastVisited] is the type operator whose offsets the new expressions get: the IR lowering keeps the offsets
     * in a builder shared by all operators, and reads them after it has visited the operand.
     */
    private fun lower(expression: BirTypeOperatorCall, lastVisited: BirTypeOperatorCall, before: Any?) {
        when (expression.operator) {
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> builder.at(expression)
            IrTypeOperator.IMPLICIT_INTEGER_COERCION, IrTypeOperator.CAST, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF,
            IrTypeOperator.IMPLICIT_NOTNULL,
                -> builder.at(lastVisited)
            IrTypeOperator.SAFE_CAST -> {
                if (expression.typeOperand.isReifiedTypeParameter) return
                builder.at(lastVisited)
            }
            else -> return
        }
        expression.replaceBy { lowered(expression, before) }
    }

    private fun lowered(expression: BirTypeOperatorCall, before: Any?): BirExpression = with(builder) {
        when (expression.operator) {
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT ->
                irComposite(resultType = expression.type) {
                    +expression.argument
                    // TODO: Don't generate these casts in the first place
                    if (!(before as IrType).isSubtypeOf(expression.type, backendContext.typeSystem)) {
                        +BirCompositeImpl(UNDEFINED_OFFSET, UNDEFINED_OFFSET, expression.type)
                    }
                }

            // There is no difference between IMPLICIT_CAST and IMPLICIT_INTEGER_COERCION on JVM_IR.
            // Instead, this is handled in StackValue.coerce.
            IrTypeOperator.IMPLICIT_INTEGER_COERCION ->
                irImplicitCast(expression.argument, expression.typeOperand)

            IrTypeOperator.CAST ->
                lowerCast(expression.argument, expression.typeOperand)

            IrTypeOperator.SAFE_CAST ->
                irLetS(
                    expression.argument,
                    IrStatementOrigin.SAFE_CALL,
                    irType = irBuiltIns.anyNType
                ) { value ->
                    val thenPart =
                        if (value.type.isInlineClassType())
                            lowerCast(irGet(value), expression.typeOperand)
                        else
                            irGet(value)
                    irIfThenElse(
                        expression.type,
                        lowerInstanceOf(irGet(value), expression.typeOperand.makeNotNull()),
                        thenPart,
                        irNull(expression.type)
                    )
                }

            IrTypeOperator.INSTANCEOF ->
                lowerInstanceOf(expression.argument, expression.typeOperand)

            IrTypeOperator.NOT_INSTANCEOF ->
                irNot(lowerInstanceOf(expression.argument, expression.typeOperand))

            IrTypeOperator.IMPLICIT_NOTNULL -> {
                val text = before as String?
                irLetS(expression.argument, irType = irBuiltIns.anyNType) { value ->
                    irComposite(resultType = expression.type) {
                        if (text != null) {
                            +irCall(checkExpressionValueIsNotNull).apply {
                                arguments[0] = irGet(value)
                                arguments[1] = irString(text.trimForRuntimeAssertion())
                            }
                        } else {
                            +irCall(backendContext.symbols.checkNotNull).apply {
                                arguments[0] = irGet(value)
                            }
                        }
                        +irGet(value)
                    }
                }
            }

            else -> expression
        }
    }

    private fun lowerInstanceOf(argument: BirExpression, type: IrType): BirExpression = with(builder) {
        when {
            type.isReifiedTypeParameter ->
                irIs(argument, type)
            argument.type.isNullable() && type.isNullable() -> {
                irLetS(argument, irType = irBuiltIns.anyNType) { value ->
                    oror(
                        irEqualsNull(irGet(value)),
                        irIs(irGet(value), type.makeNotNull())
                    )
                }
            }
            argument.type.isNullable() && !type.isNullable() && argument.type.erasedUpperBound == type.erasedUpperBound ->
                irNotEquals(argument, irNull())
            else -> irIs(argument, type.makeNotNull())
        }
    }

    private fun lowerCast(argument: BirExpression, type: IrType): BirExpression =
        when {
            type.isReifiedTypeParameter ->
                builder.irAs(argument, type)
            argument.type.isInlineClassType() && argument.type.isSubtypeOfClass(type.erasedUpperBound.symbol) ->
                argument
            isCompatibleArrayType(argument.type, type) ->
                argument
            type.isNullable() || argument.isDefinitelyNotNull() ->
                builder.irAs(argument, type)
            else -> {
                with(builder) {
                    irLetS(argument, irType = irBuiltIns.anyNType) { tmp ->
                        val message = irString("null cannot be cast to non-null type ${type.render()}")
                        if (backendContext.config.unifiedNullChecks) {
                            // Avoid branching to improve code coverage (KT-27427).
                            // We have to generate a null check here, because even if argument is of non-null type,
                            // it can be uninitialized value, which is 'null' for reference types in JMM.
                            // Most of such null checks will never actually throw, but we can't do anything about it.
                            irBlock(resultType = type) {
                                +irCall(backendContext.symbols.checkNotNullWithMessage).apply {
                                    arguments[0] = irGet(tmp)
                                    arguments[1] = message
                                }
                                +irAs(irGet(tmp), type.makeNullable())
                            }
                        } else {
                            irIfNull(
                                type,
                                irGet(tmp),
                                irCall(throwTypeCastException).apply {
                                    arguments[0] = message
                                },
                                irAs(irGet(tmp), type.makeNullable())
                            )
                        }
                    }
                }
            }
        }

    private fun isCompatibleArrayType(actualType: IrType, expectedType: IrType): Boolean {
        var actual = actualType
        var expected = expectedType
        while ((actual.isArray() || actual.isNullableArray()) && (expected.isArray() || expected.isNullableArray())) {
            actual = actual.getArrayElementLowerType()
            expected = expected.getArrayElementLowerType()
        }
        if (actual == actualType || expected == expectedType) return false
        return actual.isSubtypeOfClass(expected.erasedUpperBound.symbol)
    }

    private fun IrType.getArrayElementLowerType(): IrType =
        if (isBoxedArray && this is IrSimpleType && (arguments.singleOrNull() as? IrTypeProjection)?.variance == Variance.IN_VARIANCE)
            backendContext.irBuiltIns.anyNType
        else getArrayElementType(backendContext.irBuiltIns)

    // TODO extract null check elimination on IR somewhere?
    private fun BirExpression.isDefinitelyNotNull(): Boolean =
        when (this) {
            is BirGetValue ->
                this.symbol.owner.isDefinitelyNotNullVal()
            is BirGetClass,
            is BirConstructorCall ->
                true
            is BirCall ->
                this.symbol.owner.sourceIr === checkNotNullOwner
            else ->
                false
        }

    private fun BirValueDeclaration.isDefinitelyNotNullVal(): Boolean {
        val irVariable = this as? BirVariable ?: return false
        return !irVariable.isVar && irVariable.initializer?.isDefinitelyNotNull() == true
    }

    private fun computeNotNullAssertionText(typeOperatorCall: BirTypeOperatorCall): String? =
        when (val argument = typeOperatorCall.argument) {
            is BirCall -> "${argument.symbol.owner.name.asString()}(...)"
            is BirGetField -> {
                val field = argument.symbol.owner
                field.name.asString().takeUnless { field.origin.isSynthetic }
            }
            else -> null
        }

    private fun String.trimForRuntimeAssertion() = StringUtilsKt.trimMiddle(this, 50)
}
