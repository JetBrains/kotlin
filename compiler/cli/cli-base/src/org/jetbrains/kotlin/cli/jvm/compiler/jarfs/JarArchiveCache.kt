/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import org.jetbrains.kotlin.utils.SegmentedLruMap
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Inflater

// The heuristically chosen values for the number of open archives. Suitable for large projects.
private const val PROTECTED_OPEN_ARCHIVES = 40
private const val PROBATIONAL_OPEN_ARCHIVES = 20

class JarArchiveCache(
    private val unmapBuffer: MappedByteBuffer.() -> Unit,
    private val onInvalidArchive: (Path, Exception) -> Unit,
) {
    private val archives = ConcurrentHashMap<String, JarArchive>()

    private val droppedArchives = ArrayList<OpenArchive>()

    private val openArchives = SegmentedLruMap<Path, OpenArchive>(PROTECTED_OPEN_ARCHIVES, PROBATIONAL_OPEN_ARCHIVES) {
        droppedArchives += it
    }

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

    @get:TestOnly
    val cachedArchivePaths: List<Path>
        get() = archives.values.map { it.path }

    private fun readContents(path: Path, entry: ZipEntryDescription): ByteArray {
        val openArchive = acquire(path)
        try {
            return synchronized(openArchive) {
                openArchive.read(entry)
            }
        } finally {
            release(openArchive)
        }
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
