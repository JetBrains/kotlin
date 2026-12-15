/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.lower

import org.jetbrains.kotlin.backend.wasm.WasmBackendContext
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.inline.FunctionInlining
import org.jetbrains.kotlin.ir.inline.InlineMode
import org.jetbrains.kotlin.ir.symbols.IrReturnableBlockSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.ir.util.isSubclassOf
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

internal class WasmPrivateFunctionInlining(context: WasmBackendContext) : FunctionInlining(
    context,
    WasmInlineFunctionResolver(context, inlineMode = InlineMode.PRIVATE_INLINE_FUNCTIONS),
)

internal class WasmAllFunctionInlining(context: WasmBackendContext) : FunctionInlining(
    context,
    WasmInlineFunctionResolver(context, inlineMode = InlineMode.ALL_INLINE_FUNCTIONS),
) {
    override fun lower(irBody: IrBody, container: IrDeclaration) {
        super.lower(irBody, container)
        WasmInlinerErasureBoundaryCasts.check(irBody)
    }
}

/**
 * Checks the values which the inliner narrows back from the erased types of an inline function's body to the types at
 * the call site, so that heap pollution caused by an unchecked cast throws a ClassCastException instead of trapping.
 *
 * The inliner erases the type parameters of the inline function and of its enclosing classes which aren't visible at the
 * call site. Values cross that erasure boundary in two places, which the inliner marks with an `IMPLICIT_CAST`:
 * - the arguments it binds to the parameters of an inlined function or lambda:
 *   ```
 *   val tmp: Data = IMPLICIT_CAST<Data>(element)          // IR_TEMPORARY_VARIABLE, at the call site
 *   INLINED_FUNCTION_BLOCK
 *     val it: Data = GET_VAR tmp                          // IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER
 *   ```
 *   (a default argument is cast directly in the initializer of the inner temporary);
 * - the result of an inlined function: `RETURN <returnable block> IMPLICIT_CAST<Data>(value)`.
 *
 * Rather than working out which of these bindings erased something, every one of them which narrows the value's class is
 * turned into a checked cast, `CAST<Data>(element)`. As at the erasure boundaries which the type operator lowering checks
 * (KT-73931), a null where the type isn't nullable throws a ClassCastException too, rather than trapping where it's used.
 * [WasmAllFunctionInlining] calls this on each body once it's fully inlined, while the inliner's shapes are intact, also
 * those of the calls inlined before klib serialization. So the explicit cast survives the lowerings which later reshape
 * them (spilling in suspend functions, for-loops, ...). Many of these casts don't narrow anything at runtime,
 * e.g. where the inliner re-applies a smart cast to a lambda parameter, or `s.length.also { ... }` narrows its result back to
 * `Int`: those for which the IR shows where the value came from are skipped.
 */
private object WasmInlinerErasureBoundaryCasts {
    fun check(irBody: IrBody) {
        irBody.transformChildrenVoid(Transformer(collectLocalVarAssignments(irBody)))
    }

    private class Transformer(
        private val localVarAssignments: Map<IrVariable, List<IrSetValue>>,
    ) : IrElementTransformerVoid() {
        private val inlinedFunctionReturnTargets = hashSetOf<IrReturnableBlockSymbol>()

        override fun visitReturnableBlock(expression: IrReturnableBlock): IrExpression {
            if (expression.statements.singleOrNull() is IrInlinedFunctionBlock) {
                inlinedFunctionReturnTargets += expression.symbol
            }
            return super.visitReturnableBlock(expression)
        }

        override fun visitReturn(expression: IrReturn): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.returnTargetSymbol in inlinedFunctionReturnTargets) {
                expression.value = expression.value.checkedIfNarrowing()
            }
            return expression
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            if (declaration.isInlinedParameter()) {
                val initializer = declaration.initializer
                val boundVariable = if (initializer is IrGetValue) {
                    (initializer.symbol.owner as? IrVariable)?.takeIf { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
                } else {
                    declaration
                }
                if (boundVariable != null) {
                    boundVariable.initializer = boundVariable.initializer?.checkedIfNarrowing()
                }
            }
            return declaration
        }

        private fun IrExpression.checkedIfNarrowing(): IrExpression {
            if (this !is IrTypeOperatorCall || operator != IrTypeOperator.IMPLICIT_CAST) return this
            if (!needsCheck(argument, typeOperand)) return this
            return IrTypeOperatorCallImpl(startOffset, endOffset, type, IrTypeOperator.CAST, typeOperand, argument)
        }

