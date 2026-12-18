/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.ExperimentalStdlibApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.runtime.GCInfo
import kotlinx.cinterop.StableRef

private const val WORKERS = 3
private const val WIDTH = 32
private const val BATCH = 64
private const val WARMUP = 3

private class Node(val id: Int, var next: Node? = null) {
    fun verify() {
        val other = checkNotNull(next)
        check(other.id == id.inv() && other.next === this)
    }
}

private fun cycle(id: Int): Node {
    val root = Node(id)
    root.next = Node(id.inv(), root)
    return root
}

// A worker owns each row, so plain field and array updates race only with the
// collector. All cross-worker publication goes through atomics.
private class Row(val base: Int) {
    private val slots = Array<Node?>(WIDTH) { cycle(base + it) }
    private var held: Node? = cycle(base + WIDTH)
    private val witness = WeakReference(checkNotNull(held))

    fun rotate(right: Boolean) {
        val last = slots.lastIndex
        val removed = checkNotNull(slots[if (right) last else 0])
        if (right) {
            slots.copyInto(slots, destinationOffset = 1, endIndex = last)
        } else {
            slots.copyInto(slots, startIndex = 1)
        }
        // Move the sole strong reference from a field to an array slot, then
        // move the displaced element back. A marker can see either side first.
        val free = if (right) 0 else last
        slots[free] = null
        slots[free] = held
        held = removed
        removed.verify()
        check(checkNotNull(witness.value).id == base + WIDTH)
    }

    fun verify() {
        var seen = 0L
        for (i in 0..WIDTH) {
            val node = checkNotNull(if (i == WIDTH) held else slots[i])
            node.verify()
            val index = node.id - base
            check(index in 0..WIDTH)
            seen = seen or (1L shl index)
        }
        check(seen == (1L shl (WIDTH + 1)) - 1)
    }
}

private class Shared(val benchmark: Boolean) {
    val stop = AtomicBoolean(false)
    val mailbox = AtomicReference<Node?>(null)
    val probe = AtomicReference<WeakReference<Node>?>(null)
}

// GCInfo records raw readings from this same steady clock. TimeSource marks
// have no public conversion to that clock's absolute nanosecond values.
@Suppress("DEPRECATION_ERROR")
private fun timestamp(): Long = kotlin.system.getTimeNanos()

private class Mutator(private val shared: Shared, private val worker: Int) {
    val ready = AtomicBoolean(false)
    // Both ring sizes are powers of two. Reverse the rotation on each pass.
    private val rows = Array(if (shared.benchmark) 2048 else 512) { Row((it * WORKERS + worker) * (WIDTH + 1)) }
    private val retained = arrayOfNulls<Node>(128)
    private var batches = 0
    private var times = LongArray(if (shared.benchmark) 8192 else 0)

    fun run(): WeakReference<Node> {
        var iteration = 0
        try {
            do {
                repeat(BATCH) {
                    val i = iteration++
                    rows[i and rows.lastIndex].rotate(i and rows.size == 0)
                    val fresh = cycle(i * WORKERS + worker)
                    val previous = shared.mailbox.load()
                    val displaced = when (i and 3) {
                        0 -> shared.mailbox.exchange(null)
                        1 -> shared.mailbox.compareAndExchange(previous, fresh)
                        2 -> if (shared.mailbox.compareAndSet(previous, fresh)) previous else null
                        else -> shared.mailbox.exchange(fresh)
                    }
                    displaced?.verify()
                    retained[i and retained.lastIndex] = displaced
                }

                // Race weak loads with losing the last strong reference. A
                // successful load must be safe to promote back to a strong root.
                shared.probe.exchange(WeakReference(cycle(iteration)))?.let { weak ->
                    val promoted = weak.value
                    if (promoted == null) {
                        check(weak.value == null)
                    } else {
                        promoted.verify()
                        retained[batches and retained.lastIndex] = promoted
                    }
                }
                val stable = StableRef.create(cycle(iteration))
                try {
                    stable.get().verify()
                } finally {
                    stable.dispose()
                }
                if (shared.benchmark) {
                    if (batches == times.size) times = times.copyOf(times.size * 2)
                    times[batches] = timestamp()
                }
                if (batches++ == 0) ready.store(true)
            } while (!shared.stop.load())
        } finally {
            // Let the coordinator observe the failed future if a check threw.
            ready.store(true)
        }
        return WeakReference(cycle(iteration))
    }

