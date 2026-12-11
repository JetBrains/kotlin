/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.io

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal class ParsedZipIndex(
    val entriesByPath: Map<String, ZipEntryDescription>,
    val childNamesByDir: Map<String, List<String>>,
    val existingPaths: Set<String>,
)

internal fun createParsedZipIndex(entries: List<ZipEntryDescription>): ParsedZipIndex {
    val entriesByPath = HashMap<String, ZipEntryDescription>(entries.size)
    val childrenBuilder = HashMap<String, LinkedHashSet<String>>()
    val existingPaths = HashSet<String>(entries.size * 2)
    existingPaths.add("")

    fun registerPathAncestors(normPath: String) {
        var current = normPath
        while (current.isNotEmpty()) {
            existingPaths.add(current)
            val slashIdx = current.lastIndexOf('/')
            val parent = if (slashIdx < 0) "" else current.substring(0, slashIdx)
            val childName = if (slashIdx < 0) current else current.substring(slashIdx + 1)
            if (childName.isNotEmpty() && childName != ".") {
                childrenBuilder.getOrPut(parent) { LinkedHashSet() }.add(childName)
            }
            if (slashIdx < 0) break
            current = parent
        }
    }

    for (entry in entries) {
        val rawPath = entry.relativePath.toString()
        val isDirEntry = rawPath.endsWith('/') || rawPath.endsWith('\\')
        val normPath = normalizeEntryPath(rawPath)
        if (normPath.isEmpty()) continue
        registerPathAncestors(normPath)
        if (!isDirEntry) {
            entriesByPath[normPath] = entry
        }
    }

    val childNamesByDir = HashMap<String, List<String>>(childrenBuilder.size)
    for ((dir, children) in childrenBuilder) {
        childNamesByDir[dir] = children.toList()
    }

    return ParsedZipIndex(
        entriesByPath = entriesByPath,
        childNamesByDir = childNamesByDir,
        existingPaths = existingPaths,
    )
}

fun normalizeEntryPath(path: String): String {
    if (path.isEmpty()) return ""
    // Fast path for already-normalized relative archive paths such as "default/manifest".
    if (!path.contains('\\') && !path.contains("//") && !path.startsWith('/') && !path.endsWith('/') &&
        path != "." && !path.startsWith("./") && !path.endsWith("/.") && !path.contains("/./")
    ) {
        return path
    }
    val normalized = path.replace('\\', '/')
    val parts = normalized.split('/')
    val result = StringBuilder(normalized.length)
    for (part in parts) {
        if (part.isEmpty() || part == ".") continue
        if (result.isNotEmpty()) result.append('/')
        result.append(part)
    }
    return result.toString()
}

/**
 * Reference-counted wrapper around a [LargeDynamicMappedBuffer] and its parsed [ParsedZipIndex]
 * (with an optional [RandomAccessFile] kept open only for `> 2 GiB` sliding-window archives).
 *
 * For archives `<= 2 GiB` (`Int.MAX_VALUE`), the entire file is mapped eagerly, the central
 * directory index is parsed, and the OS file descriptor is closed immediately (`0` open FDs held at rest).
 * Off-heap virtual memory (`munmap` via `Unsafe.invokeCleaner`) is released deterministically only after both
 * the cache reference and all active reader leases have been released, preventing `SIGSEGV` use-after-unmap crashes.
 */
