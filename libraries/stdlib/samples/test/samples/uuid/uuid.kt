/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package samples.uuid

import samples.*
import kotlin.test.*
import kotlin.time.Instant
import kotlin.uuid.*

@OptIn(ExperimentalUuidApi::class)
class Uuids {

    @Sample
    fun toKotlinUuid() {
        val urlNamespace = Uuid.parse("6ba7b811-9dad-11d1-80b4-00c04fd430c8").toByteArray()
        val url = "https://kotlinlang.org/api/core/kotlin-stdlib/".encodeToByteArray()
        val javaUuid = java.util.UUID.nameUUIDFromBytes(urlNamespace + url)

        assertPrints(javaUuid, "49953a09-8fa4-3071-bcd4-d9d3bc84e5b2")
        assertPrints(javaUuid.toKotlinUuid().toHexString(), "49953a098fa43071bcd4d9d3bc84e5b2")
    }

    @Sample
    fun toJavaUuid() {
        val hexString = "550e8400e29b41d4a716446655440000"
        val kotlinUuid = Uuid.parse(hexString)
        val javaUuid = kotlinUuid.toJavaUuid()

        assertPrints(javaUuid, "550e8400-e29b-41d4-a716-446655440000")
        assertPrints(javaUuid.version(), "4")
    }

    @Sample
    fun byteBufferPut() {
        val uuid = Uuid.parse("550e8400-e29b-41d4-a716-446655440000")
        val bytes = ByteArray(16)
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        buffer.putUuid(uuid)

        // The written 16 bytes are exactly equal to the uuid bytes
        assertPrints(bytes.contentEquals(uuid.toByteArray()), "true")
    }

    @Sample
    fun byteBufferPutAtIndex() {
        val uuid = Uuid.parse("550e8400-e29b-41d4-a716-446655440000")
        val bytes = ByteArray(20)
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        buffer.putUuid(index = 2, uuid)

        // The written 16 bytes are exactly equal to the uuid bytes
        val writtenBytes = bytes.sliceArray(2..<18)
        assertPrints(writtenBytes.contentEquals(uuid.toByteArray()), "true")
    }

    @Sample
    fun byteBufferGet() {
        val uuidBytes = byteArrayOf(
            0x55, 0x0e, 0x84.toByte(), 0x00, 0xe2.toByte(), 0x9b.toByte(), 0x41, 0xd4.toByte(),
            0xa7.toByte(), 0x16, 0x44, 0x66, 0x55, 0x44, 0x00, 0x00
        )
        val buffer = java.nio.ByteBuffer.wrap(uuidBytes)
        val uuid = buffer.getUuid()

        // The uuid has exactly the same 16 bytes
        assertPrints(uuid.toByteArray().contentEquals(uuidBytes), "true")
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun byteBufferGetByIndex() {
        val bytes = byteArrayOf(
            0x00, 0x00, 0x55, 0x0e, 0x84.toByte(), 0x00, 0xe2.toByte(), 0x9b.toByte(),
            0x41, 0xd4.toByte(), 0xa7.toByte(), 0x16, 0x44, 0x66, 0x55, 0x44, 0x00, 0x00
        )
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        val uuid = buffer.getUuid(index = 2)

        // The uuid has exactly the same 16 bytes
        val uuidBytes = bytes.sliceArray(2..<18)
        assertPrints(uuid.toByteArray().contentEquals(uuidBytes), "true")
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun toStringSample() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(uuid.toString(), "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun toHexDashString() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(uuid.toHexDashString(), "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun toHexString() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(uuid.toHexString(), "550e8400e29b41d4a716446655440000")
    }

    @Sample
    fun toByteArray() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(
            uuid.toByteArray().joinToString { it.toHexString() },
            "55, 0e, 84, 00, e2, 9b, 41, d4, a7, 16, 44, 66, 55, 44, 00, 00"
        )
    }

    @Sample
    fun toUByteArray() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(
            uuid.toUByteArray().joinToString { it.toHexString() },
            "55, 0e, 84, 00, e2, 9b, 41, d4, a7, 16, 44, 66, 55, 44, 00, 00"
        )
    }

