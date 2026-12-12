/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

/**
 * A read-only map from `TypeRegistry` indices to values, which is the storage of an [AbstractArrayMapOwner]. Indices are non-negative.
 *
 * There are two kinds of implementations:
 *
 * - [DirectAccessArrayMap] is mutable and suitable for dense indices. It's used by [ComponentArrayOwner].
 * - [ImmutableArrayMap] is immutable and suitable for a few sparse indices. It's used by [AttributeArrayOwner].
 */
sealed class ArrayMap<T : Any> : Iterable<T> {
    abstract val size: Int

    abstract operator fun get(index: Int): T?
}

/**
 * An [ArrayMap] which gives direct access to each value: [get] and [set] go straight to the array slot at the key's index, without any
 * kind of search.
 *
 * To achieve this, the backing array reserves a slot for every key index up to at least the largest index stored in the map, whether a
 * key is present or not. The array grows as needed when a larger index is set. The map is therefore memory-efficient only when the stored
 * indices are dense, as with the components of a session. For a few sparse indices, most of the array is wasted.
 *
 * The map is mutable and not thread safe.
 */
internal class DirectAccessArrayMap<T : Any> : ArrayMap<T>() {
    companion object {
        private const val DEFAULT_SIZE = 20
        private const val INCREASE_K = 2
    }

    private var data: Array<Any?> = arrayOfNulls(DEFAULT_SIZE)

    override var size: Int = 0
        private set

    private fun ensureCapacity(index: Int) {
        if (data.size > index) return
        var newSize = data.size
        do {
            newSize *= INCREASE_K
        } while (newSize <= index)
        data = data.copyOf(newSize)
    }

    operator fun set(index: Int, value: T) {
        ensureCapacity(index)
        if (data[index] == null) {
            size++
        }
        data[index] = value
    }

    override operator fun get(index: Int): T? {
        @Suppress("UNCHECKED_CAST")
        return data.getOrNull(index) as T?
    }

    override fun iterator(): Iterator<T> {
        return object : AbstractIterator<T>() {
            private var index = -1

            override fun computeNext() {
                do {
                    index++
                } while (index < data.size && data[index] == null)
                if (index >= data.size) {
                    done()
                } else {
                    @Suppress("UNCHECKED_CAST")
                    setNext(data[index] as T)
                }
            }
        }
    }
}
