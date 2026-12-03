/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.uuid

import kotlin.random.Random
import kotlin.test.*
import kotlin.uuid.SHA1_DIGEST_SIZE_BYTES
import kotlin.uuid.Uuid
import kotlin.uuid.sha1
import kotlin.uuid.sha1CommonImpl

class UuidV5Test {

    @Test
    fun namespaces() {
        assertEquals(Uuid.parse("6ba7b810-9dad-11d1-80b4-00c04fd430c8"), Uuid.NAMESPACE_DNS)
        assertEquals(Uuid.parse("6ba7b811-9dad-11d1-80b4-00c04fd430c8"), Uuid.NAMESPACE_URL)
        assertEquals(Uuid.parse("6ba7b812-9dad-11d1-80b4-00c04fd430c8"), Uuid.NAMESPACE_OID)
        assertEquals(Uuid.parse("6ba7b814-9dad-11d1-80b4-00c04fd430c8"), Uuid.NAMESPACE_X500)
    }

    @Test
    fun knownValues() {
        // RFC 9562, Appendix A.4
        assertV5("2ed6657d-e927-568b-95e1-2665a8aea6a2", Uuid.NAMESPACE_DNS, "www.example.com")
        // The values below were computed using Python's uuid.uuid5
        assertV5("ede52729-c277-50a4-953b-aa5386062ccd", Uuid.NAMESPACE_URL, "https://kotlinlang.org/")
        assertV5("106dd502-8b3e-50db-80ed-1134f5c18eae", Uuid.NAMESPACE_OID, "1.3.6.1.4.1")
        assertV5("31897bd5-93fb-58d7-bfd2-5d685786298d", Uuid.NAMESPACE_X500, "CN=Kotlin,O=JetBrains")
        assertV5("4ebd0208-8328-5d69-8c44-ec50939c0967", Uuid.NAMESPACE_DNS, "")
        assertV5("16b43768-e42b-5757-9f09-d7b8b5f1fd2f", Uuid.NAMESPACE_URL, "ünïcødé/日本語/🙂")
        assertV5("062a6b1a-ddc3-5fcc-b238-790846e533d6", Uuid.NAMESPACE_DNS, "a".repeat(1000))
        assertV5("af9c16e2-8302-58b5-9ae5-572e75632b37", Uuid.parse("550e8400-e29b-41d4-a716-446655440000"), "kotlin")
    }

    @Test
    fun specialNamespaces() {
        // Any uuid can be a namespace, including the nil and max uuids. Computed using Python's uuid.uuid5
        assertV5("e129f27c-5103-5c5c-844b-cdf0a15e160d", Uuid.NIL, "")
        assertV5("3b24c15b-1273-5628-ade4-fc67c6ede500", Uuid.NIL, "randomtext")
        assertV5("1d89ae03-0fa5-52aa-b25c-ffa8907afd7b", Uuid.parse("ffffffff-ffff-ffff-ffff-ffffffffffff"), "kotlin")
    }

    @Test
    fun unpairedSurrogates() {
        // Strings with an unpaired surrogate have no UTF-8 representation, and platforms disagree on how
        // to replace it when encoding (e.g. '?' on the JVM, U+FFFD elsewhere), so generateV5 rejects them
        // to guarantee the same uuid for the same name on all platforms.
        val invalidNames = listOf(
            "\uD800",                // lone high surrogate
            "\uDC00",                // lone low surrogate
            "\uDC00\uD800",          // reversed surrogate pair
            "www.example.com\uD83D", // high surrogate at the end
            "\uDE00www.example.com", // low surrogate at the start
            "a\uD800b",              // high surrogate followed by a non-surrogate char
            "\uD83D\uD83D\uDE00",    // high surrogate followed by a valid pair
        )
        for (name in invalidNames) {
            assertFailsWith<CharacterCodingException>("name: ${name.map { it.code.toString(16) }}") {
                Uuid.generateV5(Uuid.NAMESPACE_DNS, name)
            }
        }

        // Valid surrogate pairs are encoded as 4-byte UTF-8 sequences. Computed using Python's uuid.uuid5
        assertV5("52096f1e-2b44-5520-929f-9e587f0f4899", Uuid.NAMESPACE_DNS, "\uD83D\uDE00")
        // As documented, a name with unpaired surrogates can still be used by encoding it explicitly
        assertEquals(5, Uuid.generateV5(Uuid.NAMESPACE_DNS, "\uD800".encodeToByteArray()).version)
    }

