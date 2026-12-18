/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.ExperimentalStdlibApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.native.runtime.GC
import kotlin.time.TimeSource

private const val MIB = 1024 * 1024
private const val BATCH = MIB / 4
private const val MEASURED_MIB = 512

// Every sixteenth array enters the long-lived ring. Keep the others
// reachable briefly, including across page refills and GC safepoints.
private class Cache(private val bytes: Int, retainedMiB: Int, seed: Int) {
    private val retained = Array(retainedMiB * MIB / bytes) { i -> ByteArray(bytes).also { it[0] = i.toByte() } }
    private val scratch = Array(32) { ByteArray(bytes) }
    private var cursor = 0
    private var serial = seed
    private var hash = 1L

    fun replaceBatch() {
        var next = cursor
        var sum = hash
        var id = serial
        val stop = id + BATCH / bytes
        val last = bytes - 1
        while (id < stop) {
            val item = ByteArray(bytes)
            item[0] = id.toByte()
            item[last] = (id ushr 11).toByte()
            val old: ByteArray
            if (id and 15 == 0) {
                old = retained[next]
                retained[next] = item
                if (++next == retained.size) next = 0
            } else {
                val slot = id and 31
                old = scratch[slot]
                scratch[slot] = item
            }
            sum = sum * 31 + old[0] * 19 + old[last]
            ++id
        }
        cursor = next
        serial = id
        hash = sum
    }

    fun checksum(): Long {
        var sum = hash
        for (ring in arrayOf(retained, scratch)) {
            for (item in ring) sum = sum * 31 + item[0] * 19 + item.last()
        }
        return sum
    }
}

fun main(args: Array<String>) {
    val bytes = args[1].toInt()
    require(bytes == 128 || bytes == 512 || bytes == 8192)
    val retainedMiB = args.getOrNull(2)?.toInt() ?: 16
    require(retainedMiB == 1 || retainedMiB == 6 || retainedMiB == 16)
    val cache = Cache(bytes, retainedMiB, args[0].toInt())
    val times = LongArray(MEASURED_MIB * MIB / BATCH)
    repeat(64 * MIB / BATCH) { cache.replaceBatch() }
    val startEpoch = GC.lastGCInfo?.epoch ?: 0L
    val begin = TimeSource.Monotonic.markNow()
    for (i in times.indices) {
        val start = TimeSource.Monotonic.markNow()
        cache.replaceBatch()
        times[i] = start.elapsedNow().inWholeNanoseconds
    }
    val elapsed = begin.elapsedNow().inWholeNanoseconds
    val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
    check(epochs > 0) { "No completed automatic GC during stress" }
    times.sort()
    fun quantile(perMille: Int) = times[(times.size * perMille - 1) / 1000]
    println(
        "stress samples=${times.size} p50=${quantile(500)} p95=${quantile(950)} p99=${quantile(990)} " +
                "p999=${quantile(999)} max=${times.last()} epochs=$epochs checksum=${cache.checksum()} " +
                "mibps=${MEASURED_MIB * 1_000_000_000L / elapsed} retained=$retainedMiB"
    )
}
