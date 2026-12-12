/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.io

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

/**
 * A 'sliding window mapped buffer' allowing efficient mapping of large files beyond the 2GB ByteBuffer limit.
 *
 * @property dataSize The max size of the data to be mapped, usually the file size.
 * @property mapBuffer A callback to create a [ByteBuffer] given an offset and size.
 * @property unmapBuffer A callback to release/unmap a given [ByteBuffer].
 * @property defaultByteOrder default byte order for multibyte data extraction.
 * @property windowSizeBytes maximum sliding window size (defaults to 2 GiB - 1; configurable for hermetic testing).
 */
class LargeDynamicMappedBuffer(
    internal val dataSize: Long,
    private val mapBuffer: (Long, Long) -> ByteBuffer, // (offset, size) -> ByteBuffer
    private val unmapBuffer: ByteBuffer.() -> Unit,
    private val defaultByteOrder: ByteOrder = ByteOrder.nativeOrder(),
    private val windowSizeBytes: Long = Int.MAX_VALUE.toLong(),
) {

    init {
        require(dataSize >= 0L) { "dataSize must be non-negative: $dataSize" }
        require(windowSizeBytes in 1L..Int.MAX_VALUE.toLong()) {
            "windowSizeBytes must be in 1..${Int.MAX_VALUE}, got $windowSizeBytes"
        }
    }

    private class WindowState(
        val buffer: ByteBuffer,
        val start: Long,
        val end: Long,
    ) {
        // Starts at 1 representing the active `currentWindow` ownership reference.
        private val activeRefs = AtomicInteger(1)

        fun retain() {
            while (true) {
                val current = activeRefs.get()
                check(current > 0) { "WindowState already released" }
                if (activeRefs.compareAndSet(current, current + 1)) return
            }
        }

        fun release(unmapBuffer: ByteBuffer.() -> Unit) {
            if (activeRefs.decrementAndGet() == 0) {
                buffer.unmapBuffer()
            }
        }
    }

    private var currentWindow: WindowState? = null

    fun <R> withMappedRange(start: Long, end: Long, body: Mapping.() -> R): R {
        require(start >= 0L && end in (start + 1)..dataSize && end - start <= windowSizeBytes)
        val window = acquireWindow(start, end)
        return try {
            require(window.start <= start && window.end >= end && start - window.start < windowSizeBytes)
            val baseOffset = (start - window.start).toInt()
            Mapping(window.buffer, baseOffset).body()
        } finally {
            window.release(unmapBuffer)
        }
    }

    @Synchronized
    private fun acquireWindow(start: Long, end: Long): WindowState {
        var window = currentWindow
        if (window == null || window.start > start || window.end < end) {
            window = remapWindow(start)
        }
        window.retain()
        return window
    }

    @Synchronized
    private fun remapWindow(start: Long): WindowState {
        val newStart: Long
        val newEnd: Long
        val newSize: Long
        if (dataSize <= windowSizeBytes) {
            newStart = 0L
            newEnd = dataSize
            newSize = dataSize
        } else if (start + windowSizeBytes >= dataSize) {
            newStart = dataSize - windowSizeBytes
            newEnd = dataSize
            newSize = windowSizeBytes
        } else {
            newStart = start
            newEnd = start + windowSizeBytes
            newSize = windowSizeBytes
        }
        unmap()
        val mapped = mapBuffer(newStart, newSize)
        try {
            mapped.order(defaultByteOrder)
        } catch (t: Throwable) {
            try {
                mapped.unmapBuffer()
            } catch (suppressed: Throwable) {
                t.addSuppressed(suppressed)
            }
            throw t
        }
        return WindowState(mapped, newStart, newEnd).also {
            currentWindow = it
        }
    }

    fun <R> withMappedTail(body: Mapping.() -> R): R {
        val size = min(dataSize, windowSizeBytes)
        return withMappedRange(dataSize - size, dataSize, body)
    }

    fun <R> withMappedRangeFrom(start: Long, body: Mapping.() -> R): R {
        require(start in 0L until dataSize)
        val size = min(dataSize - start, windowSizeBytes)
        return withMappedRange(start, start + size, body)
    }

    @Synchronized
    fun unmap() {
        val window = currentWindow ?: return
        currentWindow = null
        window.release(unmapBuffer)
    }

    class Mapping(buffer: ByteBuffer, private val baseOffset: Int) {
        private var viewBuffer: ByteBuffer = buffer

        fun order(bo: ByteOrder) {
            if (viewBuffer.order() != bo) {
                viewBuffer = viewBuffer.duplicate().order(bo)
            }
        }

        fun getInt(offset: Int) = viewBuffer.getInt(baseOffset + offset)
        fun getLong(offset: Int) = viewBuffer.getLong(baseOffset + offset)
        fun getShort(offset: Int) = viewBuffer.getShort(baseOffset + offset)

        fun getBytes(offset: Int, length: Int): ByteArray {
            require(offset >= 0 && length >= 0 && length <= endOffset() - offset) {
                "Invalid byte range [$offset, +$length) for mapping size ${endOffset()}"
            }
            val bytes = ByteArray(length)
            val view = viewBuffer.duplicate()
            view.position(baseOffset + offset)
            view.get(bytes, 0, length)
            return bytes
        }

        /**
         * Returns a [ByteBuffer] view over `[offset, offset + length)` of the mapped data **without copying**.
         *
         * The returned buffer shares the underlying buffer storage, so it must only be used
         * while this [Mapping] is alive, i.e. before the owning [LargeDynamicMappedBuffer] is remapped or unmapped.
         */
        fun slicedBuffer(offset: Int, length: Int): ByteBuffer {
            require(offset >= 0 && length >= 0 && length <= endOffset() - offset) {
                "Invalid slice range [$offset, +$length) for mapping size ${endOffset()}"
            }
            val view = viewBuffer.duplicate()
            view.position(baseOffset + offset)
            view.limit(baseOffset + offset + length)
            return view.slice().order(viewBuffer.order())
        }

        fun endOffset(): Int = viewBuffer.capacity() - baseOffset
    }
}
