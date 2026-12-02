/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.test.utils

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowsPathShortenerTest {
    @Test
    fun shortensLongPartsDeterministicallyAndWithinTheMaximumLength() {
        val part = "a".repeat(100)

        val result = maybeShortenWindowsPathPart(part, isWindows = true)

        assertEquals(result, maybeShortenWindowsPathPart(part, isWindows = true))
        assertTrue(result.length <= WINDOWS_PATH_MAX_LENGTH)
        assertNotEquals(result, maybeShortenWindowsPathPart("b".repeat(100), isWindows = true))
    }

    @Test
    fun shortensLongPathsDeterministicallyAndKeepsTheLastPart() {
        val pathParts = listOf("first", "a".repeat(100), "last")

        val result = maybeShortenWindowsPath(pathParts, isWindows = true)

        assertEquals(result, maybeShortenWindowsPath(pathParts, isWindows = true))
        assertEquals(2, result.size)
        assertEquals("last", result.last())
    }

    @Test
    fun doesNotShortenTwoOrFewerPathParts() {
        assertEquals(listOf("one"), maybeShortenWindowsPath(listOf("one"), isWindows = true))
        assertEquals(listOf("one", "two"), maybeShortenWindowsPath(listOf("one", "two"), isWindows = true))
    }

    @Test
    fun doesNotShortenShortPathParts() {
        assertEquals("short", maybeShortenWindowsPathPart("short", isWindows = true))
    }

    @Test
    fun doesNothingOnNonWindows() {
        val pathParts = listOf("first", "a".repeat(100), "last")
        val part = "a".repeat(100)

        assertEquals(pathParts, maybeShortenWindowsPath(pathParts, isWindows = false))
        assertEquals(part, maybeShortenWindowsPathPart(part, isWindows = false))
    }

    @Test
    fun distinguishesInputsWithTheSameStringHashCode() {
        val firstPart = "p".repeat(20) + "Aa".repeat(20) + "s".repeat(20)
        val secondPart = "p".repeat(20) + "BB".repeat(20) + "s".repeat(20)
        val firstPath = listOf("root", firstPart, "last")
        val secondPath = listOf("root", secondPart, "last")

        assertEquals(firstPart.hashCode(), secondPart.hashCode())
        assertEquals(firstPart.take(20), secondPart.take(20))
        assertEquals(firstPart.takeLast(20), secondPart.takeLast(20))
        assertEquals(firstPath.joinToString().hashCode(), secondPath.joinToString().hashCode())
        assertNotEquals(
            maybeShortenWindowsPathPart(firstPart, isWindows = true),
            maybeShortenWindowsPathPart(secondPart, isWindows = true)
        )
        assertNotEquals(
            maybeShortenWindowsPath(firstPath, isWindows = true),
            maybeShortenWindowsPath(secondPath, isWindows = true)
        )
    }

    private companion object {
        const val WINDOWS_PATH_MAX_LENGTH = 58
    }
}
