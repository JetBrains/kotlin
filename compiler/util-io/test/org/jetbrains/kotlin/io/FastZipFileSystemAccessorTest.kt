/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.io

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class FastZipFileSystemAccessorTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `mmap path reads entries and unmaps on reset`() {
        val archive = createTestArchive("exact_mmap.klib")
        val unmappedBuffers = mutableListOf<ByteBuffer>()
        val accessor = FastZipFileSystemAccessor(cacheLimit = 8, unmapBuffer = { unmappedBuffers.add(this) })

        assertEntriesReadable(accessor, archive)
        assertTrue(unmappedBuffers.isEmpty())

        accessor.reset()

        assertEquals(1, unmappedBuffers.size)
        assertTrue(unmappedBuffers.single().isDirect)
    }

    @Test
    fun `zero cache limit releases one-shot reads immediately with zero FDs`() {
        val archive = createTestArchive("oneshot.klib")
        val unmappedBuffers = mutableListOf<ByteBuffer>()
        val accessor = FastZipFileSystemAccessor(cacheLimit = 0, unmapBuffer = { unmappedBuffers.add(this) })

        assertArrayEquals(MANIFEST_BYTES, accessor.readEntryBytes(archive, "default/manifest"))
        assertEquals(1, unmappedBuffers.size)
        assertEquals(0, countOpenFdsUnderTempDir())
    }

    @Test
    fun `createIfSupported keeps zero FDs at rest across multiple archives`() {
        val archives = (1..8).map { idx -> createTestArchive("real_cleaner_$idx.klib") }
        val mmapAccessor = FastZipFileSystemAccessor.createIfSupported(cacheLimit = 16)
        assertNotNull(mmapAccessor)
        mmapAccessor!!

        try {
            for (archive in archives) {
                assertEntriesReadable(mmapAccessor, archive)
            }
            assertEquals(0, countOpenFdsUnderTempDir())
        } finally {
            mmapAccessor.reset()
        }
    }

    @Test
    fun `default cache limit is unbounded and does not evict`() {
        val archives = (1..12).map { idx -> createTestArchive("unbounded_$idx.klib") }
        val unmaps = AtomicInteger(0)
        val unbounded = FastZipFileSystemAccessor(unmapBuffer = { unmaps.incrementAndGet() })
        assertEquals(Int.MAX_VALUE, FastZipFileSystemAccessor.DEFAULT_CACHE_LIMIT)

        try {
            for (archive in archives) {
                assertEntriesReadable(unbounded, archive)
            }
            assertEquals(0, unmaps.get())
            assertEquals(0, countOpenFdsUnderTempDir())
        } finally {
            unbounded.reset()
        }
        assertEquals(12, unmaps.get())
    }

    @Test
    fun `LRU eviction evicts least recently used entry`() {
        val archiveA = createTestArchive("lru_a.klib", storedPayload = "payload-a".toByteArray())
        val archiveB = createTestArchive("lru_b.klib", storedPayload = "payload-b".toByteArray())
        val archiveC = createTestArchive("lru_c.klib", storedPayload = "payload-c".toByteArray())
        val unmapCount = AtomicInteger(0)
        val accessor = FastZipFileSystemAccessor(cacheLimit = 2, unmapBuffer = { unmapCount.incrementAndGet() })

        try {
            assertArrayEquals("payload-a".toByteArray(), accessor.readEntryBytes(archiveA, "default/ir/bodies.knb"))
            assertArrayEquals("payload-b".toByteArray(), accessor.readEntryBytes(archiveB, "default/ir/bodies.knb"))
            assertEquals(0, unmapCount.get())

            assertArrayEquals("payload-a".toByteArray(), accessor.readEntryBytes(archiveA, "default/ir/bodies.knb"))
            assertEquals(0, unmapCount.get())

            assertArrayEquals("payload-c".toByteArray(), accessor.readEntryBytes(archiveC, "default/ir/bodies.knb"))
            assertEquals(1, unmapCount.get())

            assertArrayEquals("payload-a".toByteArray(), accessor.readEntryBytes(archiveA, "default/ir/bodies.knb"))
            assertEquals(1, unmapCount.get())
        } finally {
            accessor.reset()
        }
        assertEquals(3, unmapCount.get())
        assertEquals(0, countOpenFdsUnderTempDir())
    }

    @Test
    fun `missing and corrupt archives throw without leaking FDs or poisoning cache`() {
        val archive = createTestArchive("errors.klib")
        val emptyFile = Files.createFile(tempDir.resolve("empty.klib"))
        val missingFile = tempDir.resolve("does_not_exist.klib")
        val corrupt = tempDir.resolve("corrupt_256b.klib").also {
            Files.write(it, ByteArray(256) { idx -> (idx + 1).toByte() })
        }
        val unmaps = AtomicInteger(0)
        val accessor = FastZipFileSystemAccessor(cacheLimit = 4, unmapBuffer = { unmaps.incrementAndGet() })

        try {
            assertThrows<FileNotFoundException> { accessor.readEntryBytes(archive, "missing/entry") }
            assertThrows<ZipException> { accessor.hasEntry(emptyFile, "default/manifest") }
            assertThrows<FileNotFoundException> { accessor.hasEntry(missingFile, "default/manifest") }
            assertThrows<ZipException> { accessor.hasEntry(corrupt, "default/manifest") }

            val validReplacement = createTestArchive("valid_replacement.klib")
            Files.move(validReplacement, corrupt, StandardCopyOption.REPLACE_EXISTING)
            assertArrayEquals(MANIFEST_BYTES, accessor.readEntryBytes(corrupt, "default/manifest"))
        } finally {
            accessor.reset()
        }
        assertEquals(0, countOpenFdsUnderTempDir())
    }

    @Test
    fun `sliding window buffer reads across seam and preserves byte order`() {
        val backing = ByteArray(256) { idx -> (idx * 7 + 3).toByte() }
        val backingBuf = ByteBuffer.wrap(backing).order(ByteOrder.BIG_ENDIAN)
        backingBuf.putShort(10, 0x1234.toShort())
        backingBuf.putInt(12, 0x11223344)
        val leView = backingBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        leView.putShort(60, 0x5678.toShort())
        leView.putInt(62, -0x55443322)

        val unmappedBuffers = Collections.newSetFromMap(IdentityHashMap<ByteBuffer, Boolean>())
        val buffer = LargeDynamicMappedBuffer(
            dataSize = backing.size.toLong(),
            mapBuffer = { start, size ->
                ByteBuffer.allocateDirect(size.toInt()).apply {
                    put(backing, start.toInt(), size.toInt())
                    clear()
                }
            },
            unmapBuffer = { unmappedBuffers.add(this) },
            defaultByteOrder = ByteOrder.BIG_ENDIAN,
            windowSizeBytes = 64L,
        )

        buffer.withMappedRange(0L, 64L) {
            assertEquals(0x1234.toShort(), getShort(10))
            assertEquals(0x11223344, getInt(12))
        }
        buffer.withMappedRange(56L, 88L) {
            order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x5678.toShort(), getShort(4))
            assertEquals(-0x55443322, getInt(6))
            assertArrayEquals(backing.copyOfRange(60, 70), getBytes(4, 10))
        }
        buffer.unmap()
        assertEquals(2, unmappedBuffers.size)
    }

    @Test
    fun `small sliding window reads multi-window archive and closes FDs on reset`() {
        val storedEntry = ByteArray(64) { idx -> (idx * 17 + 5).toByte() }
        val deflatedEntry = "sliding-window-deflated-entry-payload".toByteArray()
        val fillerEntries = (1..8).map { i ->
            Triple("default/extra_$i.bin", ByteArray(48) { (it + i).toByte() }, ZipEntry.STORED)
        }
        val archive = createMultiEntryArchive(
            "sliding_window.klib",
            listOf(
                Triple("default/manifest", MANIFEST_BYTES, ZipEntry.DEFLATED),
                Triple("default/ir/bodies.knb", storedEntry, ZipEntry.STORED),
                Triple("default/ir/types.knb", deflatedEntry, ZipEntry.DEFLATED),
            ) + fillerEntries,
        )

        val unmaps = AtomicInteger(0)
        val accessor = FastZipFileSystemAccessor(
            cacheLimit = 4,
            windowSizeBytes = 128L,
            unmapBuffer = { unmaps.incrementAndGet() },
        )

        try {
            assertArrayEquals(MANIFEST_BYTES, accessor.readEntryBytes(archive, "default/manifest"))
            assertArrayEquals(storedEntry.copyOfRange(10, 30), accessor.readEntryRangeBytes(archive, "default/ir/bodies.knb", 10, 20))
            assertArrayEquals(deflatedEntry, accessor.readEntryBytes(archive, "default/ir/types.knb"))
        } finally {
            accessor.reset()
        }
        assertTrue(unmaps.get() > 0)
        assertEquals(0, countOpenFdsUnderTempDir())
    }

    @Test
    fun `ref counted handle defers unmap until last lease releases`() {
        val archive = createTestArchive("lease_lifecycle.klib")
        val unmaps = AtomicInteger(0)
        val handle = RefCountedMmapHandle.open(archive, unmapBuffer = { unmaps.incrementAndGet() })
        assertEquals(0, countOpenFdsUnderTempDir())

        handle.withLease { leased ->
            leased.releaseCacheReference()
            assertEquals(0, unmaps.get())
        }
        assertEquals(1, unmaps.get())
        assertFalse(handle.tryAcquireLease())
    }

    @Test
    fun `zip64 bounded TLV extra field scan ignores decoy header id`() {
        val payload = "zip64-payload-data".toByteArray()
        val decoyPayload = byteArrayOf(0x01, 0x00, 0x18, 0x00, 0x7F, 0x7F, 0x7F, 0x7F)
        val zip64Archive = createSyntheticZip64Archive(
            name = "zip64_valid.klib",
            entryName = "default/manifest",
            payload = payload,
            precedingNonZip64ExtraFieldId = 0x5455,
            precedingNonZip64ExtraPayload = decoyPayload,
        )

        val accessor = FastZipFileSystemAccessor(cacheLimit = 4)
        try {
            assertTrue(accessor.hasEntry(zip64Archive, "default/manifest"))
            assertArrayEquals(payload, accessor.readEntryBytes(zip64Archive, "default/manifest"))
        } finally {
            accessor.reset()
        }
    }

    @Test
    fun `malformed zip64 excessive entries count throws ZipException without OOM`() {
        val archive = createZip64ArchiveWithExcessiveEntriesCount("zip64_huge.klib", 2_000_000_000L)
        val accessor = FastZipFileSystemAccessor(cacheLimit = 4)
        try {
            assertThrows<ZipException> { accessor.hasEntry(archive, "default/manifest") }
        } finally {
            accessor.reset()
        }
    }

    @Test
    fun `EOCD comment validation handles decoy signature and rejects trailing garbage`() {
        val payload = "comment-test-payload".toByteArray()
        val original = Files.readAllBytes(createTestArchive("valid_comment.klib", storedPayload = payload))
        val comment = byteArrayOf(0x50, 0x4b, 0x05, 0x06, 0x00, 0x00, 0x00, 0x00, 0x01, 0x02, 0x03, 0x04)
        val eocdOffset = original.size - 22
        val withComment = original.copyOf(original.size + comment.size)
        withComment[eocdOffset + 20] = (comment.size and 0xFF).toByte()
        withComment[eocdOffset + 21] = ((comment.size ushr 8) and 0xFF).toByte()
        System.arraycopy(comment, 0, withComment, original.size, comment.size)
        val commented = tempDir.resolve("commented_decoy.klib").also { Files.write(it, withComment) }
        val trailing = tempDir.resolve("trailing.klib").also {
            Files.write(it, original + byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte()))
        }

        val accessor = FastZipFileSystemAccessor(cacheLimit = 4)
        try {
            assertArrayEquals(payload, accessor.readEntryBytes(commented, "default/ir/bodies.knb"))
            assertThrows<ZipException> { accessor.hasEntry(trailing, "default/manifest") }
        } finally {
            accessor.reset()
        }
    }

    @Test
    fun `deflate errors reset thread-local inflater for subsequent valid reads`() {
        val largePayload = ByteArray(131_072) { idx -> ((idx * 31) xor (idx ushr 5)).toByte() }
        val validArchive = createMultiEntryArchive(
            "deflate_valid.klib",
            listOf(Triple("default/large.bin", largePayload, ZipEntry.DEFLATED)),
        )
        val sourceBytes = "0123456789ABCDEF".repeat(16).toByteArray()
        val fullDeflated = rawDeflate(sourceBytes)
        val truncatedArchive = createRawDeflateArchive(
            "deflate_truncated.klib",
            "default/trunc.bin",
            fullDeflated.copyOf(maxOf(1, fullDeflated.size / 2)),
            sourceBytes.size,
        )
        val oversizedArchive = createRawDeflateArchive(
            "deflate_oversized.klib",
            "default/over.bin",
            fullDeflated,
            8,
        )

        val accessor = FastZipFileSystemAccessor(cacheLimit = 8)
        try {
            assertThrows<ZipException> { accessor.readEntryBytes(truncatedArchive, "default/trunc.bin") }
            assertThrows<ZipException> { accessor.readEntryBytes(oversizedArchive, "default/over.bin") }
            assertArrayEquals(largePayload, accessor.readEntryBytes(validArchive, "default/large.bin"))
        } finally {
            accessor.reset()
        }
    }

    @Test
    fun `concurrent leases with LRU eviction keep zero FDs after reset`() {
        val archives = (1..4).map { idx ->
            val payload = ByteArray(1024) { (it + idx).toByte() }
            createTestArchive("conc_$idx.klib", storedPayload = payload) to payload
        }
        val unmaps = AtomicInteger(0)
        val accessor = FastZipFileSystemAccessor(cacheLimit = 2, unmapBuffer = { unmaps.incrementAndGet() })
        val pool = Executors.newFixedThreadPool(8)
        val startLatch = CountDownLatch(1)
        val futures = (0 until 8).map { threadIdx ->
            pool.submit(Callable {
                startLatch.await(5, TimeUnit.SECONDS)
                repeat(30) { iter ->
                    val (archive, expected) = archives[(threadIdx + iter) % archives.size]
                    assertArrayEquals(expected, accessor.readEntryBytes(archive, "default/ir/bodies.knb"))
                }
            })
        }
        startLatch.countDown()
        try {
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        accessor.reset()
        assertTrue(unmaps.get() > 0)
        assertEquals(0, countOpenFdsUnderTempDir())
    }

    @Test
    fun `matches standard ZipFile contents`() {
        val binary = ByteArray(4096) { idx -> (idx * 31).toByte() }
        val archive = createMultiEntryArchive(
            "parity.klib",
            listOf(
                Triple("default/manifest", MANIFEST_BYTES, ZipEntry.DEFLATED),
                Triple("default/empty.bin", ByteArray(0), ZipEntry.STORED),
                Triple("default/ir/bodies.knb", binary, ZipEntry.STORED),
            ),
        )
        val expected = mutableMapOf<String, ByteArray>()
        ZipFile(archive.toFile()).use { zf ->
            zf.entries().asSequence().forEach { entry ->
                expected[entry.name] = zf.getInputStream(entry).use { it.readBytes() }
            }
        }
        val accessor = FastZipFileSystemAccessor(cacheLimit = 8)
        try {
            expected.forEach { (name, bytes) ->
                assertTrue(accessor.hasEntry(archive, name))
                assertArrayEquals(bytes, accessor.readEntryBytes(archive, name))
            }
        } finally {
            accessor.reset()
        }
    }

    private fun assertEntriesReadable(accessor: FastZipFileSystemAccessor, archive: Path) {
        assertTrue(accessor.hasEntry(archive, "default/manifest"))
        assertFalse(accessor.hasEntry(archive, "default/missing"))
        assertEquals(setOf("manifest", "ir"), accessor.listEntryNames(archive, "default").toSet())
        assertArrayEquals(MANIFEST_BYTES, accessor.readEntryBytes(archive, "default/manifest"))
        assertTrue(accessor.canReadEntryRangeInPlace(archive, "default/ir/bodies.knb"))
        assertFalse(accessor.canReadEntryRangeInPlace(archive, "default/manifest"))
        assertArrayEquals("load".toByteArray(), accessor.readEntryRangeBytes(archive, "default/ir/bodies.knb", 3, 4))
        val batch = accessor.readEntriesBytes(archive, listOf("default/manifest", "default/nope"))
        assertArrayEquals(MANIFEST_BYTES, batch["default/manifest"])
        assertNull(batch["default/nope"])
    }

    private fun countOpenFdsUnderTempDir(): Int {
        val procFd = Paths.get("/proc/self/fd")
        if (!Files.isDirectory(procFd)) return 0
        val root = tempDir.toRealPath()
        var count = 0
        Files.newDirectoryStream(procFd).use { stream ->
            for (fdPath in stream) {
                val target = runCatching { Files.readSymbolicLink(fdPath) }.getOrNull() ?: continue
                if (target.isAbsolute && target.normalize().startsWith(root)) count++
            }
        }
        return count
    }

    private fun createTestArchive(name: String, storedPayload: ByteArray = STORED_BYTES): Path =
        createMultiEntryArchive(
            name,
            listOf(
                Triple("default/manifest", MANIFEST_BYTES, ZipEntry.DEFLATED),
                Triple("default/ir/bodies.knb", storedPayload, ZipEntry.STORED),
            ),
        )

    private fun createMultiEntryArchive(name: String, entries: List<Triple<String, ByteArray, Int>>): Path {
        val file = tempDir.resolve(name)
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            for ((entryName, content, method) in entries) {
                val entry = ZipEntry(entryName).apply { this.method = method }
                if (method == ZipEntry.STORED) {
                    entry.size = content.size.toLong()
                    entry.compressedSize = content.size.toLong()
                    entry.crc = CRC32().apply { update(content) }.value
                }
                zip.putNextEntry(entry)
                if (content.isNotEmpty()) zip.write(content)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun rawDeflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                if (count > 0) out.write(buf, 0, count)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun ByteArrayOutputStream.writeShortLE(v: Int) {
        write(v and 0xFF); write((v ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeIntLE(v: Int) {
        write(v and 0xFF); write((v ushr 8) and 0xFF); write((v ushr 16) and 0xFF); write((v ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeLongLE(v: Long) {
        writeIntLE((v and 0xFFFFFFFFL).toInt()); writeIntLE((v ushr 32).toInt())
    }

    private fun createRawDeflateArchive(
        name: String,
        entryName: String,
        rawCompressedBytes: ByteArray,
        claimedUncompressedSize: Int,
    ): Path {
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.writeIntLE(0x04034b50); out.writeShortLE(20); out.writeShortLE(0); out.writeShortLE(8)
        out.writeShortLE(0); out.writeShortLE(0); out.writeIntLE(0)
        out.writeIntLE(rawCompressedBytes.size); out.writeIntLE(claimedUncompressedSize)
        out.writeShortLE(nameBytes.size); out.writeShortLE(0); out.write(nameBytes); out.write(rawCompressedBytes)
        val cdOffset = out.size()
        out.writeIntLE(0x02014b50); out.writeShortLE(20); out.writeShortLE(20); out.writeShortLE(0); out.writeShortLE(8)
        out.writeShortLE(0); out.writeShortLE(0); out.writeIntLE(0)
        out.writeIntLE(rawCompressedBytes.size); out.writeIntLE(claimedUncompressedSize)
        out.writeShortLE(nameBytes.size); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(0)
        out.writeIntLE(0); out.writeIntLE(0); out.write(nameBytes)
        val cdSize = out.size() - cdOffset
        out.writeIntLE(0x06054b50); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(1); out.writeShortLE(1)
        out.writeIntLE(cdSize); out.writeIntLE(cdOffset); out.writeShortLE(0)
        return tempDir.resolve(name).also { Files.write(it, out.toByteArray()) }
    }

    private fun createSyntheticZip64Archive(
        name: String,
        entryName: String,
        payload: ByteArray,
        precedingNonZip64ExtraFieldId: Int,
        precedingNonZip64ExtraPayload: ByteArray,
    ): Path {
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val crc = CRC32().apply { update(payload) }.value.toInt()
        out.writeIntLE(0x04034b50); out.writeShortLE(45); out.writeShortLE(0); out.writeShortLE(0)
        out.writeShortLE(0); out.writeShortLE(0); out.writeIntLE(crc)
        out.writeIntLE(payload.size); out.writeIntLE(payload.size)
        out.writeShortLE(nameBytes.size); out.writeShortLE(0); out.write(nameBytes); out.write(payload)
        val cdOffset = out.size().toLong()
        val extra = ByteArrayOutputStream().apply {
            writeShortLE(precedingNonZip64ExtraFieldId); writeShortLE(precedingNonZip64ExtraPayload.size)
            write(precedingNonZip64ExtraPayload)
            writeShortLE(0x0001); writeShortLE(24)
            writeLongLE(payload.size.toLong()); writeLongLE(payload.size.toLong()); writeLongLE(0L)
        }.toByteArray()
        out.writeIntLE(0x02014b50); out.writeShortLE(45); out.writeShortLE(45); out.writeShortLE(0); out.writeShortLE(0)
        out.writeShortLE(0); out.writeShortLE(0); out.writeIntLE(crc)
        out.writeIntLE(-1); out.writeIntLE(-1)
        out.writeShortLE(nameBytes.size); out.writeShortLE(extra.size); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(0)
        out.writeIntLE(0); out.writeIntLE(-1); out.write(nameBytes); out.write(extra)
        val cdSize = out.size().toLong() - cdOffset
        val zip64EocdOffset = out.size().toLong()
        out.writeIntLE(0x06064b50); out.writeLongLE(44L); out.writeShortLE(45); out.writeShortLE(45)
        out.writeIntLE(0); out.writeIntLE(0); out.writeLongLE(1L); out.writeLongLE(1L); out.writeLongLE(cdSize); out.writeLongLE(cdOffset)
        out.writeIntLE(0x07064b50); out.writeIntLE(0); out.writeLongLE(zip64EocdOffset); out.writeIntLE(1)
        out.writeIntLE(0x06054b50); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(0xFFFF); out.writeShortLE(0xFFFF)
        out.writeIntLE(-1); out.writeIntLE(-1); out.writeShortLE(0)
        return tempDir.resolve(name).also { Files.write(it, out.toByteArray()) }
    }

    private fun createZip64ArchiveWithExcessiveEntriesCount(name: String, entriesCount: Long): Path {
        val out = ByteArrayOutputStream()
        out.writeIntLE(0x06064b50); out.writeLongLE(44L); out.writeShortLE(45); out.writeShortLE(45)
        out.writeIntLE(0); out.writeIntLE(0); out.writeLongLE(entriesCount); out.writeLongLE(entriesCount)
        out.writeLongLE(46L); out.writeLongLE(0L)
        out.writeIntLE(0x07064b50); out.writeIntLE(0); out.writeLongLE(0L); out.writeIntLE(1)
        out.writeIntLE(0x06054b50); out.writeShortLE(0); out.writeShortLE(0); out.writeShortLE(0xFFFF); out.writeShortLE(0xFFFF)
        out.writeIntLE(-1); out.writeIntLE(-1); out.writeShortLE(0)
        return tempDir.resolve(name).also { Files.write(it, out.toByteArray()) }
    }

    private companion object {
        val MANIFEST_BYTES = "unique_name=test_klib\n".toByteArray()
        val STORED_BYTES = "payload-data".toByteArray()
    }
}
