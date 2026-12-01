/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

/**
 * An immutable [ArrayMap] for [AttributeArrayOwner]s, such as the attributes of FIR declarations and cone types. These maps usually hold
 * only a few entries with sparse indices. Instead of being changed in place, the map is replaced with the result of [plus] or [minus].
 *
 * ### Representations
 *
 * Each operation returns the smallest representation for the resulting number of entries:
 *
 * - 0 entries: [EmptyImmutableArrayMap]
 * - 1 entry: [OneElementImmutableArrayMap]
 * - 2 entries: [TwoElementImmutableArrayMap]
 * - 3–4 entries: [SmallImmutableArrayMap]
 * - 5 or more entries: [LargeImmutableArrayMap]
 *
 * The representations up to four entries store the index/value pairs in fields instead of an array. This avoids the backing array of a
 * [DirectAccessArrayMap], which is sized by the largest index instead of by the number of entries. For attributes, such a backing array
 * would waste most of its memory on empty slots.
 *
 * [TwoElementImmutableArrayMap] was chosen as a dedicated representation for two-entry maps over reusing [SmallImmutableArrayMap], as among
 * maps with more than one entry, two entries are by far the most common. This saves 16 bytes over [SmallImmutableArrayMap] per instance.
 *
 * ### Packed and sorted entries
 *
 * All representations keep their entries packed into the front slots. Thanks to this, the size of a [SmallImmutableArrayMap] follows from
 * its last slot, so no `size` field or counting is necessary.
 *
 * The entries are also sorted by index. Sorting costs only a few comparisons, because every change creates a new map anyway, and it
 * provides the following guarantees:
 *
 * - The iteration order is ascending by index for every representation. It doesn't change when the map switches its representation, e.g.,
 *   when it grows from four to five entries.
 * - The same set of entries always has the same layout and iteration order, regardless of the order in which the entries were added. For
 *   example, rendered attributes then don't depend on how the attributes were collected.
 *
 * ### Thread safety
 *
 * Given that the map is immutable, it can be read concurrently from any thread, and it can be shared between owners instead of being
 * copied. Thanks to the final field semantics of the JVM memory model, a map is fully visible to other threads even if the reference to it
 * is published via a data race.
 */
internal sealed class ImmutableArrayMap<T : Any> : ArrayMap<T>() {
    /**
     * Returns a map which contains the entries of this map and [value] at [index], replacing the value already at [index]. If [value] is
     * already stored at [index], returns this map. [index] must be non-negative.
     */
    fun plus(index: Int, value: T): ImmutableArrayMap<T> {
        checkIndex(index)
        return plusImpl(index, value)
    }

    /**
     * Returns a map which contains the entries of this map except the entry at [index], or this map if there is no entry at [index].
     * [index] must be non-negative.
     */
    fun minus(index: Int): ImmutableArrayMap<T> {
        checkIndex(index)
        return minusImpl(index)
    }

    /**
     * Implements [plus] for a valid [index].
     */
    protected abstract fun plusImpl(index: Int, value: T): ImmutableArrayMap<T>

    /**
     * Implements [minus] for a valid [index].
     */
    protected abstract fun minusImpl(index: Int): ImmutableArrayMap<T>

    private fun checkIndex(index: Int) {
        require(index >= 0) { "The index of an array map entry must be non-negative, but it is $index." }
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun <T : Any> empty(): ImmutableArrayMap<T> = EmptyImmutableArrayMap as ImmutableArrayMap<T>

        /**
         * Creates a map which contains each of the [values] at the index returned by [indexOf]. If two values have the same index, the
         * later one wins.
         */
        inline fun <T : Any> of(values: List<T>, indexOf: (T) -> Int): ImmutableArrayMap<T> {
            var map = empty<T>()
            for (value in values) {
                map = map.plus(indexOf(value), value)
            }
            return map
        }
    }
}

/**
 * The [ImmutableArrayMap] without entries.
 *
 * The type argument is [Any] instead of [Nothing], because a `Nothing` parameter in [plusImpl] would be compiled to `Void`, which every
 * call through [ImmutableArrayMap.empty] would fail to cast to.
 */
