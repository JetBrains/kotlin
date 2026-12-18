/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

import kotlin.native.concurrent.ThreadLocal
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.concurrent.waitWorkerTermination
import kotlin.native.runtime.GC
import kotlin.time.TimeSource.Monotonic

private const val BATCH = 2048
private const val DEPTH = 16
private const val MASK = 255
private class Cell(val value: Int)

@ThreadLocal
private var cursor: Cell? = null

private fun roots(cells: Array<Cell>, first: Int): Int {
    cursor = cells[first and MASK]
    var hash = first
    repeat(BATCH) {
        val value = cursor!!.value
        hash = hash * 31 + value
        cursor = cells[(value + 1) and MASK]
    }
    return hash
}

// Keep a reference from the heap live across each non-tail recursive call.
// Reading values on the way back visits the same sequence as roots().
private fun fold(cells: Array<Cell>, last: Int, depth: Int, hash: Int): Int {
    val cell = cells[last and MASK]
    val previous = if (depth == 1) hash else fold(cells, last - 1, depth - 1, hash)
    return previous * 31 + cell.value
}

private fun frames(cells: Array<Cell>, first: Int): Int {
    var hash = first
    repeat(BATCH / DEPTH) {
        hash = fold(cells, first + (it + 1) * DEPTH - 1, DEPTH, hash)
    }
    return hash
}

private fun allocate(cells: Array<Cell>, first: Int): Int {
    var hash = first
    repeat(BATCH) {
        val cell = Cell((first + it) and MASK)
        cells[it and MASK] = cell
        hash = hash * 31 + cell.value
    }
    return hash
}

private fun startup(first: Int): Int {
    val worker = Worker.start()
    try {
        return worker.execute(TransferMode.SAFE, { first }) {
            check(cursor == null)
            cursor = Cell(it)
            cursor!!.value
        }.result
    } finally {
        worker.requestTermination().result
        waitWorkerTermination(worker)
    }
}

fun main(args: Array<String>) {
    val seed = args[0].toInt()
    val name = args[1]
    val cells = Array(MASK + 1) { Cell(it) }
    val times = LongArray(if (name == "startup") 256 else 1024)
    cursor = cells[0]
    var checksum = seed.toLong()
    var startEpoch = 0L
    for (sample in -(times.size / 8) until times.size) {
        if (sample == 0) startEpoch = GC.lastGCInfo?.epoch ?: 0L
        val first = seed + sample
        val start = Monotonic.markNow()
        val result = when (name) {
            "roots" -> roots(cells, first)
            "frames" -> frames(cells, first)
            "alloc" -> allocate(cells, first)
            "startup" -> startup(first)
            else -> error("Unknown case $name")
        }
        val elapsed = start.elapsedNow().inWholeNanoseconds
        when (name) {
            "roots" -> check(cursor === cells[first and MASK])
            "alloc" -> check(cells.last().value == ((first + BATCH - 1) and MASK))
            "startup" -> check(result == first && cursor === cells[0])
        }
        if (sample < 0) continue
        times[sample] = elapsed
        checksum = checksum * 31 + result
    }
    val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
    times.sort()
    fun percentile(p: Int) = times[(times.size * p - 1) / 100]
    println("$name samples=${times.size} epochs=$epochs checksum=$checksum " +
            "p50=${percentile(50)} p95=${percentile(95)} p99=${percentile(99)} max=${times.last()} active=${times.sum()}")
}
