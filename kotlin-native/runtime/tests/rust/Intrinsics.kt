/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.math.hypot
import kotlin.math.nextTowards
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt
import kotlin.native.getLongAt
import kotlin.native.runtime.GC
import kotlin.native.setLongAt
import kotlin.time.TimeSource

private fun arrays() {
    val bytes = ByteArray(9)
    bytes.setLongAt(1, 0x0102030405060708)
    check(bytes.contentEquals(byteArrayOf(0, 8, 7, 6, 5, 4, 3, 2, 1)))
    check(bytes.getLongAt(1) == 0x0102030405060708L)
    check(runCatching { bytes.getLongAt(2) }.exceptionOrNull() is IndexOutOfBoundsException)
    check(runCatching { bytes.fill(0, 3, 2) }.exceptionOrNull() is IllegalArgumentException)

    val refs = Array(4) { Any() }
    val original = refs.copyOf()
    refs.copyInto(refs, destinationOffset = 1, endIndex = 3)
    GC.collect()
    check((1..3).all { refs[it] === original[it - 1] })
    refs.copyInto(refs, startIndex = 1)
    check((0..2).all { refs[it] === original[it] })
}

private fun strings() {
    val latin = "café".toCharArray().concatToString()
    val wide = byteArrayOf(99, 97, 102, -61, -87).decodeToString()
    check(latin == wide && latin.hashCode() == wide.hashCode())
    check(latin.compareTo(wide) == 0 && latin.indexOf(wide, -1) == 0)
    val mixed = latin + "🌊" + wide
    check(mixed.substring(5, 6) == "\uDF0A")
    check(mixed.replace('é', 'λ') == "cafλ🌊cafλ")
    check(mixed.encodeToByteArray().decodeToString() == mixed)
    check(mixed.indexOf("fé", 3) == 8)
    check(mixed.lastIndexOf('é') == 9)
    check(mixed.indexOf("", 20) == mixed.length)
    val truncated = byteArrayOf(-16, -97, -104)
    check(truncated.decodeToString() == "\uFFFD")
    check(runCatching { truncated.decodeToString(throwOnInvalidSequence = true) }.exceptionOrNull() is CharacterCodingException)
    check(runCatching { mixed.encodeToByteArray(4, 5, throwOnInvalidSequence = true) }.exceptionOrNull() is CharacterCodingException)
}

private fun canonicalEquivalence() {
    val pattern = Regex("café", RegexOption.CANON_EQ)
    check(pattern.matches("cafe\u0301"))
    check(!pattern.matches("cafe\u0300"))
    // Both sides decompose to A plus a dot above and a macron.
    check(Regex("\u01E0", RegexOption.CANON_EQ).matches("\u0226\u0304"))
    check(Regex("A\u0307\u0304", RegexOption.CANON_EQ).matches("\u01E0"))
}

private fun numbers() {
    check(Long.MIN_VALUE.toString(16) == "-8000000000000000")
    check(Long.MAX_VALUE.toString(36) == "1y2p0ij32e8e7")
    check(buildString { append(Int.MIN_VALUE).append('/').append(Long.MIN_VALUE) } == "-2147483648/-9223372036854775808")
    check(round(2.5) == 2.0 && round(3.5) == 4.0)
    check(round(-0.5).toBits() == (-0.0).toBits())
    check(0.0.nextTowards(-0.0).toBits() == (-0.0).toBits())
    check((-1.0).pow(Double.POSITIVE_INFINITY).isNaN())
    check(hypot(Float.NaN, Float.NEGATIVE_INFINITY) == Float.POSITIVE_INFINITY)
    check(Double.NaN.toInt() == 0 && Double.POSITIVE_INFINITY.toLong() == Long.MAX_VALUE)
}

private inline fun measure(name: String, operations: Int, block: (Int) -> Int) {
    val samples = LongArray(7)
    var checksum = 0
    repeat(10) { round ->
        GC.collect()
        val start = TimeSource.Monotonic.markNow()
        var result = 0
        repeat(operations) { i -> result = result * 31 + block(i + round) }
        val elapsed = start.elapsedNow().inWholeNanoseconds
        checksum = checksum * 31 + result
        if (round >= 3) samples[round - 3] = elapsed
    }
    samples.sort()
    println("$name median_ns_per_op=${samples[3].toDouble() / operations} checksum=$checksum")
}

private fun benchmark() {
    val words = IntArray(1025) { it }
    measure("copy-4KiB", 50_000) { i ->
        val offset = i and 1
        words[512] = i
        words.copyInto(words, offset, 1 - offset, 1025 - offset)
        words[511 + offset * 2]
    }
    val text = "abcdefgh".repeat(128)
    measure("search-1024-chars", 100_000) { i -> text.indexOf('z', i and 31) }
    val mixed = "café/水/🌊".repeat(128)
    measure("encode-mixed", 2_000) { i ->
        val encoded = mixed.encodeToByteArray(i % 9)
        encoded.size + encoded[i % encoded.size]
    }
    measure("format-long", 50_000) { i -> (i * 5916083418721L).toString().hashCode() }
    measure("sqrt-round", 500_000) { i -> round(sqrt(i.toDouble())).toInt() }
}

fun main(args: Array<String>) {
    arrays()
    strings()
    canonicalEquivalence()
    numbers()
    println("OK")
    if ("--benchmark" in args) benchmark()
}
