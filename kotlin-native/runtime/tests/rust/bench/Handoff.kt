/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

import kotlin.math.abs
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.GC
import kotlin.random.Random
import kotlin.time.TimeSource.Monotonic

private const val JOBS = 4096
private const val WARMUP = 512
private const val MASK = 0x5a5a5a5a

// One request at a time. Submission publishes the input to the worker and
// reading the future publishes the two worker timestamps back to the caller.
private class Probe {
    var input = 0
    var entered = Monotonic.markNow()
    var leaving = entered
    val dispatch = LongArray(JOBS)
    val returning = LongArray(JOBS)
}

// Score horizontal contrast in a 32 x 32 RGB preview. Ignore row boundaries.
private fun contrast(pixels: IntArray): Int {
    var score = 0
    var previous = 0
    for (i in pixels.indices) {
        val rgb = pixels[i]
        val gray = (77 * (rgb ushr 16 and 255) + 150 * (rgb ushr 8 and 255) + 29 * (rgb and 255)) ushr 8
        if (i % 32 != 0) score += abs(gray - previous)
        previous = gray
    }
    return score
}

private class Previews(seed: Int) {
    private val random = Random(seed)
    private val images = Array(128) { IntArray(32 * 32) { random.nextInt() } }
    val expected = IntArray(images.size) { contrast(images[it]) }

    fun burst(worker: Worker, first: Int, results: IntArray) {
        val batch = Array(results.size) { i ->
            val image = images[(first + i).mod(images.size)]
            worker.execute(TransferMode.SAFE, { image }) { contrast(it) }
        }
        for (i in batch.indices) results[i] = batch[i].result
    }
}

private fun stats(times: LongArray, prefix: String = ""): String {
    times.sort()
    fun percentile(p: Int) = times[(times.size * p - 1) / 100]
    return "${prefix}p50=${percentile(50)} ${prefix}p95=${percentile(95)} ${prefix}p99=${percentile(99)} " +
            "${prefix}max=${times.last()} ${prefix}active=${times.sum()}"
}

fun main(args: Array<String>) {
    val seed = args[0].toInt()
    val name = args[1]
    require(name == "inline" || name == "split" || name == "burst")
    val probe = if (name == "split") Probe() else null
    val previews = if (name == "burst") Previews(seed) else null
    val width = if (previews != null) 8 else 1
    val times = LongArray(JOBS / width)
    val results = IntArray(width)
    val worker = if (name == "inline") Worker.current else Worker.start()
    try {
        var hash = seed.toLong()
        var startEpoch = 0L
        for (sample in -(WARMUP / width) until times.size) {
            if (sample == 0) startEpoch = GC.lastGCInfo?.epoch ?: 0L
            val first = seed + sample * width
            if (probe != null) probe.input = first
            val begin = Monotonic.markNow()
            when {
                previews != null -> previews.burst(worker, first, results)
                probe != null -> {
                    results[0] = worker.execute(TransferMode.SAFE, { probe }) { request ->
                        request.entered = Monotonic.markNow()
                        val value = request.input xor MASK
                        request.leaving = Monotonic.markNow()
                        value
                    }.result
                }
                else -> {
                    val future = worker.execute(TransferMode.SAFE, { first }) { it xor MASK }
                    check(worker.processQueue())
                    results[0] = future.result
                }
            }
            val end = Monotonic.markNow()
            for (i in results.indices) {
                val expected = if (previews == null) (first + i) xor MASK
                else previews.expected[(first + i).mod(previews.expected.size)]
                check(results[i] == expected)
                if (sample >= 0) hash = hash * 31 + results[i]
            }
            if (sample < 0) continue
            times[sample] = (end - begin).inWholeNanoseconds
            if (probe != null) {
                check(begin <= probe.entered && probe.entered <= probe.leaving && probe.leaving <= end)
                probe.dispatch[sample] = (probe.entered - begin).inWholeNanoseconds
                probe.returning[sample] = (end - probe.leaving).inWholeNanoseconds
            }
        }
        val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
        val phases = if (probe == null) "" else
            " ${stats(probe.dispatch, "dispatch_")} ${stats(probe.returning, "return_")}"
        println("$name samples=${times.size} epochs=$epochs checksum=$hash ${stats(times)}$phases")
    } finally {
        if (name != "inline") worker.requestTermination().result
    }
}
