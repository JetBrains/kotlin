/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.ref.createCleaner
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private fun await(description: String, condition: () -> Boolean) {
    val start = TimeSource.Monotonic.markNow()
    while (!condition()) {
        check(start.elapsedNow() < 15.seconds) { "Timed out waiting for $description" }
        Worker.current.park(1000)
    }
}

private fun gracefulShutdown() {
    val worker = Worker.start()
    val release = AtomicBoolean(false)
    val fired = AtomicBoolean(false)
    // Both stops must already be waiting when the worker dispatches again.
    // Keeping them both ready would starve the timer indefinitely.
    worker.executeAfter { while (!release.load()) Worker.current.park(1000) }
    worker.executeAfter(100) { fired.store(true) }
    val first = worker.requestTermination(processScheduledJobs = true)
    val second = worker.requestTermination(processScheduledJobs = true)
    GC.collect()
    release.store(true)
    await("first graceful stop") { first.state != FutureState.SCHEDULED }
    first.result
    check(fired.load())
    await("second graceful stop") { second.state != FutureState.SCHEDULED }
    check(second.state == FutureState.CANCELLED)
    check(runCatching { second.result }.exceptionOrNull() is IllegalStateException)
}

private fun idleTimer() {
    val interval = GC.regularGCInterval
    try {
        GC.regularGCInterval = 25.milliseconds
        GC.collect()
        val epoch = checkNotNull(GC.lastGCInfo).epoch
        // No explicit request while parked. The timer must keep working
        // across more than one expired wait, even on an almost empty heap.
        await("periodic collection") { checkNotNull(GC.lastGCInfo).epoch >= epoch + 2 }
    } finally {
        GC.regularGCInterval = interval
        GC.collect()
    }
}

private class Resource {
    val calls = AtomicInt(0)
}

private fun retainCleaners(resources: List<Resource>) {
    val cleaners = resources.map { resource ->
        createCleaner(resource) { val _ = it.calls.fetchAndAdd(1) }
    }
    val witness = WeakReference(cleaners.first())
    GC.collect()
    check(resources.none { it.calls.load() != 0 })
    check(witness.value === cleaners.first())
}

private fun cleanerBatches() {
    val batches = List(4) { List(256) { Resource() } }
    for (batch in batches) {
        retainCleaners(batch)
        GC.collect()
    }
    // Check exactly-once execution independently of batch merging.
    GC.collect()
    await("cleaner worker") { batches.all { batch -> batch.all { it.calls.load() > 0 } } }
    GC.collect()
    check(batches.all { batch -> batch.all { it.calls.load() == 1 } })
}

private fun installReentrantCleaner(done: AtomicBoolean) {
    val cleaner = createCleaner(done) {
        GC.collect()
        it.store(true)
    }
    check(WeakReference(cleaner).value === cleaner)
}

private fun reentrantCollection() {
    val done = AtomicBoolean(false)
    installReentrantCleaner(done)
    // Keep the timeout on a separate thread from both the cleaner and
    // the collector. A synchronous outer wait would mask a self-deadlock.
    GC.schedule()
    await("collection inside a cleaner") { done.load() }
    // A normal caller still waits for the worker to finish its older job.
    GC.collect()
}

private class Gate {
    val ready = AtomicInt(0)
    val released = AtomicBoolean(false)
}

private fun parkedRoots(count: Int, benchmark: Boolean) {
    val gate = Gate()
    val workers = List(count) { Worker.start() }
    try {
        val futures = workers.mapIndexed { index, worker ->
            worker.execute(TransferMode.SAFE, { gate to index }) { (gate, id) ->
                val root = IntArray(512) { id + it }
                val weak = WeakReference(root)
                val _ = gate.ready.fetchAndAdd(1)
                while (!gate.released.load()) Worker.current.park(1000)
                check(weak.value === root)
                root.sum()
            }
        }
        await("worker registration") { gate.ready.load() == count }
        repeat(3) { GC.collect() }
        val pauses = LongArray(if (benchmark) 100 else 4)
        val wall = LongArray(pauses.size)
        for (i in pauses.indices) {
            val start = TimeSource.Monotonic.markNow()
            GC.collect()
            wall[i] = start.elapsedNow().inWholeNanoseconds
            val gc = checkNotNull(GC.lastGCInfo)
            pauses[i] = gc.firstPauseEndTimeNs - gc.firstPauseStartTimeNs
        }
        if (benchmark) {
            pauses.sort()
            wall.sort()
            println("parked_$count first_pause_p50_ns=${pauses[49]} first_pause_p95_ns=${pauses[94]} collect_p50_ns=${wall[49]}")
        }
        gate.released.store(true)
        futures.forEachIndexed { id, future -> check(future.result == (id until id + 512).sum()) }
    } finally {
        gate.released.store(true)
        val stops = workers.map { it.requestTermination() }
        GC.collect()
        stops.forEach { it.result }
    }
}

fun main(args: Array<String>) {
    if ("--graceful-stop" in args) {
        gracefulShutdown()
        println("OK")
        return
    }
    if ("--nested-collection" in args) {
        reentrantCollection()
        println("OK")
        return
    }
    val benchmark = "--benchmark" in args
    idleTimer()
    for (count in listOf(1, 8, 32)) parkedRoots(count, benchmark)
    cleanerBatches()
    println("OK")
}
