/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.uuid

/**
 * Computes the SHA-1 digest of [input] and returns it as a 20-byte array.
 *
 * Used for name-based version 5 uuids only; SHA-1 is not used here for any security purpose.
 */
internal expect fun sha1(input: ByteArray): ByteArray

internal const val SHA1_DIGEST_SIZE_BYTES: Int = 20

/**
 * A portable SHA-1 implementation as specified by
 * [FIPS 180-4](https://nvlpubs.nist.gov/nistpubs/FIPS/NIST.FIPS.180-4.pdf).
 *
 * Only [Int] arithmetic is used to keep the implementation efficient on targets where [Long] operations are expensive (Kotlin/JS).
 */
internal fun sha1CommonImpl(input: ByteArray): ByteArray {
    val state = intArrayOf(0x67452301, 0xEFCDAB89.toInt(), 0x98BADCFE.toInt(), 0x10325476, 0xC3D2E1F0.toInt())

    val size = input.size
    val fullBlocks = size / 64
    for (blockIndex in 0 until fullBlocks) {
        sha1CompressBlock(state, input, blockIndex * 64)
    }

    // The message is padded with a single 1 bit, zeros and the 64-bit big-endian message length in bits,
    // so that the padded length is a multiple of 64 bytes. The padding takes one or two blocks.
    val tailSize = size % 64
    val padding = ByteArray(128)
    input.copyInto(padding, destinationOffset = 0, startIndex = fullBlocks * 64, endIndex = size)
    padding[tailSize] = 0x80.toByte()
    val paddingSize = if (tailSize < 56) 64 else 128
    // The length in bits is size * 8, computed without Long arithmetic.
    padding.setIntBigEndian(paddingSize - 8, size ushr 29)
    padding.setIntBigEndian(paddingSize - 4, size shl 3)
    for (offset in 0 until paddingSize step 64) {
        sha1CompressBlock(state, padding, offset)
    }

    val digest = ByteArray(SHA1_DIGEST_SIZE_BYTES)
    for (i in 0 until 5) {
        digest.setIntBigEndian(i * 4, state[i])
    }
    return digest
}

/**
 * Processes a single 64-byte block of [source] starting at [offset], updating the hash [state].
 *
 * The 80 rounds are fully unrolled, which makes it possible to keep the message schedule in 16 local variables
 * used as a circular buffer, and to rotate the roles of the five working variables from round to round
 * instead of moving their values. This makes the function about twice as fast as a straightforward loop-based version.
 *
 * Round `t` uses the working variables in the order `(A, B, C, D, E)` rotated by `t` positions, so that
 * the statement `E += A.rotateLeft(5) + f(B, C, D) + K + W[t]; B = B.rotateLeft(30)` is equivalent to the
 * reference `TEMP = A.rotateLeft(5) + f(B, C, D) + E + K + W[t]; E = D; D = C; C = B.rotateLeft(30); B = A; A = TEMP`.
 * For `t >= 16`, `W[t] = (W[t - 3] xor W[t - 8] xor W[t - 14] xor W[t - 16]).rotateLeft(1)` is stored in place of `W[t - 16]`.
 */