internal object EmptyImmutableArrayMap : ImmutableArrayMap<Any>() {
    override val size: Int
        get() = 0

    override fun get(index: Int): Any? = null

    override fun plusImpl(index: Int, value: Any): ImmutableArrayMap<Any> = OneElementImmutableArrayMap(index, value)

    override fun minusImpl(index: Int): ImmutableArrayMap<Any> = this

    override fun iterator(): Iterator<Any> = emptyList<Any>().iterator()
}

/**
 * An [ImmutableArrayMap] with exactly one entry.
 */
internal class OneElementImmutableArrayMap<T : Any>(
    private val index: Int,
    private val value: T,
) : ImmutableArrayMap<T>() {
    override val size: Int
        get() = 1

    override fun get(index: Int): T? = if (index == this.index) value else null

    override fun plusImpl(index: Int, value: T): ImmutableArrayMap<T> = when {
        index == this.index -> if (value === this.value) this else OneElementImmutableArrayMap(index, value)
        index < this.index -> TwoElementImmutableArrayMap(index, value, this.index, this.value)
        else -> TwoElementImmutableArrayMap(this.index, this.value, index, value)
    }

    override fun minusImpl(index: Int): ImmutableArrayMap<T> = if (index == this.index) empty() else this

    override fun iterator(): Iterator<T> = object : AbstractIterator<T>() {
        private var slot = 0

        override fun computeNext() {
            if (slot++ == 0) setNext(value) else done()
        }
    }
}

/**
 * An [ImmutableArrayMap] with exactly two entries, sorted by index (`index0 < index1`).
 */
internal class TwoElementImmutableArrayMap<T : Any>(
    private val index0: Int,
    private val value0: T,
    private val index1: Int,
    private val value1: T,
) : ImmutableArrayMap<T>() {
    override val size: Int
        get() = 2

    override fun get(index: Int): T? = when (index) {
        index0 -> value0
        index1 -> value1
        else -> null
    }

    override fun plusImpl(index: Int, value: T): ImmutableArrayMap<T> = when {
        index == index0 -> if (value === value0) this else TwoElementImmutableArrayMap(index, value, index1, value1)
        index == index1 -> if (value === value1) this else TwoElementImmutableArrayMap(index0, value0, index, value)
        index < index0 -> SmallImmutableArrayMap.of(index, value, index0, value0, index1, value1)
        index < index1 -> SmallImmutableArrayMap.of(index0, value0, index, value, index1, value1)
        else -> SmallImmutableArrayMap.of(index0, value0, index1, value1, index, value)
    }

    override fun minusImpl(index: Int): ImmutableArrayMap<T> = when (index) {
        index0 -> OneElementImmutableArrayMap(index1, value1)
        index1 -> OneElementImmutableArrayMap(index0, value0)
        else -> this
    }

    override fun iterator(): Iterator<T> = object : AbstractIterator<T>() {
        private var slot = 0

        override fun computeNext() {
            when (slot++) {
                0 -> setNext(value0)
                1 -> setNext(value1)
                else -> done()
            }
        }
    }
}

/**
 * An [ImmutableArrayMap] with three or four entries, sorted by index and packed into the front slots.
 *
 * With three entries, the last slot at [index3]/[value3] is unoccupied, which is marked by a [NO_INDEX] index and `null` value. [NO_INDEX]
 * never matches a legitimate index and stored values cannot be `null`, so the entry cannot be mistaken for an occupied slot.
 */
