/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UNUSED_PARAMETER")  // File contains many intrinsics

package kotlin.wasm.internal

import kotlin.internal.UsedFromCompilerGeneratedCode

internal const val CHAR_SIZE_BYTES = 2

internal fun unsafeRawMemoryToWasmCharArray(srcAddr: Int, dstOffset: Int, dstLength: Int, dst: WasmCharArray) {
    var curAddr = srcAddr
    val srcAddrEndOffset = srcAddr + dstLength * CHAR_SIZE_BYTES
    var dstIndex = dstOffset
    while (curAddr < srcAddrEndOffset) {
        val char = wasm_i32_load16_u(curAddr).toChar()
        dst.set(dstIndex, char)
        curAddr += CHAR_SIZE_BYTES
        dstIndex++
    }
}

// Assumes there is enough space at the destination, fails with wasm trap otherwise.
internal fun unsafeWasmCharArrayToRawMemory(src: WasmCharArray, srcOffset: Int, srcLength: Int, dstAddr: Int) {
    var curAddr = dstAddr
    val srcEndOffset = srcOffset + srcLength
    var srcIndex = srcOffset
    while (srcIndex < srcEndOffset) {
        wasm_i32_store16(curAddr, src.get(srcIndex))
        curAddr += CHAR_SIZE_BYTES
        srcIndex++
    }
}

@WasmNoOpCast
internal fun unsafeNotNull(x: Any?): Any =
    implementedAsIntrinsic

@UsedFromCompilerGeneratedCode
internal fun nullableEquals(lhs: Any?, rhs: Any?): Boolean {
    if (wasm_ref_is_null(lhs))
        return wasm_ref_is_null(rhs)
    return unsafeNotNull(lhs).equals(rhs)
}

@UsedFromCompilerGeneratedCode
internal fun nullableFloatIeee754Equals(lhs: Float?, rhs: Float?): Boolean {
    if (lhs == null) return rhs == null
    if (rhs == null) return false
    return wasm_f32_eq(lhs, rhs)
}

@UsedFromCompilerGeneratedCode
internal fun nullableDoubleIeee754Equals(lhs: Double?, rhs: Double?): Boolean {
    if (lhs == null) return rhs == null
    if (rhs == null) return false
    return wasm_f64_eq(lhs, rhs)
}

@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal fun <T> createBoxIntrinsic(x: T): Any =
    implementedAsIntrinsic

private var TRUE: Any? = null
private var FALSE: Any? = null

@UsedFromCompilerGeneratedCode
internal fun getOrBoxBoolean(x: Boolean): Any {
    val result = if (x) TRUE else FALSE
    if (result !== null) return result

    val boxedTrue = createBoxIntrinsic<Boolean>(true)
    TRUE = boxedTrue

    val boxedFalse = createBoxIntrinsic<Boolean>(false)
    FALSE = boxedFalse

    return if (x) boxedTrue else boxedFalse
}

private var BoxedBytesCache: WasmAnyArray? = null
@UsedFromCompilerGeneratedCode
internal fun getOrBoxByte(x: Byte): Any? =
    definitelyNotNull(BoxedBytesCache).get(x + 128)

private var BoxedShortsCache: WasmAnyArray? = null
@UsedFromCompilerGeneratedCode
internal fun getOrBoxShort(x: Short): Any? =
    if (x < -128 || x > 127) createBoxIntrinsic<Short>(x) else definitelyNotNull(BoxedShortsCache).get(x + 128)

private var BoxedIntsCache: WasmAnyArray? = null
@UsedFromCompilerGeneratedCode
internal fun getOrBoxInt(x: Int): Any? =
    if (x < -128 || x > 127) createBoxIntrinsic<Int>(x) else definitelyNotNull(BoxedIntsCache).get(x + 128)

private var BoxedLongsCache: WasmAnyArray? = null
@UsedFromCompilerGeneratedCode
internal fun getOrBoxLong(x: Long): Any? =
    if (x < -128L || x > 127L) createBoxIntrinsic<Long>(x) else definitelyNotNull(BoxedLongsCache).get((x + 128L).toInt())

private var BoxedCharsCache: WasmAnyArray? = null
@UsedFromCompilerGeneratedCode
internal fun getOrBoxChar(x: Char): Any? =
    if (x.code > 127) createBoxIntrinsic<Char>(x) else definitelyNotNull(BoxedCharsCache).get((x.code))

@ExcludedFromCodegen
@WasmOp(WasmOp.NOP)
internal fun definitelyNotNull(arg: WasmAnyArray?): WasmAnyArray =
    implementedAsIntrinsic

@UsedFromCompilerGeneratedCode
internal fun initializeBoxedBytesCache() {
    val boxedBytesCache = WasmAnyArray(256)
    for (i in -128 until 128) {
        val index = i + 128
        boxedBytesCache.set(index, createBoxIntrinsic<Byte>(i.toByte()))
    }
    BoxedBytesCache = boxedBytesCache
}

@UsedFromCompilerGeneratedCode
internal fun initializeBoxedShortsCache() {
    val boxedShortsCache = WasmAnyArray(256)
    for (i in -128 until 128) {
        val index = i + 128
        boxedShortsCache.set(index, createBoxIntrinsic<Short>(i.toShort()))
    }
    BoxedShortsCache = boxedShortsCache
}

@UsedFromCompilerGeneratedCode
internal fun initializeBoxedIntsCache() {
    val boxedIntsCache = WasmAnyArray(256)
    for (i in -128 until 128) {
        val index = i + 128
        boxedIntsCache.set(index, createBoxIntrinsic<Int>(i))
    }
    BoxedIntsCache = boxedIntsCache
}

@UsedFromCompilerGeneratedCode
internal fun initializeBoxedLongsCache() {
    val boxedLongsCache = WasmAnyArray(256)
    for (i in -128 until 128) {
        val index = i + 128
        boxedLongsCache.set(index, createBoxIntrinsic<Long>(i.toLong()))
    }
    BoxedLongsCache = boxedLongsCache
}

@UsedFromCompilerGeneratedCode
internal fun initializeBoxedCharsCache() {
    val boxedCharsCache = WasmAnyArray(128)
    for (i in 0 until 128) {
        boxedCharsCache.set(i, createBoxIntrinsic<Char>(i.toChar()))
    }
    BoxedCharsCache = boxedCharsCache
}

@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal fun <T, R> boxIntrinsic(x: T): R =
    implementedAsIntrinsic

@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal fun <T, R> unboxIntrinsic(x: T): R =
    implementedAsIntrinsic

// This intrinsic technically takes varargs, but we only introduce
// this in IR lowerings with arguments added in manually. The type of
// F is completely ignored and constrained by the backend to match a
// function type with argument types from the arguments of this
// instrinsic. The return type must be specified explicitly.
@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal fun <R> wasm_call_ref(f: Function<R>): R =
    implementedAsIntrinsic

// Represents absence of a value. Should never be used as a real object. See UnitToVoidLowering.kt for more info.
@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal class Void private constructor()

// This is the only way to introduce Void type.
@UsedFromCompilerGeneratedCode
@WasmOp(WasmOp.DROP)
internal fun consumeAnyIntoVoid(a: Any?): Void =
    implementedAsIntrinsic

@ExcludedFromCodegen
@UsedFromCompilerGeneratedCode
internal fun getWasmAbiVersion(): Int =
    implementedAsIntrinsic

// Internal interface for producing Wasm branch hint annotations
@UsedFromCompilerGeneratedCode
internal fun likely(cond: Boolean): Boolean = cond
@UsedFromCompilerGeneratedCode
internal fun unlikely(cond: Boolean): Boolean = cond
