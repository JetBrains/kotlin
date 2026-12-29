/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SegmentedLruMapTest {
    private val dropped = mutableListOf<Int>()

    private fun createMap(protectedSize: Int, probationalSize: Int): SegmentedLruMap<String, Int> =
        SegmentedLruMap(protectedSize, probationalSize) { dropped += it }

    @Test
    fun `test - eldest value that was not requested is dropped`() {
        val map = createMap(protectedSize = 1, probationalSize = 2)
        map.put("a", 1)
        map.put("b", 2)
        map.put("c", 3)

        assertEquals(listOf(1), dropped)
        assertNull(map["a"])
        assertEquals(2, map["b"])
    }

    @Test
    fun `test - new values do not push out a requested one`() {
        val map = createMap(protectedSize = 1, probationalSize = 1)
        map.put("a", 1)
        assertEquals(1, map["a"])
        map.put("b", 2)
        map.put("c", 3)
        map.put("d", 4)

        assertEquals(listOf(2, 3), dropped)
        assertEquals(1, map["a"])
    }

    @Test
    fun `test - value displaced from the protected queue is kept as probational`() {
        val map = createMap(protectedSize = 1, probationalSize = 1)
        map.put("a", 1)
        map["a"]
        map.put("b", 2)
        map["b"]
        assertEquals(emptyList(), dropped)

        map.put("c", 3)
        assertEquals(listOf(1), dropped)
        assertEquals(2, map["b"])
    }

    @Test
    fun `test - replaced values are dropped`() {
        val map = createMap(protectedSize = 1, probationalSize = 1)
        map.put("a", 1)
        map.put("a", 2)
        assertEquals(2, map["a"])
        map.put("a", 3)

        assertEquals(listOf(1, 2), dropped)
        assertEquals(3, map["a"])
    }

    @Test
    fun `test - clear drops all values`() {
        val map = createMap(protectedSize = 1, probationalSize = 1)
        map.put("a", 1)
        map["a"]
        map.put("b", 2)
        map.clear()

        assertEquals(listOf(1, 2), dropped)
        assertNull(map["a"])
        assertNull(map["b"])
    }
}
