/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */


package org.jetbrains.kotlin.backend.common.lower.loops

import org.jetbrains.kotlin.backend.common.ir.BackendSymbols
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.builders.irInt
import org.jetbrains.kotlin.ir.builders.irLong
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass

/** Represents a progression type in the Kotlin stdlib. */
sealed class ProgressionType(
    val elementClass: IrClass,
    val stepClass: IrClass,
    val minValueAsLong: Long,
    val maxValueAsLong: Long,
    val getProgressionLastElementFunction: IrSimpleFunctionSymbol?
) {
    abstract fun DeclarationIrBuilder.zeroStepExpression(): IrExpression

    fun IrExpression.asElementType() = castIfNecessary(elementClass)

    fun IrExpression.asStepType() = castIfNecessary(stepClass)

    companion object {
        fun fromIrType(irType: IrType, irBuiltIns: IrBuiltIns, symbols: BackendSymbols, allowUnsignedBounds: Boolean): ProgressionType? =
            when {
                irType.isSubtypeOfClass(symbols.charProgression) -> CharProgressionType(irBuiltIns, symbols)
                irType.isSubtypeOfClass(symbols.intProgression) -> IntProgressionType(irBuiltIns, symbols)
                irType.isSubtypeOfClass(symbols.longProgression) -> LongProgressionType(irBuiltIns, symbols)
                symbols.uIntProgression != null && irType.isSubtypeOfClass(symbols.uIntProgression) ->
                    UIntProgressionType(irBuiltIns, symbols, allowUnsignedBounds)
                symbols.uLongProgression != null && irType.isSubtypeOfClass(symbols.uLongProgression) ->
                    ULongProgressionType(irBuiltIns, symbols, allowUnsignedBounds)
                else -> null
            }
    }
}

internal class IntProgressionType(irBuiltIns: IrBuiltIns, symbols: BackendSymbols) :
    ProgressionType(
        elementClass = irBuiltIns.intClass.owner,
        stepClass = irBuiltIns.intClass.owner,
        minValueAsLong = Int.MIN_VALUE.toLong(),
        maxValueAsLong = Int.MAX_VALUE.toLong(),
        // Uses `getProgressionLastElement(Int, Int, Int): Int`
        getProgressionLastElementFunction = symbols.getProgressionLastElementByReturnType[irBuiltIns.intClass]
    ) {

    override fun DeclarationIrBuilder.zeroStepExpression(): org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl = irInt(0)
}

internal class LongProgressionType(irBuiltIns: IrBuiltIns, symbols: BackendSymbols) :
    ProgressionType(
        elementClass = irBuiltIns.longClass.owner,
        stepClass = irBuiltIns.longClass.owner,
        minValueAsLong = Long.MIN_VALUE,
        maxValueAsLong = Long.MAX_VALUE,
        // Uses `getProgressionLastElement(Long, Long, Long): Long`
        getProgressionLastElementFunction = symbols.getProgressionLastElementByReturnType[irBuiltIns.longClass]
    ) {

    override fun DeclarationIrBuilder.zeroStepExpression(): org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl = irLong(0)
}

internal class CharProgressionType(irBuiltIns: IrBuiltIns, symbols: BackendSymbols) :
    ProgressionType(
        elementClass = irBuiltIns.charClass.owner,
        stepClass = irBuiltIns.intClass.owner,
        minValueAsLong = Char.MIN_VALUE.code.toLong(),
        maxValueAsLong = Char.MAX_VALUE.code.toLong(),
        // Uses `getProgressionLastElement(Int, Int, Int): Int`
        getProgressionLastElementFunction = symbols.getProgressionLastElementByReturnType[irBuiltIns.intClass]
    ) {

    override fun DeclarationIrBuilder.zeroStepExpression(): org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl = irInt(0)
}

// A note on how ForLoopsLowering handles unsigned progressions:
//
// We use signed numbers for the elements (induction variable and bounds) to limit calls to UInt/ULong constructors. For example,
// `inductionVar += step.toUInt()` would cause instantiation during `toUInt()` (conversion necessary since `step` is signed) and on
// assignment to `inductionVar`. There are a few places where we _have_ to convert either the induction variable or bounds to unsigned:
//
//   1. When comparing in the loop conditions (e.g., `inductionVar <= last`). This ensures that the correct comparison function is used
//      (`UInt/ULongCompare`) instead of regular Int/Long comparisons.
//   2. When assigning to the loop variable, which should have an unsigned type.
//   3. When calling `getProgressionLastElement` for stepped progressions. There are overloads which take unsigned numbers, which should
//      be used to ensure the calculation is correct.
//
// We use the `<unsafe-coerce>` intrinsic if available (currently JVM-only) to perform the conversions, and fallback to calling
// `to(U)Int/(U)Long()` functions otherwise.

