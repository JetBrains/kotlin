/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.collections

import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.annotations.Param
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.paramgen.IntGen
import org.jetbrains.kotlinx.lincheck.strategy.stress.StressOptions
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.test.Test

// With the max observed snapshot size lying below 10, this value range is reasonable to prevent repeated elements from masking snapshot
// content errors.
@Param(name = "value", gen = IntGen::class, conf = "0:9")
abstract class CollectionSnapshotTest {
    protected abstract fun addElement(value: Int): Boolean

    protected abstract fun removeElement(value: Int): Boolean

    protected abstract fun snapshotResult(): Any

    protected abstract fun typedArrayResult(): Any

    @Operation
    fun add(@Param(name = "value") value: Int): Boolean = addElement(value)

    @Operation
    fun remove(@Param(name = "value") value: Int): Boolean = removeElement(value)

    @Operation
    fun snapshot(): Any = snapshotResult()

    @Operation
    fun typedArraySnapshot(): Any = typedArrayResult()

    protected fun runStressTest() = StressOptions().check(this::class)
}

class CopyOnWriteArrayListSnapshotTest : CollectionSnapshotTest() {
    private val concurrentList = CopyOnWriteArrayList<Int>()

    override fun addElement(value: Int): Boolean = concurrentList.add(value)

    override fun removeElement(value: Int): Boolean = concurrentList.remove(value)

    // Copy-on-write iterators are snapshots, so the returned list is linearizable.
    override fun snapshotResult(): Any = concurrentList.toList()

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
    override fun snapshotResult(): Any = concurrentSet.toList()

    // The returned array is converted to a list, because Lincheck compares arrays by identity.
    override fun typedArrayResult(): Any = concurrentSet.toTypedArray().toList()

    @Test
    fun stressTest() = runStressTest()
}

class ConcurrentLinkedQueueSnapshotTest : CollectionSnapshotTest() {
    private val concurrentQueue = ConcurrentLinkedQueue<Int>()

    override fun addElement(value: Int): Boolean = concurrentQueue.offer(value)

    override fun removeElement(@Suppress("UNUSED_PARAMETER") value: Int): Boolean = concurrentQueue.poll() != null

    // The iterator is weakly consistent; `toList` is only required not to throw.
    override fun snapshotResult(): Any = concurrentQueue.toList().let { true }

    // The array view is weakly consistent; `toTypedArray` is only required not to throw.
    override fun typedArrayResult(): Any = concurrentQueue.toTypedArray().let { true }

    @Test
    fun stressTest() = runStressTest()
}

class ConcurrentLinkedDequeSnapshotTest : CollectionSnapshotTest() {
    private val concurrentDeque = ConcurrentLinkedDeque<Int>()

    override fun addElement(value: Int): Boolean {
        concurrentDeque.addLast(value)
        return true
    }

    override fun removeElement(@Suppress("UNUSED_PARAMETER") value: Int): Boolean = concurrentDeque.pollFirst() != null

    // The iterator is weakly consistent; `toList` is only required not to throw.
    override fun snapshotResult(): Any = concurrentDeque.toList().let { true }

    // The array view is weakly consistent; `toTypedArray` is only required not to throw.
    override fun typedArrayResult(): Any = concurrentDeque.toTypedArray().let { true }

    @Test
    fun stressTest() = runStressTest()
}

class ConcurrentSkipListSetSnapshotTest : CollectionSnapshotTest() {
    private val concurrentSet = ConcurrentSkipListSet<Int>()

    override fun addElement(value: Int): Boolean = concurrentSet.add(value)

    override fun removeElement(value: Int): Boolean = concurrentSet.remove(value)

    // The iterator is weakly consistent; `toList` is only required not to throw.
    override fun snapshotResult(): Any = concurrentSet.toList().let { true }

    // The array view is weakly consistent; `toTypedArray` is only required not to throw.
    override fun typedArrayResult(): Any = concurrentSet.toTypedArray().let { true }

    @Test
    fun stressTest() = runStressTest()
}
