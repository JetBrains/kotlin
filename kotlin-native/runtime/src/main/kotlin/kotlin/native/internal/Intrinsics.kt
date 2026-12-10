/*
 * Copyright 2010-2023 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */
@file:OptIn(ExperimentalForeignApi::class)

package kotlin.native.internal

import kotlinx.cinterop.*
import kotlin.internal.UsedFromCompilerGeneratedCode

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Boolean, second: Boolean): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Byte, second: Byte): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Short, second: Short): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Int, second: Int): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Long, second: Long): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: NativePtr, second: NativePtr): Boolean

// Bitwise equality:
// For Float and Double, this is equivalent to first.toRawBits() == second.toRawBits().
// Two NaNs compare equal only when their raw bits match.
@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Float, second: Float): Boolean

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Double, second: Double): Boolean

// Compare the bits after canonicalizing NaNs.
// This differs from areEqualByValue only when both operands are NaNs
// with different raw bit patterns. Those compare equal here.
@UsedFromCompilerGeneratedCode
internal fun areEqualByCanonicalBits(first: Float, second: Float): Boolean =
    first.toBits() == second.toBits()

@UsedFromCompilerGeneratedCode
internal fun areEqualByCanonicalBits(first: Double, second: Double): Boolean =
    first.toBits() == second.toBits()

@TypedIntrinsic(IntrinsicType.ARE_EQUAL_BY_VALUE)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun areEqualByValue(first: Vector128, second: Vector128): Boolean

// IEEE754 equality:
@TypedIntrinsic(IntrinsicType.IEEE_754_EQUALS)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun ieee754Equals(first: Float, second: Float): Boolean

@TypedIntrinsic(IntrinsicType.IEEE_754_EQUALS)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun ieee754Equals(first: Double, second: Double): Boolean

// Reinterprets this value from T to R having the same binary representation (e.g. to unwrap inline class).
@TypedIntrinsic(IntrinsicType.IDENTITY)
@PublishedApi
@UsedFromCompilerGeneratedCode
external internal fun <T, R> T.reinterpret(): R


@TypedIntrinsic(IntrinsicType.THE_UNIT_INSTANCE)
@ExportForCompiler
@UsedFromCompilerGeneratedCode
external internal fun theUnitInstance(): Unit
