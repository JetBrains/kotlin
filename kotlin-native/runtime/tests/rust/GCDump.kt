/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.Debugging
import kotlin.native.runtime.GC
import kotlin.native.runtime.MemoryDumpOptions

private class Gate {
    val ready = AtomicInt(0)
    val released = AtomicBoolean(false)
}

private fun dump(skipArrays: Boolean) {
    // check-dump.sh supplies one inherited descriptor. Every writer must
    // finish and flush its whole dump before another writer can take over.
    check(Debugging.dumpMemory(3L, MemoryDumpOptions(omitPrimitiveArrayPayloads = skipArrays)))
}

private fun runWave(round: Int) {
    val gate = Gate()
    val workers = List(12) { Worker.start(name = "dump-attach-$round-$it") }
    try {
        val futures = workers.mapIndexed { index, worker ->
            worker.execute(TransferMode.SAFE, { gate to index }) { (gate, id) ->
                val roots = Array(24) { ByteArray(80) { id.toByte() } }
                val _ = gate.ready.fetchAndAdd(1)
                while (!gate.released.load()) {}
                when (id) {
                    in 0..5 -> repeat(8) {
                        repeat(32) { GC.schedule() }
                        GC.collect()
                    }
                    6, 7 -> dump(id == 6)
                    else -> repeat(12) { slot ->
                        roots[slot] = ByteArray(64) { id.toByte() }
                        GC.schedule()
                    }
                }
                check(roots.all { it[0].toInt() == id })
            }
        }
        while (gate.ready.load() < workers.size) Worker.current.park(100)
        gate.released.store(true)
        GC.schedule()
        dump(round % 2 == 0)
        futures.forEach { it.result }
    } finally {
        gate.released.store(true)
        val stops = workers.map { it.requestTermination() }
        try {
            // Exercise the same lock while thread registrations disappear.
            dump(true)
        } finally {
            stops.forEach { it.result }
        }
    }
    GC.collect()
}

fun main() {
    repeat(8) { runWave(it) }
    println("OK")
}
