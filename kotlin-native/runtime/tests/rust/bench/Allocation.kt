/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.ExperimentalStdlibApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.native.runtime.GC
import kotlin.time.TimeSource.Monotonic

private const val SLOTS = 4096
private const val LABELS = "build review publish archive refresh import export delivery release"
private val sizes = intArrayOf(11, 33, 57, 96, 113, 160, 511, 1023)
// Payload plus 24 bytes of header and GC metadata fills a previous size class.
private val fullBins = intArrayOf(
    136, 168, 200, 232, 296, 360, 424, 488,
    616, 744, 872, 1000, 1256, 1512, 1768, 2024,
)

private class Cell(val key: Int, val previous: Cell?)
private class Record(val label: String, val data: ByteArray)

// Publish every update in the ring. Read it after a full turn, then
// drain the final turn in order. This includes reference stores and GC.
private inline fun <reified T : Any> churn(
    seed: Int,
    count: Int,
    make: (Int, Int, T?) -> T,
    read: (T) -> Int,
): Int {
    check(count >= SLOTS && count % SLOTS == 0)
    val live = arrayOfNulls<T>(SLOTS)
    var state = seed
    var digest = 0
    for (i in 0 until count) {
        state = state * 1664525 + 1013904223
        val slot = i % SLOTS
        val old = live[slot]
        live[slot] = make(state, i, old)
        if (old != null) digest = 31 * digest + read(old)
    }
    for (item in live) digest = 31 * digest + read(checkNotNull(item))
    return digest
}

private fun buffer(key: Int, size: Int) = ByteArray(size).also {
    it[0] = (key ushr 24).toByte()
    it[it.lastIndex] = (key ushr 16).toByte()
}

private fun inspect(bytes: ByteArray): Int {
    check(bytes[bytes.size / 2] == 0.toByte())
    return bytes.size * 65536 + bytes[0] * 256 + bytes.last()
}

private fun exercise(case: String, seed: Int, count: Int): Int = when (case) {
    // Every other turn links a new cell to the previous version. The
    // intervening turn drops the link, keeping history one revision deep.
    "cells" -> churn<Cell>(seed, count, { key, i, old ->
        Cell(key, if (i and SLOTS != 0) old else null)
    }) { it.key xor (it.previous?.key ?: 0) }
    "mixed" -> churn<Record>(seed, count, { key, _, _ ->
        val start = (key ushr 8) and 31
        val label = LABELS.substring(start, start + 3 + ((key ushr 4) and 15))
        Record(label, buffer(key, sizes[key ushr 29]))
    }) { it.label.hashCode() xor inspect(it.data) }
    "bins" -> churn<ByteArray>(seed, count, { key, _, _ ->
        buffer(key, fullBins[key ushr 28])
    }, ::inspect)
    else -> {
        val size = case.removePrefix("bytes").toInt()
        churn<ByteArray>(seed, count, { key, _, _ -> buffer(key, size) }, ::inspect)
    }
}

fun main(args: Array<String>) {
    val case = args[0]
    val seed = args[1].toInt()
    val count = args[2].toInt()
    val warmup = exercise(case, seed.inv(), count / 16)
    val before = GC.lastGCInfo?.epoch ?: 0L
    val start = Monotonic.markNow()
    val digest = exercise(case, seed, count)
    val elapsed = start.elapsedNow().inWholeNanoseconds
    val epochs = (GC.lastGCInfo?.epoch ?: 0L) - before
    check(epochs > 0) { "No completed automatic GC in $case" }
    println("$case $seed $count $warmup $digest $epochs $elapsed")
}
