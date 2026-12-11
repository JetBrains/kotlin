/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.collections

import org.jetbrains.kotlinx.lincheck.RandomProvider
import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.annotations.Param
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.paramgen.IntGen
import org.jetbrains.kotlinx.lincheck.paramgen.ParameterGenerator
import org.jetbrains.kotlinx.lincheck.strategy.stress.StressOptions
import java.io.Serializable
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.test.Test

// Only to keep all subjects, both real and sequential models, in the same shape.
interface CollectionSnapshotSubject {
    @Operation
    fun add(value: Int): Boolean

    @Operation
    fun remove(value: Int): Boolean

    @Operation
    fun listSnapshot(): Any

    @Operation
    fun typedArraySnapshot(): Any
}

@Param(name = "addValue", gen = UniqueIntGen::class, conf = "0:99")
@Param(name = "removeValue", gen = IntGen::class, conf = "0:99")
abstract class CollectionSnapshotTest : CollectionSnapshotSubject {
    protected abstract fun addElement(value: Int): Boolean

    protected abstract fun removeElement(value: Int): Boolean

    protected abstract fun listResult(): Any

    protected abstract fun typedArrayResult(): Any

    protected fun runStressTest(sequentialSpecification: Class<*> = this::class.java) =
        StressOptions().sequentialSpecification(sequentialSpecification).check(this::class)

    @Operation
    override fun add(@Param(name = "addValue") value: Int): Boolean = addElement(value)

    @Operation
    override fun remove(@Param(name = "removeValue") value: Int): Boolean = removeElement(value)

    @Operation
    override fun listSnapshot(): Any = listResult()

    @Operation
    override fun typedArraySnapshot(): Any = typedArrayResult()
}

class CopyOnWriteArrayListSnapshotTest : CollectionSnapshotTest() {
    private val concurrentList = CopyOnWriteArrayList<Int>()

    override fun addElement(value: Int): Boolean = concurrentList.add(value)

    override fun removeElement(value: Int): Boolean = concurrentList.remove(value)

    // Copy-on-write iterators are snapshots, so the returned list is linearizable.
    override fun listResult(): Any = concurrentList.toList()

    // The returned array is converted to a list, because Lincheck compares arrays by identity.
    override fun typedArrayResult(): Any = concurrentList.toTypedArray().toList()

    @Test
    fun stressTest() = runStressTest()
}

class CopyOnWriteArraySetSnapshotTest : CollectionSnapshotTest() {
    private val concurrentSet = CopyOnWriteArraySet<Int>()

    override fun addElement(value: Int): Boolean = concurrentSet.add(value)

    override fun removeElement(value: Int): Boolean = concurrentSet.remove(value)

    // Copy-on-write iterators are snapshots, so the returned list is linearizable.
    override fun listResult(): Any = concurrentSet.toList()

    // The returned array is converted to a list, because Lincheck compares arrays by identity.
    override fun typedArrayResult(): Any = concurrentSet.toTypedArray().toList()

    @Test
    fun stressTest() = runStressTest()
}

class ConcurrentLinkedQueueSnapshotTest : CollectionSnapshotTest() {
    private val concurrentQueue = ConcurrentLinkedQueue<Int>()

    override fun addElement(value: Int): Boolean = concurrentQueue.offer(value)

    override fun removeElement(@Suppress("UNUSED_PARAMETER") value: Int): Boolean = concurrentQueue.poll() != null

    // The iterator is weakly consistent: elements omitted before the last returned one must be absent from the live state.
    override fun listResult(): Any = WeaklyConsistentSnapshot(concurrentQueue.toList())

    // The array view is weakly consistent: elements omitted before the last returned one must be absent from the live state.
    override fun typedArrayResult(): Any = WeaklyConsistentSnapshot(concurrentQueue.toTypedArray().toList())

    @Suppress("unused")
    class Model : CollectionSnapshotSubject {
        private val queue = ArrayDeque<Int>()
        private val addedElements = mutableListOf<Int>()

        override fun add(value: Int): Boolean {
            queue.addLast(value)
            addedElements += value
            return true
        }

        override fun remove(@Suppress("UNUSED_PARAMETER") value: Int): Boolean {
            return queue.removeFirstOrNull() != null
        }

        override fun listSnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, RequireAbsentBeforeLast(queue.trustedSnapshot()))

        override fun typedArraySnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, RequireAbsentBeforeLast(queue.trustedSnapshot()))
    }

    @Test
    fun stressTest() = runStressTest(Model::class.java)
}

class ConcurrentLinkedDequeSnapshotTest : CollectionSnapshotTest() {
    private val concurrentDeque = ConcurrentLinkedDeque<Int>()

    override fun addElement(value: Int): Boolean {
        concurrentDeque.addLast(value)
        return true
    }

    override fun removeElement(@Suppress("UNUSED_PARAMETER") value: Int): Boolean = concurrentDeque.pollFirst() != null

    // The iterator is weakly consistent: elements omitted before the last returned one must be absent from the live state.
    override fun listResult(): Any = WeaklyConsistentSnapshot(concurrentDeque.toList())

    // The array view is weakly consistent: elements omitted before the last returned one must be absent from the live state.
    override fun typedArrayResult(): Any = WeaklyConsistentSnapshot(concurrentDeque.toTypedArray().toList())

    class Model : CollectionSnapshotSubject {
        private val deque = ArrayDeque<Int>()
        private val addedElements = mutableListOf<Int>()