internal abstract class UnsignedProgressionType(
    symbols: BackendSymbols,
    elementClass: IrClass,
    stepClass: IrClass,
    minValueAsLong: Long,
    maxValueAsLong: Long,
    getProgressionLastElementFunction: IrSimpleFunctionSymbol?,
    val unsignedType: IrType,
    private val unsignedConversionFunction: IrSimpleFunctionSymbol
) : ProgressionType(elementClass, stepClass, minValueAsLong, maxValueAsLong, getProgressionLastElementFunction) {

    private val unsafeCoerceIntrinsic = symbols.unsafeCoerceIntrinsic

    fun IrExpression.asUnsigned(): IrExpression {
        val fromType = type
        if (type == unsignedType) return this

        return if (unsafeCoerceIntrinsic != null) {
            IrCallImpl(
                startOffset, endOffset,
                unsignedType,
                unsafeCoerceIntrinsic,
                typeArgumentsCount = 2
            ).apply {
                typeArguments[0] = fromType
                typeArguments[1] = unsignedType
                arguments[0] = this@asUnsigned
            }
        } else {
            // Fallback to calling `toUInt/ULong()` extension function.
            IrCallImpl(
                startOffset, endOffset, unsignedConversionFunction.owner.returnType,
                unsignedConversionFunction,
                typeArgumentsCount = 0
            ).apply {
                arguments[0] = this@asUnsigned
            }
        }
    }

    fun IrExpression.asSigned(): IrExpression {
        val toType = elementClass.defaultType
        if (type == toType) return this

        return if (unsafeCoerceIntrinsic != null) {
            IrCallImpl(
                startOffset, endOffset, toType,
                unsafeCoerceIntrinsic,
                typeArgumentsCount = 2
            ).apply {
                typeArguments[0] = unsignedType
                typeArguments[1] = toType
                arguments[0] = this@asSigned
            }
        } else {
            // Fallback to calling `toInt/Long()` function.
            asElementType()
        }
    }
}

internal class UIntProgressionType(irBuiltIns: IrBuiltIns, symbols: BackendSymbols, allowUnsignedBounds: Boolean) :
    UnsignedProgressionType(
        symbols,
        elementClass = if (allowUnsignedBounds) irBuiltIns.uintClass!!.owner else irBuiltIns.intClass.owner,
        stepClass = irBuiltIns.intClass.owner,
        minValueAsLong = UInt.MIN_VALUE.toLong(),
        maxValueAsLong = UInt.MAX_VALUE.toLong(),
        // Uses `getProgressionLastElement(UInt, UInt, Int): UInt`
        getProgressionLastElementFunction = symbols.getProgressionLastElementByReturnType[irBuiltIns.uintClass!!],
        unsignedType = irBuiltIns.uintClass!!.defaultType,
        unsignedConversionFunction = symbols.toUIntByExtensionReceiver.getValue(irBuiltIns.intClass)
    ) {

    override fun DeclarationIrBuilder.zeroStepExpression(): org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl = irInt(0)
}

internal class ULongProgressionType(irBuiltIns: IrBuiltIns, symbols: BackendSymbols, allowUnsignedBounds: Boolean) :
    UnsignedProgressionType(
        symbols,
        elementClass = if (allowUnsignedBounds) irBuiltIns.ulongClass!!.owner else irBuiltIns.longClass.owner,
        stepClass = irBuiltIns.longClass.owner,
        minValueAsLong = ULong.MIN_VALUE.toLong(),
        maxValueAsLong = ULong.MAX_VALUE.toLong(),
        // Uses `getProgressionLastElement(ULong, ULong, Long): ULong`
        getProgressionLastElementFunction = symbols.getProgressionLastElementByReturnType[irBuiltIns.ulongClass!!],
        unsignedType = irBuiltIns.ulongClass!!.defaultType,
        unsignedConversionFunction = symbols.toULongByExtensionReceiver.getValue(irBuiltIns.longClass)
    ) {

    override fun DeclarationIrBuilder.zeroStepExpression(): org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl = irLong(0)
}