    fun verify() {
        check(batches > 0)
        rows.forEach { it.verify() }
        retained.forEach { it?.verify() }
    }

    // Count completed batches within the GC's recorded interval. This excludes
    // time spent waiting for the collection to start or finalizers to finish.
    fun progress(start: Long, end: Long): Int {
        fun lowerBound(t: Long): Int {
            var low = 0
            var high = batches
            while (low < high) {
                val mid = (low + high) ushr 1
                if (times[mid] < t) low = mid + 1 else high = mid
            }
            return low
        }
        return lowerBound(end) - lowerBound(start)
    }
}

private fun report(samples: List<GCInfo>, mutators: List<Mutator>) {
    fun summary(name: String, values: List<Long>) {
        if (values.isEmpty()) return
        val sorted = values.sorted()
        fun percentile(p: Int) = sorted[(p * sorted.size - 1) / 100]
        println("$name samples=${sorted.size} p50=${percentile(50)} p95=${percentile(95)} max=${sorted.last()}")
    }
    val durations = samples.map { it.endTimeNs - it.startTimeNs }
    val first = samples.map { it.firstPauseEndTimeNs - it.firstPauseStartTimeNs }
    val second = samples.map { checkNotNull(it.secondPauseEndTimeNs) - checkNotNull(it.secondPauseStartTimeNs) }
    summary("collection_ns", durations)
    summary("first_pause_ns", first)
    summary("second_pause_ns", second)
    summary("total_paused_ns", samples.indices.map { first[it] + second[it] })
    // Include time to reach safepoints. Threads may stop at different times,
    // so this is an upper bound on the time a worker spends suspended.
    val firstRequestToResume = samples.map { it.firstPauseEndTimeNs - it.firstPauseRequestTimeNs }
    summary("first_request_to_resume_ns", firstRequestToResume)
    summary("total_request_to_resume_ns", samples.mapIndexed { i, gc ->
        firstRequestToResume[i] + (checkNotNull(gc.secondPauseEndTimeNs) - checkNotNull(gc.secondPauseRequestTimeNs))
    })
    val batches = samples.map { gc ->
        mutators.sumOf { it.progress(gc.startTimeNs, gc.endTimeNs).toLong() }
    }
    summary("completed_batches_during_gc", batches)
    summary("completed_batches_between_pauses", samples.map { gc ->
        val end = checkNotNull(gc.secondPauseRequestTimeNs)
        mutators.sumOf { it.progress(gc.firstPauseEndTimeNs, end).toLong() }
    })
    summary("completed_batches_after_second_pause", samples.map { gc ->
        val start = checkNotNull(gc.secondPauseEndTimeNs)
        mutators.sumOf { it.progress(start, gc.endTimeNs).toLong() }
    })
    // Compare throughput as well as work per collection. Slower collections
    // leave more time to finish batches even at the same mutation rate.
    val totalNs = durations.sum()
    if (totalNs > 0) {
        val iterationsPerSecond = batches.sum() * BATCH * 1e9 / totalNs
        println("worker_iterations_per_second_during_gc=${iterationsPerSecond.toLong()} batch_size=$BATCH")
    }
}

fun main(args: Array<String>) {
    val benchmark = "--benchmark" in args
    val shared = Shared(benchmark)
    val mutators = List(WORKERS) { Mutator(shared, it) }
    val workers = List(WORKERS) { Worker.start() }
    val samples = mutableListOf<GCInfo>()
    val dead = try {
        val futures = workers.mapIndexed { i, worker ->
            worker.execute(TransferMode.SAFE, { mutators[i] }) { it.run() }
        }
        for (mutator in mutators) while (!mutator.ready.load()) {}
        repeat(if (benchmark) WARMUP + 30 else 8) { i ->
            GC.collect()
            val info = checkNotNull(GC.lastGCInfo)
            check(info.secondPauseStartTimeNs != null) { "Expected concurrent marking between two pauses" }
            if (benchmark && i >= WARMUP) samples.add(info)
        }
        shared.stop.store(true)
        futures.map { it.result }
    } finally {
        shared.stop.store(true)
        workers.forEach { it.requestTermination().result }
    }
    shared.mailbox.load()?.verify()
    // Worker stacks and the worker futures' producer closures are now gone.
    GC.collect()
    GC.collect()
    dead.forEach { check(it.value == null) }
    mutators.forEach { it.verify() }
    if (benchmark) report(samples.distinctBy { it.epoch }, mutators)
    println("OK")
}
