/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.random.Random

private const val STEPS = 256
private val sizes = intArrayOf(0, 1, 104, 105, 128, 256, 512, 1024, 2024, 2025, 8192, 65537)

private class Buffer(val id: Int, val bytes: ByteArray)

// Only slots keep buffers alive. A witness can check identity after a copy
// or a handoff without becoming another strong root. The model stores IDs,
// and implements overlapping moves with a scalar snapshot of the old range.
private class Trace(val seed: Int) {
    private val random = Random(seed)
    private val width = intArrayOf(1, 31, 127, 128, 129, 257)[seed.mod(6)]
    private val slots = arrayOfNulls<Buffer>(width)
    private val witnesses = arrayOfNulls<WeakReference<Buffer>>(STEPS + 1)
    private val model = IntArray(width)
    private var step = 0

    private fun replace(index: Int) {
        val bytes = ByteArray(sizes[random.nextInt(sizes.size)])
        check(bytes.all { it == 0.toByte() }) { "Dirty allocation at seed=$seed step=$step" }
        bytes.fill(step.toByte())
        val buffer = Buffer(step, bytes)
        witnesses[step] = WeakReference(buffer)
        slots[index] = buffer
        model[index] = step
    }

    private fun move(from: Int, to: Int, count: Int) {
        val snapshot = IntArray(count) { model[from + it] }
        slots.copyInto(slots, to, from, from + count)
        for (i in snapshot.indices) model[to + i] = snapshot[i]
    }

    fun runHalf(): Trace {
        repeat(STEPS / 2) {
            ++step
            val index = random.nextInt(width)
            when (random.nextInt(8)) {
                0 -> {
                    slots[index] = null
                    model[index] = 0
                }
                1 -> move(0, 1, width - 1)
                2 -> move(1, 0, width - 1)
                3 -> {
                    val count = random.nextInt(width + 1)
                    val starts = width - count + 1
                    move(random.nextInt(starts), random.nextInt(starts), count)
                }
                else -> replace(index)
            }
            if (step % 32 == 0) GC.schedule()
            verify()
        }
        return this
    }

    fun verify(): Int {
        var hash = seed
        for (i in slots.indices) {
            val value = slots[i]
            val id = model[i]
            check(if (id == 0) value == null else value != null && value.id == id && witnesses[id]?.value === value) {
                "Wrong reference at seed=$seed step=$step slot=$i expected=$id actual=${value?.id}"
            }
            if (value != null && value.bytes.isNotEmpty()) {
                val offset = (seed xor step xor i).mod(value.bytes.size)
                check(value.bytes[offset] == id.toByte()) { "Wrong payload at seed=$seed step=$step slot=$i" }
            }
            hash = 31 * hash + id
        }
        return hash
    }
}

fun main(args: Array<String>) {
    val first = args.getOrNull(0)?.toIntOrNull() ?: 0
    val pairs = args.getOrNull(1)?.toInt() ?: 12
    require(pairs > 0)
    val workers = List(2) { Worker.start() }
    var digest = 0L
    try {
        repeat(pairs) { pair ->
            val traces = Array(2) { Trace(first + 2 * pair + it) }
            repeat(2) { half ->
                // Give each trace exclusively to a different worker on each
                // pass. Only inspect the returned state after consuming it.
                val jobs = List(2) { i ->
                    workers[i xor half].execute(TransferMode.SAFE, { traces[i] }) { it.runHalf() }
                }
                GC.collect()
                for (i in jobs.indices) traces[i] = jobs[i].result
                GC.collect()
                for (trace in traces) digest = 31 * digest + trace.verify()
            }
        }
    } finally {
        for (worker in workers) worker.requestTermination().result
    }
    println("properties checksum=$digest")
    println("OK")
}