    private fun assertV5(expected: String, namespace: Uuid, name: String) {
        assertEquals(expected, Uuid.generateV5(namespace, name).toHexDashString(), "namespace: $namespace, name: \"$name\"")
        assertEquals(expected, Uuid.generateV5(namespace, name.encodeToByteArray()).toHexDashString(), "namespace: $namespace, name: \"$name\"")
    }

    @Test
    fun sha1KnownValues() {
        // FIPS 180-4 / NIST CSRC examples
        assertSha1("da39a3ee5e6b4b0d3255bfef95601890afd80709", "")
        assertSha1("a9993e364706816aba3e25717850c26c9cd0d89d", "abc")
        assertSha1("84983e441c3bd26ebaae4aa1f95129e5e54670f1", "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq")
        assertSha1(
            "a49b2446a02c645bf419f995b67091253a04a259",
            "abcdefghbcdefghicdefghijdefghijkefghijklfghijklmghijklmnhijklmnoijklmnopjklmnopqklmnopqrlmnopqrsmnopqrstnopqrstu"
        )
        assertSha1("34aa973cd4c4daa4f61eeb2bdbad27316534016f", "a".repeat(1_000_000))
    }

    @Test
    fun sha1BinaryKnownValues() {
        // Bytes with the high bit set exercise the signed Byte to Int conversion. Computed with Python's hashlib and shasum
        assertSha1("4916d6bdb7f78e6803698cab32d1586ea457dfc8", ByteArray(256) { it.toByte() })
        assertSha1("c78ebd3c85a39a596d9f5cfd2b8d240bc1b9c125", byteArrayOf(0x80.toByte()))
        assertSha1("ffc6261e487efa8c7442069f71acfc4aa826993d", ByteArray(64) { -1 })
        assertSha1("c2fbe7c95d9be373d9bb6ee58fb3a24411e1a2a8", ByteArray(1000) { -1 })
        assertSha1("8e8832c642a6a38c74c17fc92ccedc266c108e6c", ByteArray(55))
    }

    private fun assertSha1(expectedHex: String, message: String) = assertSha1(expectedHex, message.encodeToByteArray())

    @OptIn(ExperimentalStdlibApi::class)
    private fun assertSha1(expectedHex: String, bytes: ByteArray) {
        assertEquals(expectedHex, sha1CommonImpl(bytes).toHexString(), "sha1CommonImpl of message of length ${bytes.size}")
        assertEquals(expectedHex, sha1(bytes).toHexString(), "sha1 of message of length ${bytes.size}")
    }

    // Property-based style tests: no property-testing library is available to stdlib tests,
    // so the properties are checked against inputs produced by a fixed-seed Random.

    @Test
    fun v5StructureProperty() = forAllSeeded { random ->
        val namespace = random.nextUuid()
        val name = random.nextBytes(random.nextInt(0, 300))
        val uuid = Uuid.generateV5(namespace, name)

        assertEquals(5, uuid.version, "Wrong version of $uuid for namespace $namespace and name of size ${name.size}")
        assertTrue(uuid.isIetfVariant, "Wrong variant of $uuid for namespace $namespace and name of size ${name.size}")
    }

    @Test
    fun v5DeterminismProperty() = forAllSeeded { random ->
        val namespace = random.nextUuid()
        val name = random.nextBytes(random.nextInt(0, 300))
        val uuid = Uuid.generateV5(namespace, name)

        // Equal inputs produce equal outputs, regardless of the arrays identity
        assertEquals(uuid, Uuid.generateV5(Uuid.fromByteArray(namespace.toByteArray()), name.copyOf()))
        // The input array is not modified
        assertEquals(uuid, Uuid.generateV5(namespace, name))
        // Round trips through other representations
        assertEquals(uuid, Uuid.parse(uuid.toString()))
        assertEquals(uuid, Uuid.fromByteArray(uuid.toByteArray()))
    }

    @Test
    fun v5MatchesHashDefinitionProperty() = forAllSeeded { random ->
        val namespace = random.nextUuid()
        val name = random.nextBytes(random.nextInt(0, 300))
        val hash = sha1CommonImpl(namespace.toByteArray() + name)

        val expected = hash.copyOf(Uuid.SIZE_BYTES)
        expected[6] = ((expected[6].toInt() and 0x0F) or 0x50).toByte()
        expected[8] = ((expected[8].toInt() and 0x3F) or 0x80).toByte()

        assertEquals(Uuid.fromByteArray(expected), Uuid.generateV5(namespace, name))
    }

