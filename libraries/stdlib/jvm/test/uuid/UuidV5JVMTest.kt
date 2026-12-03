/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.uuid

import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.test.*
import kotlin.uuid.*

/**
 * Checks the portable SHA-1 implementation used on non-JVM targets, as well as [Uuid.generateV5],
 * against the JDK implementations serving as oracles.
 */
class UuidV5JVMTest {

    @Test
    fun sha1CommonImplMatchesMessageDigest() = forAllSeeded(iterations = 1000) { random ->
        val message = random.nextBytes(random.nextInt(0, 1000))
        assertContentEquals(
            MessageDigest.getInstance("SHA-1").digest(message),
            sha1CommonImpl(message),
            "Message of size ${message.size}"
        )
    }

    @Test
    fun sha1CommonImplMatchesMessageDigestForAllSmallSizes() {
        val random = kotlin.random.Random(42)
        for (size in 0..300) {
            val message = random.nextBytes(size)
            assertContentEquals(MessageDigest.getInstance("SHA-1").digest(message), sha1CommonImpl(message), "Message of size $size")
        }
    }

    @Test
    fun generateV5MatchesJdkBasedComputation() = forAllSeeded(iterations = 1000) { random ->
        val namespace = random.nextUuid()
        val name = random.nextBytes(random.nextInt(0, 300))

        // java.util.UUID provides only nameUUIDFromBytes (version 3, MD5), so build a version 5 uuid from a JDK SHA-1 digest
        val digest = MessageDigest.getInstance("SHA-1").run {
            update(namespace.toByteArray())
            update(name)
            digest()
        }
        val buffer = ByteBuffer.wrap(digest)
        val msb = (buffer.getLong(0) and 0xF000L.inv()) or 0x5000L
        val lsb = (buffer.getLong(8) and (0x3L shl 62).inv()) or (0x2L shl 62)
        val expected = JavaUUID(msb, lsb)

        val actual = Uuid.generateV5(namespace, name).toJavaUuid()
        assertEquals(expected, actual)
        assertEquals(5, actual.version())
        assertEquals(2, actual.variant())
    }
}