internal class SmallImmutableArrayMap<T : Any> private constructor(
    private val index0: Int,
    private val value0: T,
    private val index1: Int,
    private val value1: T,
    private val index2: Int,
    private val value2: T,
    private val index3: Int,
    private val value3: T?,
) : ImmutableArrayMap<T>() {
    override val size: Int
        get() = if (index3 == NO_INDEX) 3 else 4

    override fun get(index: Int): T? = when (index) {
        index0 -> value0
        index1 -> value1
        index2 -> value2
        index3 -> value3
        else -> null
    }

    override fun plusImpl(index: Int, value: T): ImmutableArrayMap<T> = when (index) {
        // For replacement, we use the constructor directly instead of the `of` functions because a `null` `value3` might have to be copied
        // as-is, depending on whether the last slot is occupied. The `of` functions either accept three or four non-null entries, so they
        // do not fit this use case.
        index0 -> if (value === value0) this else SmallImmutableArrayMap(index, value, index1, value1, index2, value2, index3, value3)
        index1 -> if (value === value1) this else SmallImmutableArrayMap(index0, value0, index, value, index2, value2, index3, value3)
        index2 -> if (value === value2) this else SmallImmutableArrayMap(index0, value0, index1, value1, index, value, index3, value3)
        index3 -> if (value === value3) this else SmallImmutableArrayMap(index0, value0, index1, value1, index2, value2, index, value)
        else -> plusNewEntry(index, value)
    }

    /**
     * Implements [plusImpl] for an [index] which is not in the map yet.
     */
    private fun plusNewEntry(index: Int, value: T): ImmutableArrayMap<T> {
        if (index3 != NO_INDEX) {
            return LargeImmutableArrayMap.withInsertedEntry(
                intArrayOf(index0, index1, index2, index3),
                arrayOf(value0, value1, value2, value3),
                index,
                value,
            )
        }

        return when {
            index < index0 -> of(index, value, index0, value0, index1, value1, index2, value2)
            index < index1 -> of(index0, value0, index, value, index1, value1, index2, value2)
            index < index2 -> of(index0, value0, index1, value1, index, value, index2, value2)
            else -> of(index0, value0, index1, value1, index2, value2, index, value)
        }
    }

    override fun minusImpl(index: Int): ImmutableArrayMap<T> {
        if (value3 == null) {
            return when (index) {
                index0 -> TwoElementImmutableArrayMap(index1, value1, index2, value2)
                index1 -> TwoElementImmutableArrayMap(index0, value0, index2, value2)
                index2 -> TwoElementImmutableArrayMap(index0, value0, index1, value1)
                else -> this
            }
        }

        return when (index) {
            index0 -> of(index1, value1, index2, value2, index3, value3)
            index1 -> of(index0, value0, index2, value2, index3, value3)
            index2 -> of(index0, value0, index1, value1, index3, value3)
            index3 -> of(index0, value0, index1, value1, index2, value2)
            else -> this
        }
    }

    override fun iterator(): Iterator<T> = object : AbstractIterator<T>() {
        private var slot = 0

        override fun computeNext() {
            when (slot++) {
                0 -> setNext(value0)
                1 -> setNext(value1)
                2 -> setNext(value2)
                3 -> if (value3 != null) setNext(value3) else done()
                else -> done()
            }
        }
    }

    companion object {
        /**
         * The index of the unoccupied last slot of a map with three entries. It's negative, so it never matches the index of an entry,
         * which must be non-negative.
         */
        private const val NO_INDEX = -1

        const val MAX_SIZE: Int = 4

        /**
         * Creates a map with three entries. The indices must be sorted in ascending order.
         */
        fun <T : Any> of(index0: Int, value0: T, index1: Int, value1: T, index2: Int, value2: T): SmallImmutableArrayMap<T> =
            SmallImmutableArrayMap(index0, value0, index1, value1, index2, value2, NO_INDEX, null)

        /**
         * Creates a map with four entries. The indices must be sorted in ascending order.
         */
        fun <T : Any> of(
            index0: Int,
            value0: T,
            index1: Int,
            value1: T,
            index2: Int,
            value2: T,
            index3: Int,
            value3: T,
        ): SmallImmutableArrayMap<T> = SmallImmutableArrayMap(index0, value0, index1, value1, index2, value2, index3, value3)
    }
}

