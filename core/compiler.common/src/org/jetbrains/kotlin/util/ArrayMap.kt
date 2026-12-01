/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

/**
 * A map from indices to values. It is used to store key-value pairs for predefined, indexed keys, as the backing storage of an
 * [AbstractArrayMapOwner]. The indices must be non-negative.
 *
 * In contrast to other map implementations, [ArrayMap] offers efficient storage and access for such indexed keys. There are two kinds of
 * implementations:
 *
 * - [DirectAccessArrayMap] stores values in an array which is indexed by each key's index. It is only suitable when key indices are dense
 *   and many values need to be stored, as the highest-value index determines the size of the backing array. It is used by
 *   [ComponentArrayOwner].
 * - [ImmutableArrayMap] stores a few key-value pairs efficiently, even when key indices are sparse. It is used by [AttributeArrayOwner].
 *
 * These two variants serve specific use cases and perform better in their domains than an ordinary hash map (in terms of space and time).
 */
sealed class ArrayMap<T : Any> : Iterable<T> {
    abstract val size: Int

    abstract operator fun get(index: Int): T?
}

/**
 * An [ArrayMap] backed by an array which gives direct access to each value. The array is accessed directly by the key's index, without any
 * kind of search.
 *
 * To achieve this, the backing array is sized at least to the largest index stored in the map, regardless of whether values are present in
 * intermediate slots. The map is therefore memory-efficient only when the stored indices are dense, as with the components of a session.
 * For a few sparse indices, most of the array is wasted, and [ImmutableArrayMap] should be used instead.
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
