/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

/**
 * The name of an entry of a zip archive, stored in a possibly shared immutable [bytes] in UTF-8 encoding from [start] until [end].
 *
 * The name is decoded only at the boundaries, by [toString] and [asCharSequence], or on comparison of non-ASCII names
 * Provided helpers allow comparisons and split without decoding (in most cases).
 * Allows to avoid strings and buffers allocation until they are needed.
 */
class ZipArchiveFileNameRef(
    private val bytes: ByteArray,
    private val start: Int = 0,
    private val end: Int = bytes.size,
) {
    /** The parent path before the last `/` and the short name after it; the parent path of a name without a `/` is empty. */
    fun splitPath(): Pair<ZipArchiveFileNameRef, ZipArchiveFileNameRef> {
        var slashIndex = end - 1
        while (slashIndex >= start && bytes[slashIndex] != SLASH) { // valid according to UTF-8 encoding
            slashIndex--
        }
        if (slashIndex < start) return Pair(EMPTY, this)
        return Pair(ZipArchiveFileNameRef(bytes, start, slashIndex), ZipArchiveFileNameRef(bytes, slashIndex + 1, end))
    }

    // Simple bytes comparison for ASCII names, decoded string comparison otherwise.
    fun contentEquals(string: String): Boolean {
        val length = end - start
        for (i in 0 until minOf(length, string.length)) {
            val byte = bytes[start + i].toInt()
            val char = string[i].code
            if (byte < 0 || char >= 0x80) return toString() == string
            if (byte != char) return false
        }
        // After equal ASCII chars, the rest of the longer side decodes to at least one more char.
        return length == string.length
    }

    fun asCharSequence(): CharSequence {
        for (i in start until end) {
            if (bytes[i] < 0) return toString()
        }
        return ByteArrayCharSequence(bytes, start, end)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ZipArchiveFileNameRef || end - start != other.end - other.start) return false
        for (i in 0 until end - start) {
            if (bytes[start + i] != other.bytes[other.start + i]) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var hash = 0
        for (i in start until end) {
            hash = 31 * hash + bytes[i]
        }
        return hash
    }

    override fun toString(): String = String(bytes, start, end - start, Charsets.UTF_8)

    /**
     * The chars of an ASCII name of [ZipArchiveFileNameRef.asCharSequence]. Enforced by construction.
     */
    private class ByteArrayCharSequence(private val bytes: ByteArray, private val start: Int, private val end: Int) : CharSequence {

        override fun hashCode(): Int {
            error("Do not try computing hashCode ByteArrayCharSequence")
        }

        override fun equals(other: Any?): Boolean {
            error("Do not try comparing ByteArrayCharSequence")
        }

        override val length get() = end - start

        override fun get(index: Int): Char = bytes[index + start].toInt().toChar()

        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            if (startIndex == 0 && endIndex == length) return this
            return ByteArrayCharSequence(bytes, start + startIndex, start + endIndex)
        }

        override fun toString(): String = String(bytes, start, length, Charsets.ISO_8859_1)
    }

    companion object {
        private const val SLASH = '/'.code.toByte()

        val EMPTY = ZipArchiveFileNameRef(ByteArray(0))
    }
}
