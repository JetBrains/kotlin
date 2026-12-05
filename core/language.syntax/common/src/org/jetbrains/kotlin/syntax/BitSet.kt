/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

/**
 * A growable set of non-negative integers stored as bits. It's `java.util.BitSet` on JVM and its counterpart on other platforms.
 *
 * It declares only the API that is needed for [SyntaxIdSet].
 */
internal expect class BitSet() {
    /**
     * @throws IndexOutOfBoundsException if [bitIndex] is negative.
     */
    fun get(bitIndex: Int): Boolean

    /**
     * @throws IndexOutOfBoundsException if [bitIndex] is negative.
     */
    fun set(bitIndex: Int)

    /**
     * Adds all the bits of the [set] to this one.
     */
    fun or(set: BitSet)

    /**
     * Returns the index of the first set bit starting from [fromIndex] (inclusive), or `-1` if there is no such bit.
     *
     * @throws IndexOutOfBoundsException if [fromIndex] is negative.
     */
    fun nextSetBit(fromIndex: Int): Int
}