class RefCountedMmapHandle private constructor(
    private val randomAccessFile: RandomAccessFile?,
    @PublishedApi internal val mappedBuffer: LargeDynamicMappedBuffer,
    @PublishedApi internal val index: ParsedZipIndex,
) {

    // Starts at 1 representing the cache ownership reference.
    private val refCount = AtomicInteger(1)
    private val cacheReleased = AtomicBoolean(false)

    fun tryAcquireLease(): Boolean {
        while (true) {
            val current = refCount.get()
            if (current <= 0) return false
            if (refCount.compareAndSet(current, current + 1)) return true
        }
    }

    inline fun <R> withLease(action: (RefCountedMmapHandle) -> R): R {
        check(tryAcquireLease()) { "Cannot acquire lease on closed RefCountedMmapHandle" }
        try {
            return action(this)
        } finally {
            releaseLease()
        }
    }

    fun releaseLease() {
        if (refCount.decrementAndGet() == 0) {
            closeResources()
        }
    }

    fun releaseCacheReference() {
        if (cacheReleased.compareAndSet(false, true)) {
            releaseLease()
        }
    }

    private fun closeResources() {
        var unmapException: Throwable? = null
        try {
            mappedBuffer.unmap()
        } catch (t: Throwable) {
            unmapException = t
        } finally {
            try {
                randomAccessFile?.close()
            } catch (closeException: Throwable) {
                if (unmapException != null) {
                    unmapException.addSuppressed(closeException)
                } else {
                    throw closeException
                }
            }
        }
        if (unmapException != null) {
            throw unmapException
        }
    }

    companion object {
        fun open(
            path: Path,
            unmapBuffer: ByteBuffer.() -> Unit,
            windowSizeBytes: Long = Int.MAX_VALUE.toLong(),
        ): RefCountedMmapHandle {
            val randomAccessFile = RandomAccessFile(path.toFile(), "r")
            try {
                val fileLength = randomAccessFile.length()
                if (fileLength <= windowSizeBytes) {
                    val (buffer, index) = randomAccessFile.use { raf ->
                        val buf = LargeDynamicMappedBuffer(
                            dataSize = fileLength,
                            mapBuffer = { offset, size -> raf.channel.map(FileChannel.MapMode.READ_ONLY, offset, size) },
                            unmapBuffer = unmapBuffer,
                            defaultByteOrder = ByteOrder.LITTLE_ENDIAN,
                            windowSizeBytes = windowSizeBytes,
                        ).also {
                            if (fileLength > 0L) {
                                it.withMappedTail {}
                            }
                        }
                        val idx = createParsedZipIndexOrUnmap(buf)
                        Pair(buf, idx)
                    }
                    return RefCountedMmapHandle(null, buffer, index)
                }
                val buffer = LargeDynamicMappedBuffer(
                    dataSize = fileLength,
                    mapBuffer = { offset, size -> randomAccessFile.channel.map(FileChannel.MapMode.READ_ONLY, offset, size) },
                    unmapBuffer = unmapBuffer,
                    defaultByteOrder = ByteOrder.LITTLE_ENDIAN,
                    windowSizeBytes = windowSizeBytes,
                )
                val index = createParsedZipIndexOrUnmap(buffer)
                return RefCountedMmapHandle(randomAccessFile, buffer, index)
            } catch (t: Throwable) {
                try {
                    randomAccessFile.close()
                } catch (suppressed: Throwable) {
                    t.addSuppressed(suppressed)
                }
                throw t
            }
        }

        private fun createParsedZipIndexOrUnmap(buffer: LargeDynamicMappedBuffer): ParsedZipIndex =
            try {
                createParsedZipIndex(buffer.parseCentralDirectory())
            } catch (t: Throwable) {
                try {
                    buffer.unmap()
                } catch (unmapEx: Throwable) {
                    t.addSuppressed(unmapEx)
                }
                throw t
            }
    }
}

private val IS_PRIOR_9_JRE = System.getProperty("java.specification.version", "").startsWith("1.")

fun prepareCleanerCallback(): ((ByteBuffer) -> Unit)? {
    return try {
        if (IS_PRIOR_9_JRE) {
            val cleaner = Class.forName("java.nio.DirectByteBuffer").getMethod("cleaner")
            cleaner.isAccessible = true

            val clean = Class.forName("sun.misc.Cleaner").getMethod("clean")
            clean.isAccessible = true

            { buffer: ByteBuffer ->
                if (buffer.isDirect) {
                    cleaner.invoke(buffer)?.let { clean.invoke(it) }
                }
            }
        } else {
            val unsafeClass = try {
                Class.forName("sun.misc.Unsafe")
            } catch (_: Exception) {
                // jdk.internal.misc.Unsafe doesn't yet have an invokeCleaner() method,
                // but that method should be added if sun.misc.Unsafe is removed.
                Class.forName("jdk.internal.misc.Unsafe")
            }

            val clean = unsafeClass.getMethod("invokeCleaner", ByteBuffer::class.java)
            clean.isAccessible = true

            val theUnsafeField = unsafeClass.getDeclaredField("theUnsafe")
            theUnsafeField.isAccessible = true

            val theUnsafe = theUnsafeField.get(null)
            val callback: (ByteBuffer) -> Unit = { buffer: ByteBuffer ->
                if (buffer.isDirect) {
                    clean.invoke(theUnsafe, buffer)
                }
            }
            callback
        }
    } catch (_: Exception) {
        null
    }
}