/**
 * An [ImmutableArrayMap] with five or more entries, stored in an array of indices sorted in ascending order and an array of the
 * corresponding values. Both arrays are exactly as large as the number of entries.
 *
 * This representation favors simplicity over speed: lookups are a linear search, and every change copies the arrays. Maps with more than
 * four attributes are rare (well under 1% of all attribute maps in measurements for KT-87817), so neither a binary search nor a more
 * elaborate structure pays off.
 */
internal class LargeImmutableArrayMap<T : Any> private constructor(
    private val indices: IntArray,
    private val values: Array<Any?>,
) : ImmutableArrayMap<T>() {
    override val size: Int
        get() = indices.size

    override fun get(index: Int): T? {
        val position = findPosition(indices, index)
        @Suppress("UNCHECKED_CAST")
        return if (hasIndexAt(position, index)) values[position] as T else null
    }

    override fun plusImpl(index: Int, value: T): ImmutableArrayMap<T> {
        val position = findPosition(indices, index)
        if (hasIndexAt(position, index)) {
            if (values[position] === value) return this

            // The indices don't change, so the (immutable) indices array can be shared.
            val newValues = values.copyOf()
            newValues[position] = value
            return LargeImmutableArrayMap(indices, newValues)
        }
        return withInsertedEntry(indices, values, position, index, value)
    }

    override fun minusImpl(index: Int): ImmutableArrayMap<T> {
        val position = findPosition(indices, index)
        if (!hasIndexAt(position, index)) return this

        val newIndices = IntArray(indices.size - 1)
        val newValues = arrayOfNulls<Any>(indices.size - 1)
        indices.copyInto(newIndices, endIndex = position)
        indices.copyInto(newIndices, destinationOffset = position, startIndex = position + 1)
        values.copyInto(newValues, endIndex = position)
        values.copyInto(newValues, destinationOffset = position, startIndex = position + 1)

        if (newIndices.size > SmallImmutableArrayMap.MAX_SIZE) {
            return LargeImmutableArrayMap(newIndices, newValues)
        }

        @Suppress("UNCHECKED_CAST")
        return SmallImmutableArrayMap.of(
            newIndices[0], newValues[0] as T,
            newIndices[1], newValues[1] as T,
            newIndices[2], newValues[2] as T,
            newIndices[3], newValues[3] as T,
        )
    }

    /**
     * Whether the entry at [position] (as returned by [findPosition]) has the given [index].
     */
    private fun hasIndexAt(position: Int, index: Int): Boolean = position < indices.size && indices[position] == index

    override fun iterator(): Iterator<T> {
        @Suppress("UNCHECKED_CAST")
        return (values as Array<T>).iterator()
    }

    companion object {
        /**
         * Creates a map with the entries given by the sorted [indices] and their [values], plus the new entry [index]/[value]. [indices]
         * must not contain [index].
         */
        fun <T : Any> withInsertedEntry(indices: IntArray, values: Array<Any?>, index: Int, value: T): LargeImmutableArrayMap<T> {
            return withInsertedEntry(indices, values, findPosition(indices, index), index, value)
        }

        /**
         * Returns the position of the first index in the sorted [indices] which is greater than or equal to [index], or [indices]`.size` if
         * there is none. This is the position of the entry with [index] if it exists, and the position at which it would be inserted
         * otherwise.
         */
        private fun findPosition(indices: IntArray, index: Int): Int {
            var position = 0
            while (position < indices.size && indices[position] < index) {
                position++
            }
            return position
        }

        private fun <T : Any> withInsertedEntry(
            indices: IntArray,
            values: Array<Any?>,
            position: Int,
            index: Int,
            value: T,
        ): LargeImmutableArrayMap<T> {
            val newIndices = IntArray(indices.size + 1)
            val newValues = arrayOfNulls<Any>(indices.size + 1)
            indices.copyInto(newIndices, endIndex = position)
            indices.copyInto(newIndices, destinationOffset = position + 1, startIndex = position)
            values.copyInto(newValues, endIndex = position)
            values.copyInto(newValues, destinationOffset = position + 1, startIndex = position)
            newIndices[position] = index
            newValues[position] = value
            return LargeImmutableArrayMap(newIndices, newValues)
        }
    }
}
