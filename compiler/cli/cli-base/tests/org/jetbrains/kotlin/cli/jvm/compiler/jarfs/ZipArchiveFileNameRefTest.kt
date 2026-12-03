/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A [ZipArchiveFileNameRef] is split, compared and decoded on its UTF-8 bytes like the decoded name. */
class ZipArchiveFileNameRefTest {
    @Test
    fun splitPath() {
        assertSplitPath("p/q/A.class", "p/q", "A.class")
        assertSplitPath("A.class", "", "A.class")
        assertSplitPath("f/", "f", "")
        assertSplitPath("", "", "")
        // No byte of a non-ASCII char is a slash; U+802F is `E8 80 AF` in UTF-8.
        assertSplitPath("\u802F/\u00E9\u802F.class", "\u802F", "\u00E9\u802F.class")
    }

    @Test
    fun splitPathOfParent() {
        val [parent, _] = ref("a/b/c/D.class").splitPath()
        val [grandParent, name] = parent.splitPath()
        assertEquals("a/b", grandParent.toString())
        assertEquals("c", name.toString())
    }

    @Test
    fun refsWithTheSameBytesAreEqual() {
        val path = ref("p/q")
        val slice = ZipArchiveFileNameRef("x/p/q/A.class".toByteArray(), 2, 5)
        assertEquals(path, slice)
        assertEquals(path.hashCode(), slice.hashCode())
        assertEquals(path, ref("p/q/A.class").splitPath().first)
        assertEquals(ZipArchiveFileNameRef.EMPTY, ref("a").splitPath().first)
        assertEquals(ZipArchiveFileNameRef.EMPTY, ZipArchiveFileNameRef("abc".toByteArray(), 1, 1))
        assertEquals(ZipArchiveFileNameRef.EMPTY.hashCode(), ZipArchiveFileNameRef("abc".toByteArray(), 1, 1).hashCode())
        assertNotEquals(path, ref("p/r"))
        assertNotEquals(path, ref("p/q/"))
        assertFalse(path.equals("p/q"))
    }

    @Test
    fun refsAreMapKeys() {
        val map = hashMapOf(ref("p/q") to 1, ref("\u00E9") to 2)
        assertEquals(1, map[ZipArchiveFileNameRef("p/q/A.class".toByteArray(), 0, 3)])
        assertEquals(2, map[ref("\u00E9")])
        assertEquals(null, map[ref("p")])
    }

    @Test
    fun contentEquals() {
        for (name in listOf("", "A.class", "p/q/A.class", "\u00E9", "a\u00E9b", "\u802F.class", "\uD83D\uDE00")) {
            assertTrue(ref(name).contentEquals(name), name)
            for (other in listOf("", "A", "A.clas", "A.classX", "a\u00E9", "a\u00E9bc", "\u00E9b", "e", "\u802F", "\uD83D")) {
                if (other != name) assertFalse(ref(name).contentEquals(other), "$name vs $other")
            }
        }
    }

    @Test
    fun toStringDecodesUtf8() {
        assertEquals("p/\u00E9/\u802F.class", ref("p/\u00E9/\u802F.class").toString())
        assertEquals("\uFFFD", ZipArchiveFileNameRef(byteArrayOf(0xE9.toByte())).toString())
    }

    @Test
    fun asciiNameIsCharSequenceOfItsBytes() {
        // The short name starts inside the bytes of the path.
        val [_, name] = ref("p/q/A.class").splitPath()
        val sequence = name.asCharSequence()
        assertFalse(sequence is String)
        assertHasChars("A.class", sequence)
        assertHasChars("A.class", sequence.subSequence(0, 7))
        assertHasChars("clas", sequence.subSequence(2, 6))
        assertHasChars("s", sequence.subSequence(2, 7).subSequence(3, 4))
        assertHasChars("", sequence.subSequence(3, 3))
        assertHasChars("", ref("f/").splitPath().second.asCharSequence())
    }

    @Test
    fun asciiNameSequenceIsNoMapKey() {
        val sequence = ref("A.class").asCharSequence()
        assertThrows(IllegalStateException::class.java) { sequence.hashCode() }
        assertThrows(IllegalStateException::class.java) { sequence.equals("A.class") }
    }

    @Test
    fun nonAsciiNameIsDecodedString() {
        val [_, name] = ref("p/\u00E9.class").splitPath()
        assertEquals("\u00E9.class", name.asCharSequence())
    }

    private fun ref(name: String) = ZipArchiveFileNameRef(name.toByteArray(Charsets.UTF_8))

    private fun assertHasChars(expected: String, sequence: CharSequence) {
        assertEquals(expected, String(CharArray(sequence.length) { sequence[it] }))
        assertEquals(expected, sequence.toString())
    }

    private fun assertSplitPath(path: String, expectedParent: String, expectedName: String) {
        val [parent, name] = ref(path).splitPath()
        assertEquals(expectedParent, parent.toString(), path)
        assertEquals(expectedName, name.toString(), path)
    }
}
