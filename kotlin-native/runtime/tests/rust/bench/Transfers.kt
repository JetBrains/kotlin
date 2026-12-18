/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.GC
import kotlin.time.TimeSource.Monotonic

private const val BYTES = 64 * 1024
private const val STRIDE = 4096
private const val BUFFERS = 4
private const val WARMUP = 128
private const val SAMPLES = 1024

// Keep 256 KiB per batch, with three rounded slots and one dedicated
// allocation. Neither the payloads nor the strides are all powers of two.
private val mixedSizes = intArrayOf(3 * 1024 + 1, 17 * 1024 + 1, 43 * 1024 - 1, 193 * 1024 - 1)

// Dirty every 4 KiB without spending most of the test generating or copying data.
private fun produce(first: Int, mixed: Boolean) = Array(BUFFERS) { i ->
    val bytes = ByteArray(if (mixed) mixedSizes[i] else BYTES)
    var state = first + i
    for (offset in bytes.indices step STRIDE) {
        state = state * 1664525 + 1013904223
        bytes[offset] = (state ushr 24).toByte()
    }
    bytes[bytes.lastIndex] = (first + i).toByte()
    bytes
}

// The caller owns all retained references, even when a worker produced them.
// Read each batch once, in order, either on eviction or at the end of the run.
private class Cache(seed: Int) {
    private val batches = arrayOfNulls<Array<ByteArray>>(32)
    private var next = 0
    private var hash = seed.toLong()

    private fun consume(batch: Array<ByteArray>) {
        var sum = hash
        for (bytes in batch) {
            for (offset in bytes.indices step STRIDE) {
                sum = sum * 31 + bytes[offset]
                check(bytes[offset + 1] == 0.toByte())
            }
            sum = sum * 31 + bytes.last()
        }
        hash = sum
    }

    fun replace(batch: Array<ByteArray>) {
        batches[next]?.let { consume(it) }
        batches[next] = batch
        next = (next + 1) % batches.size
    }

    fun finish(): Long {
        for (i in batches.indices) consume(checkNotNull(batches[(next + i) % batches.size]))
        return hash
    }
}

fun main(args: Array<String>) {
    val seed = args[0].toInt()
    val name = args[1]
    val idle = name.endsWith("-idle")
    val mixed = name.endsWith("-mixed")
    val cache = Cache(seed)
    val times = LongArray(SAMPLES)
    val worker = when (name) {
        "local", "local-idle", "local-mixed" -> null
        "worker", "worker-idle", "worker-mixed" -> Worker.start()
        else -> error("Unknown case $name")
    }
    try {
        var startEpoch = 0L
        for (i in 0 until WARMUP + SAMPLES) {
            if (idle && i != 0 && i % 16 == 0) Worker.current.park(1_000L)
            if (i == WARMUP) startEpoch = GC.lastGCInfo?.epoch ?: 0L
            val first = seed + i * BUFFERS
            val start = Monotonic.markNow()
            val batch = when {
                worker == null -> produce(first, mixed)
                mixed -> worker.execute(TransferMode.SAFE, { first }) { produce(it, true) }.result
                else -> worker.execute(TransferMode.SAFE, { first }) { produce(it, false) }.result
            }
            cache.replace(batch)
            if (i >= WARMUP) times[i - WARMUP] = start.elapsedNow().inWholeNanoseconds
        }
        val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
        check(epochs > 0) { "No completed automatic GC in $name" }
        times.sort()
        fun percentile(p: Int) = times[(times.size * p - 1) / 100]
        println(
            "$name samples=$SAMPLES p50=${percentile(50)} p95=${percentile(95)} p99=${percentile(99)} " +
                    "max=${times.last()} epochs=$epochs checksum=${cache.finish()} active=${times.sum()}"
        )
    } finally {
        worker?.requestTermination()?.result
    }
}
