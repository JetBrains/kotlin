/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

import kotlin.native.concurrent.Future
import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.concurrent.waitForMultipleFutures
import kotlin.native.runtime.GC
import kotlin.time.TimeSource
import kotlin.time.measureTime

private const val JOBS = 4096
private const val WARMUP = 512
private const val MASK = 0x5a5a5a5a

private fun submit(worker: Worker, input: Int): Future<Int> =
    worker.execute(TransferMode.SAFE, { input }) { it xor MASK }

private fun roundtrip(worker: Worker, first: Int, results: IntArray): Long = measureTime {
    results[0] = submit(worker, first).result
}.inWholeNanoseconds

private fun consumeBatch(worker: Worker, first: Int, results: IntArray, polls: Int): Long {
    val batch = Array(results.size) { submit(worker, first + it) }
    // A FIFO barrier puts submission and completion outside the timed section.
    check(submit(worker, -1).result == MASK.inv())
    return measureTime {
        repeat(polls) {
            for (future in batch) check(future.state == FutureState.COMPUTED)
        }
        for (i in batch.indices) results[i] = batch[i].result
    }.inWholeNanoseconds
}

private fun waitForBatch(workers: Array<Worker>, first: Int, results: IntArray): Long {
    val start = TimeSource.Monotonic.markNow()
    val batch = Array(workers.size) { submit(workers[it], first + it) }
    val pending = batch.toMutableList()
    while (pending.isNotEmpty()) {
        val ready = waitForMultipleFutures(pending, timeoutMillis = 1000)
        // The global notification can wake us without a matching completion.
        if (ready.isEmpty()) check(start.elapsedNow().inWholeSeconds < 5) { "No progress awaiting futures" }
        for (future in ready) {
            check(pending.remove(future))
            results[batch.indexOf(future)] = future.result
        }
    }
    return start.elapsedNow().inWholeNanoseconds
}

fun main(args: Array<String>) {
    val seed = args[0].toInt()
    val name = args[1]
    val width = when (name) {
        "roundtrip" -> 1
        "ready", "poll" -> 16
        "wait" -> 4
        else -> error("Unknown scenario $name")
    }
    val results = IntArray(width)
    val times = LongArray(JOBS / width)
    val workers = Array(if (name == "wait") width else 1) { Worker.start() }
    try {
        var hash = seed.toLong()
        var startEpoch = 0L
        for (sample in -(WARMUP / width) until times.size) {
            if (sample == 0) startEpoch = GC.lastGCInfo?.epoch ?: 0L
            val first = seed + sample * width
            val elapsed = when (name) {
                "ready" -> consumeBatch(workers[0], first, results, polls = 0)
                "poll" -> consumeBatch(workers[0], first, results, polls = 4)
                "wait" -> waitForBatch(workers, first, results)
                else -> roundtrip(workers[0], first, results)
            }
            // Validate every value against its submission slot. All
            // scenarios hash the same stream regardless of completion order.
            for (i in results.indices) {
                check(results[i] == ((first + i) xor MASK))
                if (sample >= 0) hash = hash * 31 + results[i]
            }
            if (sample >= 0) times[sample] = elapsed
        }
        val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
        times.sort()
        fun percentile(p: Int) = times[(times.size * p - 1) / 100]
        println(
            "$name samples=${times.size} p50=${percentile(50)} p95=${percentile(95)} p99=${percentile(99)} " +
                    "max=${times.last()} epochs=$epochs checksum=$hash active=${times.sum()}"
        )
    } finally {
        for (worker in workers) worker.requestTermination().result
    }
}
