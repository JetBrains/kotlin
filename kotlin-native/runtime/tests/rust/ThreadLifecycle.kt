/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.native.concurrent.ThreadLocal
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private class Root(val id: Int)

@ThreadLocal
private var root: Root? = null

private fun install(id: Int): WeakReference<Root> {
    check(root == null) { "A new thread inherited an earlier attachment's root" }
    root = Root(id)
    return WeakReference(checkNotNull(root))
}

private class Gate {
    val ready = AtomicInt(0)
    val released = AtomicBoolean(false)
}

private fun runGeneration(base: Int): List<WeakReference<Root>> {
    val workers = List(4) { Worker.start() }
    val gate = Gate()
    try {
        // Finish the producing job before parking. Neither the second job's
        // stack nor its arguments should hold a strong reference to the root.
        val witnesses = workers.mapIndexed { index, worker ->
            worker.execute(TransferMode.SAFE, { base + index }) { install(it) }.result
        }
        val checks = workers.mapIndexed { index, worker ->
            worker.execute(TransferMode.SAFE, { gate to witnesses[index] }) { (gate, witness) ->
                val _ = gate.ready.fetchAndAdd(1)
                while (!gate.released.load()) Worker.current.park(1000)
                val retained = checkNotNull(root)
                check(witness.value === retained)
                retained.id
            }
        }
        val start = TimeSource.Monotonic.markNow()
        while (gate.ready.load() != workers.size) {
            check(start.elapsedNow() < 15.seconds) { "Workers failed to park" }
            Worker.current.park(1000)
        }
        repeat(3) { GC.collect() }
        gate.released.store(true)
        checks.forEachIndexed { index, future -> check(future.result == base + index) }
        return witnesses
    } finally {
        gate.released.store(true)
        workers.forEach { it.requestTermination().result }
    }
}

private fun measureWorkerLifetime() {
    // Include native thread creation, first use of a Kotlin TLS record,
    // a job round trip and termination. A future does not imply pthread_join.
    val times = LongArray(128)
    for (i in -16 until times.size) {
        val start = TimeSource.Monotonic.markNow()
        val worker = Worker.start()
        try {
            val result = worker.execute(TransferMode.SAFE, { i }) {
                check(root == null)
                root = Root(it)
                checkNotNull(root).id
            }.result
            check(result == i)
        } finally {
            worker.requestTermination().result
        }
        if (i >= 0) times[i] = start.elapsedNow().inWholeNanoseconds
    }
    times.sort()
    println("worker_lifetime_ns samples=${times.size} p50=${times[63]} p95=${times[121]}")
}

// Reading a weak reference can temporarily promote its target. In a debug
// build the temporary may stay rooted for the lifetime of the stack frame.
// Return before the next collection so the check cannot keep a worker alive.
private fun allCleared(roots: List<WeakReference<Root>>): Boolean = roots.all { it.value == null }

fun main(args: Array<String>) {
    val main = install(-1)
    repeat(8) { generation ->
        val departed = runGeneration(generation * 4)
        // Do not clear the workers' slots by hand. Thread teardown must
        // release them, and leave the main thread's independent slot alive.
        // A termination future can become ready before pthread destructors finish.
        val start = TimeSource.Monotonic.markNow()
        while (true) {
            GC.collect()
            if (allCleared(departed)) break
            check(start.elapsedNow() < 15.seconds) { "Worker TLS survived termination" }
            Worker.current.park(1000)
        }
        check(root?.id == -1 && main.value === root)
    }
    if ("--benchmark" in args) measureWorkerLifetime()
    println("OK")
}
