/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The tests are common, so they check that all the implementations of [BitSet] behave in the same way.
 */
class BitSetTest {
    @Test
    fun emptySet() {
        val bitSet = BitSet()

        for (index in listOf(0, 1, 63, 64, 1000)) {
            assertFalse(bitSet.get(index), "Bit $index")
            assertEquals(-1, bitSet.nextSetBit(index), "Next set bit from $index")
        }
    }

    @Test
    fun setAndGet() {
        val bitSet = bitSetOf(3, 70)

        assertEquals(listOf(3, 70), (0..200).filter { bitSet.get(it) })
    }

    @Test
    fun setIsIdempotent() {
        val bitSet = bitSetOf(5, 5)

        assertEquals(listOf(5), bitSet.setBits())
        assertEquals(bitSetOf(5), bitSet)
    }

    @Test
    fun wordBoundaries() {
        val indices = listOf(0, 31, 32, 63, 64, 65, 127, 128, 191, 192)
        val bitSet = bitSetOf(*indices.toIntArray())

        assertEquals(indices, (0..300).filter { bitSet.get(it) })
        assertEquals(indices, bitSet.setBits())
    }

    @Test
    fun growth() {
        val bitSet = bitSetOf(1)
        bitSet.set(10_000)

        assertTrue(bitSet.get(1))
        assertTrue(bitSet.get(10_000))
        assertFalse(bitSet.get(9_999))
        assertFalse(bitSet.get(10_001))
        // Reading beyond the allocated bits doesn't fail
        assertFalse(bitSet.get(1_000_000))
        assertEquals(listOf(1, 10_000), bitSet.setBits())
    }

    @Test
    fun nextSetBit() {
        val bitSet = bitSetOf(2, 63, 64, 200)

        assertEquals(2, bitSet.nextSetBit(0))
        assertEquals(2, bitSet.nextSetBit(2))
        assertEquals(63, bitSet.nextSetBit(3))
        assertEquals(63, bitSet.nextSetBit(63))
        assertEquals(64, bitSet.nextSetBit(64))
        assertEquals(200, bitSet.nextSetBit(65))
        assertEquals(200, bitSet.nextSetBit(200))
        assertEquals(-1, bitSet.nextSetBit(201))
        assertEquals(-1, bitSet.nextSetBit(1_000_000))
    }

    @Test
    fun allBitsOfWordAreSet() {
        val indices = (0..130).toList()
        val bitSet = bitSetOf(*indices.toIntArray())

        assertEquals(indices, bitSet.setBits())
        assertFalse(bitSet.get(131))
    }

    @Test
    fun orWithSmallerSet() {
        val bitSet = bitSetOf(1, 300)
        val other = bitSetOf(1, 2)

        bitSet.or(other)

        assertEquals(listOf(1, 2, 300), bitSet.setBits())
        assertEquals(listOf(1, 2), other.setBits(), "The argument must not be changed")
    }

    @Test
    fun orWithLargerSet() {
        val bitSet = bitSetOf(1, 2)
        val other = bitSetOf(2, 300)

        bitSet.or(other)

        assertEquals(listOf(1, 2, 300), bitSet.setBits())
        assertEquals(listOf(2, 300), other.setBits(), "The argument must not be changed")
    }

    @Test
    fun orWithEmptySetAndItself() {
        val bitSet = bitSetOf(7, 100)

        bitSet.or(BitSet())
        assertEquals(listOf(7, 100), bitSet.setBits())

        bitSet.or(bitSet)
        assertEquals(listOf(7, 100), bitSet.setBits())

        val empty = BitSet()
        empty.or(bitSet)
        assertEquals(bitSet, empty)
    }

    @Test
    fun orResultIsIndependentOfArgument() {
        val bitSet = BitSet()
        val other = bitSetOf(4)

        bitSet.or(other)
        other.set(5)

        assertEquals(listOf(4), bitSet.setBits())
    }

    @Test
    fun negativeIndices() {
        val bitSet = bitSetOf(1)

        assertFailsWith<IndexOutOfBoundsException> { bitSet.get(-1) }
        assertFailsWith<IndexOutOfBoundsException> { bitSet.set(-1) }
        assertFailsWith<IndexOutOfBoundsException> { bitSet.nextSetBit(-1) }
        assertEquals(listOf(1), bitSet.setBits())
    }

    @Test
    fun equalsAndHashCode() {
        assertEquals(BitSet(), BitSet())
        assertEquals(BitSet().hashCode(), BitSet().hashCode())

        val bitSet = bitSetOf(1, 64, 128)
        // The same bits are set in a different order, so the sets can have different capacities
        val sameBits = bitSetOf(128, 64, 1)
        assertEquals(bitSet, sameBits)
        assertEquals(bitSet.hashCode(), sameBits.hashCode())

        assertNotEquals(bitSet, bitSetOf(1, 64))
        assertNotEquals(bitSet, bitSetOf(1, 64, 129))
        assertNotEquals(bitSet, BitSet())
        assertFalse(bitSet.equals("BitSet"))
    }

    private fun bitSetOf(vararg indices: Int): BitSet {
        val bitSet = BitSet()
        for (index in indices) {
            bitSet.set(index)
        }
        return bitSet
    }

    private fun BitSet.setBits(): List<Int> = buildList {
        var index = nextSetBit(0)
        while (index >= 0) {
            add(index)
            index = nextSetBit(index + 1)
        }
    }
}