        private fun needsCheck(value: IrExpression, toType: IrType): Boolean {
            // Type parameters still visible after inlining can't be checked more precisely than by their bounds, as before.
            if (toType.classOrNull == null) return false
            if (toType.isNullableAny() || toType.isAny() || toType.isUnit()) return false
            if (toType.isNothing() || toType.isNullableNothing()) return false
            // Interop casts go through adapters which the type operator lowering inserts.
            val toClass = toType.erasedUpperBound
            if (toClass.isExternal || value.type.erasedUpperBound.isExternal) return false
            return !InstanceProof(toClass, localVarAssignments).holdsFor(value)
        }
    }

    private fun IrVariable.isInlinedParameter(): Boolean =
        origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER ||
                origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER

    // The assignments to each `var` declared in the body. They are all in the body, since nothing outside a local variable's
    // scope can assign it, and a lambda which captures it is in the body too.
    private fun collectLocalVarAssignments(irBody: IrBody): Map<IrVariable, List<IrSetValue>> {
        val assignments = hashMapOf<IrVariable, MutableList<IrSetValue>>()
        irBody.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitVariable(declaration: IrVariable) {
                if (declaration.isVar) assignments[declaration] = mutableListOf()
                super.visitVariable(declaration)
            }

            override fun visitSetValue(expression: IrSetValue) {
                (expression.symbol.owner as? IrVariable)?.let { assignments[it] }?.add(expression)
                super.visitSetValue(expression)
            }
        })
        return assignments
    }

    /**
     * Whether a value is known to be an instance of [toClass], which is all that the check tests. Looks through what the
     * value was copied from: `val`s, every value assigned to a local `var`, implicit casts, the result of a block, every
     * branch of a `when` or `try`, and every value returned from an inlined function or lambda (e.g. the `Int` a lambda
     * returns through the erased `R` of `inline fun <R> run(block: () -> R): R`). Each of the implicit casts on the way is
     * checked on its own if needed, so their types can be relied upon.
     *
     * The values of a `var` can depend on each other, like `fold`'s `accumulator = operation(accumulator, element)`. A `var`
     * whose proof is under way is assumed to hold instances: every value it ever holds was first produced by something
     * other than a copy, and each of those is proven. Every step of the proof must hold for the value to be proven, so the
     * assumption is never relied upon by a proof which fails.
     *
     * Nullability is ignored: where a value proven this way narrows from a nullable type to a non-nullable one, the inliner
     * has unwrapped a smart cast (e.g. from a safe call), so the value isn't null. Doesn't use full subtyping, which the
     * inliner's erased types aren't always consistent enough for.
     */
    private class InstanceProof(
        private val toClass: IrClass,
        private val localVarAssignments: Map<IrVariable, List<IrSetValue>>,
    ) {
        // Bounds the work for large or deeply nested inline calls, where giving up only costs a redundant check.
        private var stepsLeft = MAX_PROOF_STEPS
        private val varsAssumedToHoldInstances = hashSetOf<IrVariable>()

        fun holdsFor(value: IrExpression): Boolean {
            if (--stepsLeft < 0) return false
            // `null`, `throw`, `return`, ...
            if (value.type.isNothing() || value.type.isNullableNothing()) return true
            if (value.type.erasedUpperBound.isSubclassOf(toClass)) return true
            return when (value) {
                is IrTypeOperatorCall ->
                    (value.operator == IrTypeOperator.IMPLICIT_CAST || value.operator == IrTypeOperator.IMPLICIT_NOTNULL) &&
                            holdsFor(value.argument)
                is IrGetValue -> (value.symbol.owner as? IrVariable)?.let { holdsForVariable(it) } == true
                is IrReturnableBlock ->
                    value.statements.singleOrNull() is IrInlinedFunctionBlock && value.returnedValues().all { holdsFor(it) }
                // Its result is what the enclosing returnable block returns, handled above.
                is IrInlinedFunctionBlock -> false
                is IrContainerExpression -> (value.statements.lastOrNull() as? IrExpression)?.let { holdsFor(it) } == true
                is IrWhen -> value.branches.all { holdsFor(it.result) }
                is IrTry -> holdsFor(value.tryResult) && value.catches.all { holdsFor(it.result) }
                else -> false
            }
        }

        private fun holdsForVariable(variable: IrVariable): Boolean {
            if (!variable.isVar) return variable.initializer?.let { holdsFor(it) } == true
            val assignments = localVarAssignments[variable] ?: return false
            if (!varsAssumedToHoldInstances.add(variable)) return true
            return variable.initializer?.let { holdsFor(it) } != false && assignments.all { holdsFor(it.value) }
        }
    }

    private const val MAX_PROOF_STEPS = 256

    private fun IrReturnableBlock.returnedValues(): List<IrExpression> {
        val values = mutableListOf<IrExpression>()
        acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitReturn(expression: IrReturn) {
                if (expression.returnTargetSymbol == symbol) values += expression.value
                super.visitReturn(expression)
            }
        })
        return values
    }
}
