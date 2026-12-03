/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [ByteArrayCharSequence.toString] has the chars of [ByteArrayCharSequence.get]. */
class ByteArrayCharSequenceTest {
    @Test
    fun asciiArray() {
        assertToStringHasTheChars(ByteArrayCharSequence("p/A.class".toByteArray()), "p/A.class")
    }

    @Test
    fun subSequence() {
        val bytes = "p/q/A.class".toByteArray()
        assertToStringHasTheChars(ByteArrayCharSequence(bytes, 2, 5), "q/A")
        assertToStringHasTheChars(ByteArrayCharSequence(bytes).subSequence(4, 11), "A.class")
        assertToStringHasTheChars(ByteArrayCharSequence(bytes, 2, 11).subSequence(2, 3), "A")
    }

    @Test
    fun emptySequence() {
        assertToStringHasTheChars(ByteArrayCharSequence(ByteArray(0)), "")
        assertToStringHasTheChars(ByteArrayCharSequence("abc".toByteArray(), 1, 1), "")
    }

    @Test
    fun arrayWithNegativeByte() {
        val sequence = ByteArrayCharSequence(byteArrayOf('a'.code.toByte(), 0xE9.toByte(), 'b'.code.toByte()))
        assertToStringHasTheChars(sequence, null)
        assertToStringHasTheChars(sequence.subSequence(1, 3), null)
        assertToStringHasTheChars(sequence.subSequence(2, 3), "b")
    }

    private fun assertToStringHasTheChars(sequence: CharSequence, expected: String?) {
        val chars = String(CharArray(sequence.length) { sequence[it] })
        if (expected != null) assertEquals(expected, chars)
        assertEquals(chars, sequence.toString())
    }
}
