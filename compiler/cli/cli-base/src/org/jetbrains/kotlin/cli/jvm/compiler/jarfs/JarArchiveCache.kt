/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Inflater

// Twice the sizes of the FileAccessorCache that FastJar used before: a module of a large project reads from more archives.
private const val PROTECTED_OPEN_ARCHIVES = 40
private const val PROBATIONAL_OPEN_ARCHIVES = 20

// Readers of a class often read the same file shortly after each other, e.g. the Kotlin header reader and the Java class reader.
private const val RECENT_CONTENTS = 8
private const val RECENT_CONTENTS_MAX_BYTES = 4 shl 20
private const val RECENT_CONTENT_MAX_BYTES = 512 shl 10

class JarArchiveCache(
    private val unmapBuffer: MappedByteBuffer.() -> Unit,
    private val onInvalidArchive: (Path, Exception) -> Unit,
) {
    private val archives = ConcurrentHashMap<String, JarArchive>()

    private val droppedArchives = ArrayList<OpenArchive>()

    private val openArchives = SegmentedLruMap<Path, OpenArchive>(PROTECTED_OPEN_ARCHIVES, PROBATIONAL_OPEN_ARCHIVES) {
        droppedArchives += it
    }

    private val recentContents = RecentContents(RECENT_CONTENTS, RECENT_CONTENTS_MAX_BYTES, RECENT_CONTENT_MAX_BYTES)

    operator fun get(path: String): JarArchive {
        archives[path]?.let { return it }
        // Parsed outside the map, so that parsing one archive does not block requests for others.
        val archive = JarArchive(Paths.get(path), unmapBuffer, onInvalidArchive, ::readContents)
        return archives.putIfAbsent(path, archive) ?: archive
    }

    fun clear() {
        archives.clear()
        closeOpenArchives()
    }

    fun closeOpenArchives() {
        recentContents.clear()
        synchronized(openArchives) {
            openArchives.clear()
        }
        releaseDroppedArchives()
    }

    @TestOnly
    fun isOpen(path: Path): Boolean {
        val key = path.toAbsoluteRootPath()
        return synchronized(openArchives) { openArchives.containsKey(key) }
    }

    /** The paths of the cached archives, one per [get] key; for tests that the readers of an archive share one cache key. */
    @get:TestOnly
    val cachedArchivePaths: List<Path>
        get() = archives.values.map { it.path }

    private fun readContents(path: Path, entry: ZipEntryDescription): ByteArray {
        recentContents.copyOf(entry)?.let { return it }
        val openArchive = acquire(path)
        val contents = try {
            synchronized(openArchive) {
                openArchive.read(entry)
            }
        } finally {
            release(openArchive)
        }
        recentContents.put(entry, contents)
        return contents
    }

    private fun acquire(path: Path): OpenArchive {
        synchronized(openArchives) {
            openArchives[path]?.let {
                it.referenceCount++
                return it
            }
        }
        val created = OpenArchive(path)
        val existing = synchronized(openArchives) {
            val existing = openArchives[path]
            if (existing != null) {
                existing.referenceCount++
            } else {
                // One reference of the cache and one of the reader.
                created.referenceCount = 2
                openArchives.put(path, created)
            }
            existing
        }
        releaseDroppedArchives()
        if (existing == null) return created
        // Another reader has opened the archive meanwhile.
        created.close()
        return existing
    }

    private fun releaseDroppedArchives() {
        val dropped = synchronized(openArchives) {
            if (droppedArchives.isEmpty()) return
            droppedArchives.toList().also { droppedArchives.clear() }
        }
        dropped.forEach(::release)
    }

    private fun release(openArchive: OpenArchive) {
        val unused = synchronized(openArchives) { --openArchive.referenceCount == 0 }
        if (unused) openArchive.close()
    }

    private inner class OpenArchive(path: Path) {
        private val channel = FileChannel.open(path, StandardOpenOption.READ)

        val buffer = try {
            LargeDynamicMappedBuffer(
                channel.size(),
                { offset, size -> channel.map(FileChannel.MapMode.READ_ONLY, offset, size) },
                unmapBuffer,
                defaultByteOrder = ByteOrder.LITTLE_ENDIAN,
            )
        } catch (e: Throwable) {
            channel.close()
            throw e
        }

        /** Guarded by [openArchives]. */
        var referenceCount = 0

        /** Reused by the reads of this archive, which are synchronized on it; created on the first deflated entry. */
        private var inflater: Inflater? = null

        fun read(entry: ZipEntryDescription): ByteArray {
            val entryInflater = when (entry.compressionKind) {
                ZipEntryDescription.CompressionKind.DEFLATE -> inflater ?: Inflater(true).also { inflater = it }
                ZipEntryDescription.CompressionKind.PLAIN -> null
            }
            return buffer.contentsToByteArray(entry, entryInflater)
        }

        fun close() {
            channel.close()
            buffer.unmap()
            inflater?.end()
        }
    }
}