    @Sample
    fun uuidEquals() {
        val uuid1 = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        val uuid2 = Uuid.parse("550e8400-e29b-41d4-a716-446655440000")
        val uuid3 = Uuid.parse("550e8400-e29b-41d4-a716-446655440001") // the last bit is one

        assertPrints(uuid1 == uuid2, "true")
        assertPrints(uuid1 == uuid3, "false")
    }

    @Sample
    fun fromLongs() {
        val uuid = Uuid.fromLongs(6128981282234515924, -6406858213580079104)
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun fromULongs() {
        val uuid = Uuid.fromULongs(0x550E8400E29B41D4uL, 0xA716446655440000uL)
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun fromByteArray() {
        val byteArray = byteArrayOf(
            0x55, 0x0e, 0x84.toByte(), 0x00, 0xe2.toByte(), 0x9b.toByte(), 0x41, 0xd4.toByte(),
            0xa7.toByte(), 0x16, 0x44, 0x66, 0x55, 0x44, 0x00, 0x00
        )
        val uuid = Uuid.fromByteArray(byteArray)
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun fromUByteArray() {
        val ubyteArray = ubyteArrayOf(
            0x55u, 0x0Eu, 0x84u, 0x00u, 0xE2u, 0x9Bu, 0x41u, 0xD4u,
            0xA7u, 0x16u, 0x44u, 0x66u, 0x55u, 0x44u, 0x00u, 0x00u
        )
        val uuid = Uuid.fromUByteArray(ubyteArray)
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")
    }

    @Sample
    fun parse() {
        // Parsing is case-insensitive
        val uuid1 = Uuid.parse("550E8400-e29b-41d4-A716-446655440000") // hex-and-dash
        val uuid2 = Uuid.parse("550e8400E29b41D4a716446655440000") // hexadecimal

        assertTrue(uuid1 == uuid2)
        assertPrints(uuid1, "550e8400-e29b-41d4-a716-446655440000")
        assertPrints(uuid2, "550e8400-e29b-41d4-a716-446655440000")

        assertFailsWith<IllegalArgumentException> { Uuid.parse("I'm not a UUID, sorry") }
    }

    @Sample
    fun parseOrNull() {
        // Parsing is case-insensitive
        val uuid1 = Uuid.parseOrNull("550E8400-e29b-41d4-A716-446655440000") // hex-and-dash
        val uuid2 = Uuid.parseOrNull("550e8400E29b41D4a716446655440000") // hexadecimal

        assertTrue(uuid1 == uuid2)
        assertPrints(uuid1, "550e8400-e29b-41d4-a716-446655440000")
        assertPrints(uuid2, "550e8400-e29b-41d4-a716-446655440000")

        assertNull(Uuid.parseOrNull("I'm not a UUID, sorry"))
    }

    @Sample
    fun parseHexDash() {
        val uuid = Uuid.parseHexDash("550E8400-e29b-41d4-A716-446655440000") // case insensitive
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")

        assertFailsWith<IllegalArgumentException> { Uuid.parseHexDash("550E8400/e29b/41d4/A716/446655440000") }
    }

    @Sample
    fun parseHexDashOrNull() {
        val uuid = Uuid.parseHexDashOrNull("550E8400-e29b-41d4-A716-446655440000") // case insensitive
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")

        assertNull(Uuid.parseHexDashOrNull("550E8400/e29b/41d4/A716/446655440000"))
    }

    @Sample
    fun parseHex() {
        val uuid = Uuid.parseHex("550E8400e29b41d4A716446655440000") // case insensitive
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")

        assertFailsWith<IllegalArgumentException> { Uuid.parseHex("~550E8400e29b41d4A716446655440000~") }
    }

    @Sample
    fun parseHexOrNull() {
        val uuid = Uuid.parseHexOrNull("550E8400e29b41d4A716446655440000") // case insensitive
        assertPrints(uuid, "550e8400-e29b-41d4-a716-446655440000")

        assertNull(Uuid.parseHexOrNull("~550E8400e29b41d4A716446655440000~"))
    }

    @Sample
    fun random() {
        // Generates a random and unique uuid each time
        val uuid1 = Uuid.random()
        val uuid2 = Uuid.random()
        val uuid3 = Uuid.random()

        assertPrints(uuid1 == uuid2, "false")
        assertPrints(uuid1 == uuid3, "false")
        assertPrints(uuid2 == uuid3, "false")
    }

    @Sample
    fun v4() {
        // Generates a random and unique uuid each time
        val uuid1 = Uuid.generateV4()
        val uuid2 = Uuid.generateV4()
        val uuid3 = Uuid.generateV4()

        assertPrints(uuid1 == uuid2, "false")
        assertPrints(uuid1 == uuid3, "false")
        assertPrints(uuid2 == uuid3, "false")
    }

    @Sample
    fun v7() {
        // Generates a random, unique and strictly ordered uuids each time
        val uuid1 = Uuid.generateV7()
        val uuid2 = Uuid.generateV7()
        val uuid3 = Uuid.generateV7()

        assertPrints(uuid1 < uuid2, "true")
        assertPrints(uuid1 < uuid3, "true")
        assertPrints(uuid2 < uuid3, "true")
    }

    @Sample
    fun v5() {
        // Derives a stable uuid from a domain name: the same input always produces the same uuid
        val uuid = Uuid.generateV5(Uuid.NAMESPACE_DNS, "www.example.com")
        assertPrints(uuid, "2ed6657d-e927-568b-95e1-2665a8aea6a2")
        assertPrints(uuid == Uuid.generateV5(Uuid.NAMESPACE_DNS, "www.example.com".encodeToByteArray()), "true")

        // Different names produce different uuids
        assertPrints(uuid == Uuid.generateV5(Uuid.NAMESPACE_DNS, "kotlinlang.org"), "false")

        // Any uuid can serve as a namespace
        val applicationNamespace = Uuid.parse("550e8400-e29b-41d4-a716-446655440000")
        assertPrints(Uuid.generateV5(applicationNamespace, "kotlin"), "af9c16e2-8302-58b5-9ae5-572e75632b37")
    }

    @Sample
    fun v7NonMonotonicAt() {
        val timestamp = Instant.fromEpochMilliseconds(1757440583000L)

        val uuid1 = Uuid.generateV7NonMonotonicAt(timestamp)
        val uuid2 = Uuid.generateV7NonMonotonicAt(timestamp)

        // Uuids have the same timestamp prefix (01992f9f-2558-, which corresponds to 1757440583000 in hex),
        // but other bytes are different.
        assertTrue(uuid1.toHexDashString().startsWith("01992f9f-2558-"))
        println(uuid1.toHexDashString())

        assertTrue(uuid2.toHexDashString().startsWith("01992f9f-2558-"))
        println(uuid2.toHexDashString())

        assertNotEquals(uuid1, uuid2)
    }

    @Sample
    fun v7ForTimestampSorted() {
        val timestamp = Instant.fromEpochMilliseconds(1757440583000L)

        // Generate 5 uuids for the same timestamp, and them explicitly sort them to ensure monotonicity
        val uuids = List(5) { Uuid.generateV7NonMonotonicAt(timestamp) }.sorted()

        for (idx in 1..<uuids.size) {
            assertTrue(uuids[idx - 1] < uuids[idx])
        }
    }

    @Sample
    fun compareTo() {
        val uuid1 = Uuid.parse("49d6d991-c780-4eb5-8585-5169c25af912")
        val uuid2 = Uuid.parse("c0bac692-7208-4448-a8fe-3e3eb128db2a")
        val uuid3 = Uuid.parse("49d6d991-aa92-4da0-917e-527c69621cb7")

        assertTrue(uuid1 < uuid2)
        assertTrue(uuid1 > uuid3)

        val sortedUuids = listOf(uuid1, uuid2, uuid3).sorted()

        assertPrints(sortedUuids[0], "49d6d991-aa92-4da0-917e-527c69621cb7")
        assertPrints(sortedUuids[1], "49d6d991-c780-4eb5-8585-5169c25af912")
        assertPrints(sortedUuids[2], "c0bac692-7208-4448-a8fe-3e3eb128db2a")
    }
}