    @Test
    fun v5StringOverloadProperty() = forAllSeeded { random ->
        val namespace = random.nextUuid()
        val name = random.nextString(random.nextInt(0, 100))
        assertEquals(Uuid.generateV5(namespace, name.encodeToByteArray()), Uuid.generateV5(namespace, name))
    }

    @Test
    fun v5InjectivityProperty() = forAllSeeded { random ->
        val namespace = random.nextUuid()
        val name = random.nextBytes(random.nextInt(1, 100))

        val otherName = name.copyOf()
        val flippedIndex = random.nextInt(otherName.size)
        otherName[flippedIndex] = (otherName[flippedIndex].toInt() xor (1 shl random.nextInt(8))).toByte()
        assertNotEquals(Uuid.generateV5(namespace, name), Uuid.generateV5(namespace, otherName))

        var otherNamespace = random.nextUuid()
        while (otherNamespace == namespace) otherNamespace = random.nextUuid()
        assertNotEquals(Uuid.generateV5(namespace, name), Uuid.generateV5(otherNamespace, name))

        // Appending a byte changes the hashed input length, and hence the uuid
        assertNotEquals(Uuid.generateV5(namespace, name), Uuid.generateV5(namespace, name + 0))
    }

    @Test
    fun sha1PaddingBoundariesProperty() = forAllSeeded(iterations = 10) { random ->
        // Lengths around the 55/56/64 bytes padding boundaries, for several block counts
        for (blocks in 0..3) {
            for (delta in -2..9) {
                val size = blocks * 64 + 55 + delta
                if (size < 0) continue
                val message = random.nextBytes(size)
                val digest = sha1CommonImpl(message)
                assertEquals(SHA1_DIGEST_SIZE_BYTES, digest.size)
                assertContentEquals(digest, sha1(message), "Message of size $size")
                assertContentEquals(digest, sha1CommonImpl(message.copyOf()), "Message of size $size")
            }
        }
    }

    @Test
    fun sha1SensitivityProperty() = forAllSeeded { random ->
        val message = random.nextBytes(random.nextInt(1, 200))
        val digest = sha1CommonImpl(message)

        val changed = message.copyOf()
        val index = random.nextInt(changed.size)
        changed[index] = (changed[index].toInt() xor (1 shl random.nextInt(8))).toByte()
        assertFalse(digest.contentEquals(sha1CommonImpl(changed)), "Flipping a bit at byte $index did not change the digest")

        // Extending a message with zero bytes changes its length, and hence its digest
        assertFalse(digest.contentEquals(sha1CommonImpl(message + 0)), "Appending a zero byte did not change the digest")
    }
}

private val Uuid.version: Int
    get() = toLongs { mostSignificantBits, _ -> ((mostSignificantBits shr 12) and 0xF).toInt() }

private val Uuid.isIetfVariant: Boolean
    get() = toULongs { _, leastSignificantBits -> (leastSignificantBits shr 62) == 2uL }

private const val DEFAULT_ITERATIONS = 200

/**
 * Runs [property] [iterations] times, each time with a [Random] derived from a fixed seed,
 * reporting the seed of a failed iteration so that it can be reproduced.
 */
internal inline fun forAllSeeded(iterations: Int = DEFAULT_ITERATIONS, property: (Random) -> Unit) {
    val seeds = Random(0x5EED_CAFE)
    repeat(iterations) {
        val seed = seeds.nextInt()
        try {
            property(Random(seed))
        } catch (e: Throwable) {
            throw AssertionError("Property failed for seed $seed (iteration $it): ${e.message}", e)
        }
    }
}

internal fun Random.nextUuid(): Uuid = Uuid.fromLongs(nextLong(), nextLong())

internal fun Random.nextString(length: Int): String = buildString {
    repeat(length) {
        when (nextInt(4)) {
            0 -> append(nextInt(0x20, 0x7F).toChar()) // ASCII
            1 -> append(nextInt(0x80, 0x800).toChar()) // 2-byte UTF-8
            2 -> append(nextInt(0x800, 0xD800).toChar()) // 3-byte UTF-8
            else -> { // a surrogate pair, 4-byte UTF-8
                val codePoint = nextInt(0x10000, 0x110000) - 0x10000
                append((0xD800 + (codePoint shr 10)).toChar())
                append((0xDC00 + (codePoint and 0x3FF)).toChar())
            }
        }
    }
}