/**
 * A segmented LRU map: a new value goes to the probational queue and moves to the protected queue when requested again.
 * Values evicted from the protected queue return to the probational queue; values evicted from the probational queue,
 * replaced, or removed by [clear] are passed to [onDrop].
 *
 * Not thread-safe.
 */
private class SegmentedLruMap<K : Any, V : Any>(
    private val protectedSize: Int,
    private val probationalSize: Int,
    private val onDrop: (V) -> Unit,
) {
    // Access-order gets relink entries in place without adding a subclass receiver to HashMap.putVal.
    private val probationalQueue = LinkedHashMap<K, V>(probationalSize, 0.75f, true)
    private val protectedQueue = LinkedHashMap<K, V>(protectedSize, 0.75f, true)

    operator fun get(key: K): V? =
        protectedQueue[key] ?: probationalQueue.remove(key)?.also { putToProtected(key, it) }

    /** Unlike [get], does not count as a request. */
    @TestOnly
    fun containsKey(key: K): Boolean = protectedQueue.containsKey(key) || probationalQueue.containsKey(key)

    fun put(key: K, value: V) {
        protectedQueue.remove(key)?.let(onDrop)
        putToProbational(key, value)
    }

    private fun putToProtected(key: K, value: V) {
        protectedQueue[key] = value
        if (protectedQueue.size <= protectedSize) return

        val iterator = protectedQueue.entries.iterator()
        val eldest = iterator.next()
        val eldestKey = eldest.key
        val eldestValue = eldest.value
        iterator.remove()
        putToProbational(eldestKey, eldestValue)
    }

    private fun putToProbational(key: K, value: V) {
        probationalQueue.put(key, value)?.let(onDrop)
        if (probationalQueue.size <= probationalSize) return

        val iterator = probationalQueue.entries.iterator()
        val eldestValue = iterator.next().value
        iterator.remove()
        onDrop(eldestValue)
    }

    fun clear() {
        protectedQueue.values.forEach(onDrop)
        probationalQueue.values.forEach(onDrop)
        protectedQueue.clear()
        probationalQueue.clear()
    }
}

/**
 * The contents of the last read entries, at most [maxCount] of them and [maxBytes] together; a content larger than [maxEntryBytes]
 * is not kept. Entries are compared by identity: the entries of an archive are parsed once per [JarArchive].
 *
 * A request gets a copy, so that each reader owns the array it gets. The array of the first read is kept as it is, so readers must not
 * modify it, as the class readers of the compiler do not.
 */
private class RecentContents(private val maxCount: Int, private val maxBytes: Int, private val maxEntryBytes: Int) {
    // Most recently used first.
    private val entries = arrayOfNulls<ZipEntryDescription>(maxCount)
    private val contents = arrayOfNulls<ByteArray>(maxCount)
    private var count = 0
    private var bytes = 0

    @Synchronized
    fun copyOf(entry: ZipEntryDescription): ByteArray? {
        for (i in 0 until count) {
            if (entries[i] === entry) {
                val content = contents[i]!!
                moveToFront(i, entry, content)
                return content.copyOf()
            }
        }
        return null
    }

    @Synchronized
    fun put(entry: ZipEntryDescription, content: ByteArray) {
        if (content.size > maxEntryBytes) return
        for (i in 0 until count) {
            // Another reader has read the same entry meanwhile.
            if (entries[i] === entry) return
        }
        while (count == maxCount || (count > 0 && bytes + content.size > maxBytes)) {
            count--
            bytes -= contents[count]!!.size
            entries[count] = null
            contents[count] = null
        }
        System.arraycopy(entries, 0, entries, 1, count)
        System.arraycopy(contents, 0, contents, 1, count)
        entries[0] = entry
        contents[0] = content
        count++
        bytes += content.size
    }

    private fun moveToFront(index: Int, entry: ZipEntryDescription, content: ByteArray) {
        System.arraycopy(entries, 0, entries, 1, index)
        System.arraycopy(contents, 0, contents, 1, index)
        entries[0] = entry
        contents[0] = content
    }

    @Synchronized
    fun clear() {
        entries.fill(null)
        contents.fill(null)
        count = 0
        bytes = 0
    }
}
