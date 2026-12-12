/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * Tests the index contract of [ImmutableArrayMap] directly: writes reject negative indices, and reads return `null` for them. Owners never
 * produce negative indices, so this contract can't be tested through them.
 *
 * The main functionality test of [ImmutableArrayMap], which covers all representations and the transitions between them, is
 * [AttributeArrayOwnerTest]. It exercises the map through its owner.
 */
class ImmutableArrayMapIndexTest {
    /**
     * Returns maps in every representation, with the non-negative indices `0`, `2`, `4`, and so on.
     */
    private fun mapsOfAllRepresentations(): List<ImmutableArrayMap<String>> =
        (0..MAX_TESTED_SIZE).map { size ->
            (0 until size).fold(ImmutableArrayMap.empty<String>()) { map, i -> map.plus(2 * i, "value at ${2 * i}") }
        }

    @Test
    fun negativeIndicesAreRejectedByWrites() {
        for (map in mapsOfAllRepresentations()) {
            for (index in NEGATIVE_INDICES) {
                val context = "for index $index in ${map::class.simpleName} with ${map.size} entries"
                assertThrows(IllegalArgumentException::class.java, { map.plus(index, "value") }) {
                    "`plus` didn't reject the index $context"
                }
                assertThrows(IllegalArgumentException::class.java, { map.minus(index) }) {
                    "`minus` didn't reject the index $context"
                }
            }
        }
    }

    @Test
    fun negativeIndicesAreAbsentForReads() {
        for (map in mapsOfAllRepresentations()) {
            for (index in NEGATIVE_INDICES) {
                assertNull(map[index]) { "`get` didn't return `null` for index $index in ${map::class.simpleName}" }
            }
        }
    }

    @Test
    fun indexZeroIsAccepted() {
        for (map in mapsOfAllRepresentations()) {
            val context = "in ${map::class.simpleName} with ${map.size} entries"
            val mapWithNewValue = map.plus(0, "new value")
            assertEquals("new value", mapWithNewValue[0]) { "Unexpected value at 0 after `plus` $context" }
            assertNull(map.minus(0)[0]) { "Unexpected value at 0 after `minus` $context" }
        }
    }

    private companion object {
        /**
         * Enough entries to reach every representation, including [LargeImmutableArrayMap].
         */
        const val MAX_TESTED_SIZE = 6

        val NEGATIVE_INDICES = listOf(-1, -2, Int.MIN_VALUE)
    }
}