private fun sha1CompressBlock(state: IntArray, source: ByteArray, offset: Int) {
    var w0 = source.getIntBigEndian(offset + 0)
    var w1 = source.getIntBigEndian(offset + 4)
    var w2 = source.getIntBigEndian(offset + 8)
    var w3 = source.getIntBigEndian(offset + 12)
    var w4 = source.getIntBigEndian(offset + 16)
    var w5 = source.getIntBigEndian(offset + 20)
    var w6 = source.getIntBigEndian(offset + 24)
    var w7 = source.getIntBigEndian(offset + 28)
    var w8 = source.getIntBigEndian(offset + 32)
    var w9 = source.getIntBigEndian(offset + 36)
    var w10 = source.getIntBigEndian(offset + 40)
    var w11 = source.getIntBigEndian(offset + 44)
    var w12 = source.getIntBigEndian(offset + 48)
    var w13 = source.getIntBigEndian(offset + 52)
    var w14 = source.getIntBigEndian(offset + 56)
    var w15 = source.getIntBigEndian(offset + 60)

    var a = state[0]
    var b = state[1]
    var c = state[2]
    var d = state[3]
    var e = state[4]

    // Rounds 0..19: f = Ch(B, C, D), K = 0x5A827999
    e += a.rotateLeft(5) + ((b and c) or (b.inv() and d)) + 0x5A827999 + w0; b = b.rotateLeft(30)
    d += e.rotateLeft(5) + ((a and b) or (a.inv() and c)) + 0x5A827999 + w1; a = a.rotateLeft(30)
    c += d.rotateLeft(5) + ((e and a) or (e.inv() and b)) + 0x5A827999 + w2; e = e.rotateLeft(30)
    b += c.rotateLeft(5) + ((d and e) or (d.inv() and a)) + 0x5A827999 + w3; d = d.rotateLeft(30)
    a += b.rotateLeft(5) + ((c and d) or (c.inv() and e)) + 0x5A827999 + w4; c = c.rotateLeft(30)
    e += a.rotateLeft(5) + ((b and c) or (b.inv() and d)) + 0x5A827999 + w5; b = b.rotateLeft(30)
    d += e.rotateLeft(5) + ((a and b) or (a.inv() and c)) + 0x5A827999 + w6; a = a.rotateLeft(30)
    c += d.rotateLeft(5) + ((e and a) or (e.inv() and b)) + 0x5A827999 + w7; e = e.rotateLeft(30)
    b += c.rotateLeft(5) + ((d and e) or (d.inv() and a)) + 0x5A827999 + w8; d = d.rotateLeft(30)
    a += b.rotateLeft(5) + ((c and d) or (c.inv() and e)) + 0x5A827999 + w9; c = c.rotateLeft(30)
    e += a.rotateLeft(5) + ((b and c) or (b.inv() and d)) + 0x5A827999 + w10; b = b.rotateLeft(30)
    d += e.rotateLeft(5) + ((a and b) or (a.inv() and c)) + 0x5A827999 + w11; a = a.rotateLeft(30)
    c += d.rotateLeft(5) + ((e and a) or (e.inv() and b)) + 0x5A827999 + w12; e = e.rotateLeft(30)
    b += c.rotateLeft(5) + ((d and e) or (d.inv() and a)) + 0x5A827999 + w13; d = d.rotateLeft(30)
    a += b.rotateLeft(5) + ((c and d) or (c.inv() and e)) + 0x5A827999 + w14; c = c.rotateLeft(30)
    e += a.rotateLeft(5) + ((b and c) or (b.inv() and d)) + 0x5A827999 + w15; b = b.rotateLeft(30)
    w0 = (w13 xor w8 xor w2 xor w0).rotateLeft(1)
    d += e.rotateLeft(5) + ((a and b) or (a.inv() and c)) + 0x5A827999 + w0; a = a.rotateLeft(30)
    w1 = (w14 xor w9 xor w3 xor w1).rotateLeft(1)
    c += d.rotateLeft(5) + ((e and a) or (e.inv() and b)) + 0x5A827999 + w1; e = e.rotateLeft(30)
    w2 = (w15 xor w10 xor w4 xor w2).rotateLeft(1)
    b += c.rotateLeft(5) + ((d and e) or (d.inv() and a)) + 0x5A827999 + w2; d = d.rotateLeft(30)
    w3 = (w0 xor w11 xor w5 xor w3).rotateLeft(1)
    a += b.rotateLeft(5) + ((c and d) or (c.inv() and e)) + 0x5A827999 + w3; c = c.rotateLeft(30)

    // Rounds 20..39: f = Parity(B, C, D), K = 0x6ED9EBA1
    w4 = (w1 xor w12 xor w6 xor w4).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + 0x6ED9EBA1 + w4; b = b.rotateLeft(30)
    w5 = (w2 xor w13 xor w7 xor w5).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + 0x6ED9EBA1 + w5; a = a.rotateLeft(30)
    w6 = (w3 xor w14 xor w8 xor w6).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + 0x6ED9EBA1 + w6; e = e.rotateLeft(30)
    w7 = (w4 xor w15 xor w9 xor w7).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + 0x6ED9EBA1 + w7; d = d.rotateLeft(30)
    w8 = (w5 xor w0 xor w10 xor w8).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + 0x6ED9EBA1 + w8; c = c.rotateLeft(30)
    w9 = (w6 xor w1 xor w11 xor w9).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + 0x6ED9EBA1 + w9; b = b.rotateLeft(30)
    w10 = (w7 xor w2 xor w12 xor w10).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + 0x6ED9EBA1 + w10; a = a.rotateLeft(30)
    w11 = (w8 xor w3 xor w13 xor w11).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + 0x6ED9EBA1 + w11; e = e.rotateLeft(30)
    w12 = (w9 xor w4 xor w14 xor w12).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + 0x6ED9EBA1 + w12; d = d.rotateLeft(30)
    w13 = (w10 xor w5 xor w15 xor w13).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + 0x6ED9EBA1 + w13; c = c.rotateLeft(30)
    w14 = (w11 xor w6 xor w0 xor w14).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + 0x6ED9EBA1 + w14; b = b.rotateLeft(30)
    w15 = (w12 xor w7 xor w1 xor w15).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + 0x6ED9EBA1 + w15; a = a.rotateLeft(30)
    w0 = (w13 xor w8 xor w2 xor w0).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + 0x6ED9EBA1 + w0; e = e.rotateLeft(30)
    w1 = (w14 xor w9 xor w3 xor w1).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + 0x6ED9EBA1 + w1; d = d.rotateLeft(30)
    w2 = (w15 xor w10 xor w4 xor w2).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + 0x6ED9EBA1 + w2; c = c.rotateLeft(30)
    w3 = (w0 xor w11 xor w5 xor w3).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + 0x6ED9EBA1 + w3; b = b.rotateLeft(30)
    w4 = (w1 xor w12 xor w6 xor w4).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + 0x6ED9EBA1 + w4; a = a.rotateLeft(30)
    w5 = (w2 xor w13 xor w7 xor w5).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + 0x6ED9EBA1 + w5; e = e.rotateLeft(30)
    w6 = (w3 xor w14 xor w8 xor w6).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + 0x6ED9EBA1 + w6; d = d.rotateLeft(30)
    w7 = (w4 xor w15 xor w9 xor w7).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + 0x6ED9EBA1 + w7; c = c.rotateLeft(30)

    // Rounds 40..59: f = Maj(B, C, D), K = 0x8F1BBCDC
    w8 = (w5 xor w0 xor w10 xor w8).rotateLeft(1)
    e += a.rotateLeft(5) + ((b and c) or (d and (b or c))) + SHA1_K3 + w8; b = b.rotateLeft(30)
    w9 = (w6 xor w1 xor w11 xor w9).rotateLeft(1)
    d += e.rotateLeft(5) + ((a and b) or (c and (a or b))) + SHA1_K3 + w9; a = a.rotateLeft(30)
    w10 = (w7 xor w2 xor w12 xor w10).rotateLeft(1)
    c += d.rotateLeft(5) + ((e and a) or (b and (e or a))) + SHA1_K3 + w10; e = e.rotateLeft(30)
    w11 = (w8 xor w3 xor w13 xor w11).rotateLeft(1)
    b += c.rotateLeft(5) + ((d and e) or (a and (d or e))) + SHA1_K3 + w11; d = d.rotateLeft(30)
    w12 = (w9 xor w4 xor w14 xor w12).rotateLeft(1)
    a += b.rotateLeft(5) + ((c and d) or (e and (c or d))) + SHA1_K3 + w12; c = c.rotateLeft(30)
    w13 = (w10 xor w5 xor w15 xor w13).rotateLeft(1)
    e += a.rotateLeft(5) + ((b and c) or (d and (b or c))) + SHA1_K3 + w13; b = b.rotateLeft(30)
    w14 = (w11 xor w6 xor w0 xor w14).rotateLeft(1)
    d += e.rotateLeft(5) + ((a and b) or (c and (a or b))) + SHA1_K3 + w14; a = a.rotateLeft(30)
    w15 = (w12 xor w7 xor w1 xor w15).rotateLeft(1)
    c += d.rotateLeft(5) + ((e and a) or (b and (e or a))) + SHA1_K3 + w15; e = e.rotateLeft(30)
    w0 = (w13 xor w8 xor w2 xor w0).rotateLeft(1)
    b += c.rotateLeft(5) + ((d and e) or (a and (d or e))) + SHA1_K3 + w0; d = d.rotateLeft(30)
    w1 = (w14 xor w9 xor w3 xor w1).rotateLeft(1)
    a += b.rotateLeft(5) + ((c and d) or (e and (c or d))) + SHA1_K3 + w1; c = c.rotateLeft(30)
    w2 = (w15 xor w10 xor w4 xor w2).rotateLeft(1)
    e += a.rotateLeft(5) + ((b and c) or (d and (b or c))) + SHA1_K3 + w2; b = b.rotateLeft(30)
    w3 = (w0 xor w11 xor w5 xor w3).rotateLeft(1)
    d += e.rotateLeft(5) + ((a and b) or (c and (a or b))) + SHA1_K3 + w3; a = a.rotateLeft(30)
    w4 = (w1 xor w12 xor w6 xor w4).rotateLeft(1)
    c += d.rotateLeft(5) + ((e and a) or (b and (e or a))) + SHA1_K3 + w4; e = e.rotateLeft(30)
    w5 = (w2 xor w13 xor w7 xor w5).rotateLeft(1)
    b += c.rotateLeft(5) + ((d and e) or (a and (d or e))) + SHA1_K3 + w5; d = d.rotateLeft(30)
    w6 = (w3 xor w14 xor w8 xor w6).rotateLeft(1)
    a += b.rotateLeft(5) + ((c and d) or (e and (c or d))) + SHA1_K3 + w6; c = c.rotateLeft(30)
    w7 = (w4 xor w15 xor w9 xor w7).rotateLeft(1)
    e += a.rotateLeft(5) + ((b and c) or (d and (b or c))) + SHA1_K3 + w7; b = b.rotateLeft(30)
    w8 = (w5 xor w0 xor w10 xor w8).rotateLeft(1)
    d += e.rotateLeft(5) + ((a and b) or (c and (a or b))) + SHA1_K3 + w8; a = a.rotateLeft(30)
    w9 = (w6 xor w1 xor w11 xor w9).rotateLeft(1)
    c += d.rotateLeft(5) + ((e and a) or (b and (e or a))) + SHA1_K3 + w9; e = e.rotateLeft(30)
    w10 = (w7 xor w2 xor w12 xor w10).rotateLeft(1)
    b += c.rotateLeft(5) + ((d and e) or (a and (d or e))) + SHA1_K3 + w10; d = d.rotateLeft(30)
    w11 = (w8 xor w3 xor w13 xor w11).rotateLeft(1)
    a += b.rotateLeft(5) + ((c and d) or (e and (c or d))) + SHA1_K3 + w11; c = c.rotateLeft(30)

    // Rounds 60..79: f = Parity(B, C, D), K = 0xCA62C1D6
    w12 = (w9 xor w4 xor w14 xor w12).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + SHA1_K4 + w12; b = b.rotateLeft(30)
    w13 = (w10 xor w5 xor w15 xor w13).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + SHA1_K4 + w13; a = a.rotateLeft(30)
    w14 = (w11 xor w6 xor w0 xor w14).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + SHA1_K4 + w14; e = e.rotateLeft(30)
    w15 = (w12 xor w7 xor w1 xor w15).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + SHA1_K4 + w15; d = d.rotateLeft(30)
    w0 = (w13 xor w8 xor w2 xor w0).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + SHA1_K4 + w0; c = c.rotateLeft(30)
    w1 = (w14 xor w9 xor w3 xor w1).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + SHA1_K4 + w1; b = b.rotateLeft(30)
    w2 = (w15 xor w10 xor w4 xor w2).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + SHA1_K4 + w2; a = a.rotateLeft(30)
    w3 = (w0 xor w11 xor w5 xor w3).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + SHA1_K4 + w3; e = e.rotateLeft(30)
    w4 = (w1 xor w12 xor w6 xor w4).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + SHA1_K4 + w4; d = d.rotateLeft(30)
    w5 = (w2 xor w13 xor w7 xor w5).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + SHA1_K4 + w5; c = c.rotateLeft(30)
    w6 = (w3 xor w14 xor w8 xor w6).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + SHA1_K4 + w6; b = b.rotateLeft(30)
    w7 = (w4 xor w15 xor w9 xor w7).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + SHA1_K4 + w7; a = a.rotateLeft(30)
    w8 = (w5 xor w0 xor w10 xor w8).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + SHA1_K4 + w8; e = e.rotateLeft(30)
    w9 = (w6 xor w1 xor w11 xor w9).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + SHA1_K4 + w9; d = d.rotateLeft(30)
    w10 = (w7 xor w2 xor w12 xor w10).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + SHA1_K4 + w10; c = c.rotateLeft(30)
    w11 = (w8 xor w3 xor w13 xor w11).rotateLeft(1)
    e += a.rotateLeft(5) + (b xor c xor d) + SHA1_K4 + w11; b = b.rotateLeft(30)
    w12 = (w9 xor w4 xor w14 xor w12).rotateLeft(1)
    d += e.rotateLeft(5) + (a xor b xor c) + SHA1_K4 + w12; a = a.rotateLeft(30)
    w13 = (w10 xor w5 xor w15 xor w13).rotateLeft(1)
    c += d.rotateLeft(5) + (e xor a xor b) + SHA1_K4 + w13; e = e.rotateLeft(30)
    w14 = (w11 xor w6 xor w0 xor w14).rotateLeft(1)
    b += c.rotateLeft(5) + (d xor e xor a) + SHA1_K4 + w14; d = d.rotateLeft(30)
    w15 = (w12 xor w7 xor w1 xor w15).rotateLeft(1)
    a += b.rotateLeft(5) + (c xor d xor e) + SHA1_K4 + w15; c = c.rotateLeft(30)

    state[0] += a
    state[1] += b
    state[2] += c
    state[3] += d
    state[4] += e
}

private const val SHA1_K3: Int = 0x8F1BBCDC.toInt()
private const val SHA1_K4: Int = 0xCA62C1D6.toInt()

private fun ByteArray.getIntBigEndian(index: Int): Int =
    ((this[index].toInt() and 0xFF) shl 24) or
            ((this[index + 1].toInt() and 0xFF) shl 16) or
            ((this[index + 2].toInt() and 0xFF) shl 8) or
            (this[index + 3].toInt() and 0xFF)

private fun ByteArray.setIntBigEndian(index: Int, value: Int) {
    this[index] = (value ushr 24).toByte()
    this[index + 1] = (value ushr 16).toByte()
    this[index + 2] = (value ushr 8).toByte()
    this[index + 3] = value.toByte()
}
