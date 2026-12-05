/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

/**
 * The implementation follows the behavior of `java.util.BitSet`, which is used on JVM.
 */
internal actual class BitSet actual constructor() {
    /**
     * The bit with index `i` is stored in the bit `i % 64` of the word `i / 64`.
     * The array can have trailing zero words, they don't affect [equals] and [hashCode].
     */
    private var words: LongArray = LongArray(1)

    actual fun get(bitIndex: Int): Boolean {
        checkIndex(bitIndex)
        val wordIndex = bitIndex shr BITS_PER_WORD_SHIFT
        // Only the six lowest bits of the shift distance are used, so `1L shl bitIndex` is the mask of the bit inside its word
        return wordIndex < words.size && words[wordIndex] and (1L shl bitIndex) != 0L
    }

    actual fun set(bitIndex: Int) {
        checkIndex(bitIndex)
        val wordIndex = bitIndex shr BITS_PER_WORD_SHIFT
        ensureCapacity(wordIndex + 1)
        words[wordIndex] = words[wordIndex] or (1L shl bitIndex)
    }

    actual fun or(set: BitSet) {
        if (this === set) return
        val otherWords = set.words
        ensureCapacity(set.wordsInUse())
        for (index in 0 until minOf(words.size, otherWords.size)) {
            words[index] = words[index] or otherWords[index]
        }
    }

    actual fun nextSetBit(fromIndex: Int): Int {
        checkIndex(fromIndex)
        var wordIndex = fromIndex shr BITS_PER_WORD_SHIFT
        if (wordIndex >= words.size) return -1

        // Drop the bits that precede `fromIndex` in its word
        var word = words[wordIndex] and (-1L shl fromIndex)
        while (true) {
            if (word != 0L) return (wordIndex shl BITS_PER_WORD_SHIFT) + word.countTrailingZeroBits()
            if (++wordIndex == words.size) return -1
            word = words[wordIndex]
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BitSet) return false

        val wordsInUse = wordsInUse()
        if (wordsInUse != other.wordsInUse()) return false
        for (index in 0 until wordsInUse) {
            if (words[index] != other.words[index]) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var hash = 1234L
        for (index in wordsInUse() - 1 downTo 0) {
            hash = hash xor (words[index] * (index + 1))
        }
        return ((hash shr 32) xor hash).toInt()
    }

    private fun wordsInUse(): Int {
        var result = words.size
        while (result > 0 && words[result - 1] == 0L) {
            result--
        }
        return result
    }

    private fun ensureCapacity(wordsRequired: Int) {
        if (words.size < wordsRequired) {
            words = words.copyOf(maxOf(2 * words.size, wordsRequired))
        }
    }

    private fun checkIndex(bitIndex: Int) {
        if (bitIndex < 0) throw IndexOutOfBoundsException("bitIndex < 0: $bitIndex")
    }

    private companion object {
        private const val BITS_PER_WORD_SHIFT = 6
    }
}