        override fun add(value: Int): Boolean {
            deque.addLast(value)
            addedElements += value
            return true
        }

        override fun remove(@Suppress("UNUSED_PARAMETER") value: Int): Boolean {
            return deque.removeFirstOrNull() != null
        }

        override fun listSnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, RequireAbsentBeforeLast(deque.trustedSnapshot()))

        override fun typedArraySnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, RequireAbsentBeforeLast(deque.trustedSnapshot()))
    }

    @Test
    fun stressTest() = runStressTest(Model::class.java)
}

class ConcurrentSkipListSetSnapshotTest : CollectionSnapshotTest() {
    private val concurrentSet = ConcurrentSkipListSet<Int>()

    override fun addElement(value: Int): Boolean = concurrentSet.add(value)

    override fun removeElement(value: Int): Boolean = concurrentSet.remove(value)

    // The iterator is weakly consistent: results are ordered without duplicates and may omit concurrently added values.
    override fun listResult(): Any = WeaklyConsistentSnapshot(concurrentSet.toList())

    // The array view is weakly consistent: results are ordered without duplicates and may omit concurrently added values.
    override fun typedArrayResult(): Any = WeaklyConsistentSnapshot(concurrentSet.toTypedArray().toList())

    class Model : CollectionSnapshotSubject {
        private val set = sortedSetOf<Int>()
        private val addedElements = mutableListOf<Int>()

        override fun add(value: Int): Boolean {
            addedElements += value
            return set.add(value)
        }

        override fun remove(value: Int): Boolean {
            return set.remove(value)
        }

        // Empty results are intentionally accepted with at most one live element to accommodate a lagging size estimate.
        // With more live elements, requiring a non-empty result keeps the matcher useful without enforcing a full snapshot.
        override fun listSnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, requireNonEmpty = set.size > 1, requireSortedDistinct = true)

        override fun typedArraySnapshot(): Any =
            ExpectedWeaklyConsistentSnapshot(addedElements, requireNonEmpty = set.size > 1, requireSortedDistinct = true)
    }

    @Test
    fun stressTest() = runStressTest(Model::class.java)
}

class UniqueIntGen(
    @Suppress("UNUSED_PARAMETER") randomProvider: RandomProvider,
    configuration: String,
) : ParameterGenerator<Int> {
    private val minValue = configuration.substringBefore(':').toInt()
    private val maxValue = configuration.substringAfter(':').toInt()
    private var nextValue = minValue

    override fun generate(): Int {
        check(nextValue <= maxValue)
        return nextValue++
    }

    override fun reset() {
        nextValue = minValue
    }
}

private class WeaklyConsistentSnapshot(val elements: List<Int>) : Serializable {
    override fun equals(other: Any?): Boolean = when (other) {
        is WeaklyConsistentSnapshot -> elements == other.elements
        is ExpectedWeaklyConsistentSnapshot -> other.matches(elements)
        else -> false
    }

    override fun hashCode(): Int = elements.hashCode()

    override fun toString(): String = elements.toString()
}

private data class RequireAbsentBeforeLast(val liveElements: Collection<Int>) : Serializable

private class ExpectedWeaklyConsistentSnapshot(
    private val addedElements: List<Int>,
    /**
     * When set, makes [matches] verify that unmatched elements in the weakly consistent snapshot before the last match are absent from
     * the sequential model.
     *
     * This is specifically for [ConcurrentLinkedQueue] and [ConcurrentLinkedDeque], where a removed element can still be observed by an
     * iterator. But if it wasn't observed, it must have been actually removed and not exist in the sequential model.
     */
    private val requireAbsentBeforeLast: RequireAbsentBeforeLast? = null,
    private val requireNonEmpty: Boolean = false,
    private val requireSortedDistinct: Boolean = false,
) : Serializable {
    override fun equals(other: Any?): Boolean = when (other) {
        is WeaklyConsistentSnapshot -> matches(other.elements)
        is ExpectedWeaklyConsistentSnapshot ->
            addedElements == other.addedElements &&
                    requireSortedDistinct == other.requireSortedDistinct &&
                    requireAbsentBeforeLast == other.requireAbsentBeforeLast &&
                    requireNonEmpty == other.requireNonEmpty
        else -> false
    }

    override fun hashCode(): Int = addedElements.hashCode()

    fun matches(elements: List<Int>): Boolean {
        if (requireNonEmpty && elements.isEmpty()) return false
        if (requireSortedDistinct && (elements != elements.sorted() || elements.size != elements.distinct().size)) {
            return false
        }
        val source = if (requireSortedDistinct) addedElements.distinct().sorted() else addedElements
        var elementIndex = 0
        val matchedIndices = mutableSetOf<Int>()
        for (sourceIndex in source.indices) {
            if (elementIndex == elements.size) break
            if (source[sourceIndex] == elements[elementIndex]) {
                matchedIndices += sourceIndex
                elementIndex++
            }
        }
        if (elementIndex != elements.size) return false

        requireAbsentBeforeLast?.let {
            val lastMatchedIndex = matchedIndices.maxOrNull() ?: source.lastIndex
            for (sourceIndex in 0..lastMatchedIndex) {
                if (sourceIndex !in matchedIndices && source[sourceIndex] in it.liveElements) return false
            }
        }
        return true
    }
}

private fun <T> Collection<T>.trustedSnapshot(): List<T> {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN", "UNCHECKED_CAST")
    return (this as java.util.Collection<T>).toArray().mapTo(ArrayList()) { it as T }
}
