/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.io

import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.file.FileSystem
import java.nio.file.Path

private val sharedCleanerCallback: ((ByteBuffer) -> Unit)? by lazy {
    prepareCleanerCallback()
}

/**
 * Unified LRU ZIP archive accessor for reading `.klib` archives via sliding-window `mmap`:
 *
 * Each cached entry in [handleCache] holds both the reference-counted [LargeDynamicMappedBuffer]
 * and its parsed Central Directory index ([ParsedZipIndex]).
 *
 * Governed by [cacheLimit] (default [DEFAULT_CACHE_LIMIT] = `Int.MAX_VALUE`, unbounded). Archives `<= 2 GiB`
 * are mapped eagerly and their file descriptors closed immediately (`0` open FDs held at rest), and mapped
 * buffers are unmapped via [unmapBuffer] as soon as evicted readers finish.
 */
class FastZipFileSystemAccessor(
    private val cacheLimit: Int = DEFAULT_CACHE_LIMIT,
    private val windowSizeBytes: Long = Int.MAX_VALUE.toLong(),
    private val unmapBuffer: ByteBuffer.() -> Unit = { sharedCleanerCallback?.invoke(this) },
) : ZipFileSystemAccessor {

    private val handleCacheLock = Any()
    private val loadFactor = 0.75f
    private val initialCapacity = if (cacheLimit > 0) (1f + minOf(cacheLimit, 512).toFloat() / loadFactor).toInt() else 16

    private val handleCache = object : LinkedHashMap<Path, RefCountedMmapHandle>(initialCapacity, loadFactor, cacheLimit < Int.MAX_VALUE) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Path, RefCountedMmapHandle>?): Boolean {
            if (cacheLimit < Int.MAX_VALUE && size > cacheLimit) {
                eldest?.value?.releaseCacheReference()
                return true
            }
            return false
        }
    }

    override fun <T> withZipFileSystem(zipFile: Path, action: (FileSystem) -> T): T {
        return zipFile.withZipFileSystem(action)
    }

    fun hasEntry(zipFile: Path, relativePath: String): Boolean {
        val normalized = normalizeEntryPath(relativePath)
        if (normalized.isEmpty()) return true
        return withMmapHandle(zipFile) { handle ->
            handle.index.existingPaths.contains(normalized)
        }
    }

    fun listEntryNames(zipFile: Path, directoryRelativePath: String): List<String> {
        val normalized = normalizeEntryPath(directoryRelativePath)
        return withMmapHandle(zipFile) { handle ->
            handle.index.childNamesByDir[normalized] ?: emptyList()
        }
    }

    fun readEntryBytes(zipFile: Path, relativePath: String): ByteArray {
        val normalized = normalizeEntryPath(relativePath)
        return withMmapHandle(zipFile) { handle ->
            val entry = handle.index.entriesByPath[normalized]
                ?: throw FileNotFoundException("Entry '$normalized' not found in KLIB archive '$zipFile'")
            handle.mappedBuffer.contentsToByteArray(entry)
        }
    }

    /**
     * Reads multiple entries from [zipFile] within a single handle lease.
     * Missing entries map to `null` in the returned map.
     */
    fun readEntriesBytes(zipFile: Path, relativePaths: List<String>): Map<String, ByteArray?> {
        if (relativePaths.isEmpty()) return emptyMap()
        return withMmapHandle(zipFile) { handle ->
            val result = LinkedHashMap<String, ByteArray?>(relativePaths.size)
            for (rawPath in relativePaths) {
                val normalized = normalizeEntryPath(rawPath)
                val entry = handle.index.entriesByPath[normalized]
                result[rawPath] = if (entry != null) {
                    handle.mappedBuffer.contentsToByteArray(entry)
                } else {
                    null
                }
            }
            result
        }
    }

    /**
     * Returns `true` if [relativePath] exists in [zipFile] and is stored uncompressed (`PLAIN` / `STORED`),
     * enabling $O(1)$ sub-entry positional range reads without full-entry inflation.
     */
    fun canReadEntryRangeInPlace(zipFile: Path, relativePath: String): Boolean {
        val normalized = normalizeEntryPath(relativePath)
        return withMmapHandle(zipFile) { handle ->
            handle.index.entriesByPath[normalized]?.compressionKind == ZipEntryDescription.CompressionKind.PLAIN
        }
    }

    fun readEntryRangeBytes(zipFile: Path, relativePath: String, offset: Int, length: Int): ByteArray {
        val normalized = normalizeEntryPath(relativePath)
        return withMmapHandle(zipFile) { handle ->
            val entry = handle.index.entriesByPath[normalized]
                ?: throw FileNotFoundException("Entry '$normalized' not found in KLIB archive '$zipFile'")
            handle.mappedBuffer.readEntryRangeBytes(entry, offset, length)
        }
    }

    fun reset() {
        val handlesToRelease: List<RefCountedMmapHandle>
        synchronized(handleCacheLock) {
            handlesToRelease = handleCache.values.toList()
            handleCache.clear()
        }
        var lastException: Throwable? = null
        for (handle in handlesToRelease) {
            try {
                handle.releaseCacheReference()
            } catch (t: Throwable) {
                lastException = t
            }
        }
        if (lastException != null) {
            throw lastException
        }
    }

    private inline fun <R> withMmapHandle(zipFile: Path, action: (RefCountedMmapHandle) -> R): R {
        if (cacheLimit <= 0) {
            val oneShotHandle = RefCountedMmapHandle.open(zipFile, unmapBuffer, windowSizeBytes)
            try {
                return action(oneShotHandle)
            } finally {
                oneShotHandle.releaseCacheReference()
            }
        }

        val handle = acquireHandleLease(zipFile)
        try {
            return action(handle)
        } finally {
            handle.releaseLease()
        }
    }

    private fun acquireHandleLease(zipFile: Path): RefCountedMmapHandle {
        synchronized(handleCacheLock) {
            val existing = handleCache[zipFile]
            if (existing != null && existing.tryAcquireLease()) {
                return existing
            }
            val created = RefCountedMmapHandle.open(zipFile, unmapBuffer, windowSizeBytes)
            check(created.tryAcquireLease()) { "Newly created RefCountedMmapHandle must accept a reader lease" }
            try {
                val previous = handleCache.put(zipFile, created)
                if (previous != null && previous !== existing) {
                    previous.releaseCacheReference()
                }
                return created
            } catch (t: Throwable) {
                // Ensure the newly opened handle is never leaked if removeEldestEntry() or cleanup throws.
                try {
                    if (handleCache[zipFile] === created) {
                        handleCache.remove(zipFile)
                    }
                    created.releaseCacheReference()
                } catch (cleanupEx: Throwable) {
                    t.addSuppressed(cleanupEx)
                }
                try {
                    created.releaseLease()
                } catch (leaseEx: Throwable) {
                    t.addSuppressed(leaseEx)
                }
                throw t
            }
        }
    }

    companion object {
        const val DEFAULT_CACHE_LIMIT: Int = Int.MAX_VALUE

        fun createIfSupported(cacheLimit: Int = DEFAULT_CACHE_LIMIT): FastZipFileSystemAccessor? {
            val cleaner = sharedCleanerCallback ?: return null
            return FastZipFileSystemAccessor(cacheLimit = cacheLimit, unmapBuffer = { cleaner(this) })
        }

        val inPlaceInstance: ZipFileSystemAccessor by lazy {
            createIfSupported(cacheLimit = 0) ?: ZipFileSystemInPlaceAccessor
        }
    }
}
