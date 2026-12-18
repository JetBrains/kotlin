/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

import kotlin.native.NoInline
import kotlin.native.concurrent.ThreadLocal
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private class ThreadRoot(val owner: Int) {
    var passes = 0
}

@ThreadLocal
private val root = ThreadRoot(Worker.current.id)

// Collect between initializing two TLS slots, before the second takes a
// reference to the first. Each new worker must already be registered here.
@ThreadLocal
private val initialized = observeRoot()

@NoInline
private fun observeRoot(): WeakReference<ThreadRoot> {
    GC.collect()
    check(root.owner == Worker.current.id)
    return WeakReference(root)
}

private const val DEPTH = 16
private class Escape : Exception()

private class Trace(val thread: WeakReference<ThreadRoot>) {
    val frames = mutableListOf<WeakReference<IntArray>>()
    var checked = 0
}

@NoInline
private fun descend(depth: Int, fail: Boolean, trace: Trace): Int {
    // Each frame is the only strong root for its own array. All frames
    // are live at the leaf, then half have left at the second collection.
    val local = IntArray(64) { it + depth }
    val witness = WeakReference(local)
    trace.frames.add(witness)
    try {
        if (depth == 0) {
            GC.collect()
            if (fail) throw Escape()
            return local.last()
        }
        return descend(depth - 1, fail, trace) + local.last()
    } finally {
        if (depth == DEPTH / 2) GC.collect()
        check(witness.value === local && local.last() == 63 + depth)
        check(trace.checked == depth)
        trace.checked++
    }
}

private fun runPass(pass: Int): Trace {
    check(initialized.value === root && root.owner == Worker.current.id)
    check(root.passes == pass)
    root.passes++
    val trace = Trace(initialized)
    if (pass == 0) {
        check(runCatching { descend(DEPTH - 1, true, trace) }.exceptionOrNull() is Escape)
    } else {
        check(descend(DEPTH - 1, false, trace) == (0 until DEPTH).sumOf { 63 + it })
    }
    check(trace.checked == DEPTH)
    return trace
}

// A weak read can promote its referent until the current frame exits.
@NoInline
private fun released(traces: List<Trace>, exited: Boolean): Boolean = traces.all { trace ->
    if (exited) trace.thread.value == null else trace.frames.all { it.value == null }
}

private fun awaitRelease(traces: List<Trace>, exited: Boolean) {
    val start = TimeSource.Monotonic.markNow()
    do {
        GC.collect()
        if (released(traces, exited)) return
        check(start.elapsedNow() < 15.seconds) { if (exited) "Leaked worker TLS" else "Leaked stack root" }
        Worker.current.park(1000)
    } while (true)
}

@NoInline
private fun checkOwners(workers: List<Worker>, traces: List<Trace>) {
    for ((index, worker) in workers.withIndex()) {
        val retained = checkNotNull(traces[index].thread.value)
        check(retained.owner == worker.id && retained !== root)
    }
}

private fun generation(): List<Trace> {
    val workers = List(3) { Worker.start() }
    try {
        // Unwind first, then reuse the same threads for ordinary returns.
        // Old frames must disappear while the same TLS roots remain live.
        var previous = emptyList<Trace>()
        for (pass in 0..1) {
            val jobs = workers.map { it.execute(TransferMode.SAFE, { pass }) { runPass(it) } }
            val traces = jobs.map { it.result }
            awaitRelease(traces, exited = false)
            checkOwners(workers, traces)
            for (i in previous.indices) check(previous[i].thread === traces[i].thread)
            previous = traces
        }
        return previous
    } finally {
        workers.forEach { it.requestTermination().result }
    }
}

fun main() {
    check(initialized.value === root)
    repeat(2) {
        awaitRelease(generation(), exited = true)
        check(initialized.value === root && root.passes == 0)
    }
    println("OK")
}
