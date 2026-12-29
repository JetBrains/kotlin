/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils

import org.jetbrains.annotations.TestOnly

/**
 * A segmented LRU map, as the IntelliJ `SLRUMap`: a new value goes to the probational queue,
 * and moves to the protected queue when it is requested again. A value dropped from the protected queue goes back to the
 * probational one, and only a value dropped from the probational queue, replaced or cleared, is passed to [onDrop].
 * So values requested once cannot push the values requested repeatedly out of the map.
 *
 * Not thread-safe.
 */
class SegmentedLruMap<K : Any, V : Any>(
    private val protectedSize: Int,
    private val probationalSize: Int,
    private val onDrop: (V) -> Unit = {},
) {
    // Overriding `removeEldestEntry` inhibited JIT inlining of `HashMap.putVal` in benchmarks.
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
