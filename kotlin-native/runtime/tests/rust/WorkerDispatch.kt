/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val TIMEOUT_US = 15_000_000L

private inline fun await(description: String, ready: () -> Boolean) {
    val start = TimeSource.Monotonic.markNow()
    while (!ready()) {
        check(start.elapsedNow() < 15.seconds) { "Timed out waiting for $description" }
        Worker.current.park(500)
    }
}

private fun nestedDispatch() {
    val owner = Worker.current
    val trace = mutableListOf<String>()
    owner.executeAfter(1) {
        trace.add("timer")
        val nested = owner.execute(TransferMode.SAFE, { owner to trace }) { (expected, trace) ->
            val current = Worker.current
            check(current == expected)
            trace.add("regular")
            current.executeAfter {
                GC.collect()
                trace.add("immediate")
            }
            check(current.processQueue())
            trace.size
        }
        check(owner.park(0, process = false))
        check(nested.state == FutureState.SCHEDULED)
        check(owner.park(0, process = true))
        check(nested.state == FutureState.COMPUTED && nested.result == 3)
        trace.add("resumed")
    }

    // Only park promotes timers. Observing a ready job must leave it queued.
    GC.collect()
    check(!owner.processQueue())
    check(owner.park(TIMEOUT_US, process = false))
    check(trace.isEmpty())
    GC.collect()
    check(owner.processQueue())
    check(trace == listOf("timer", "regular", "immediate", "resumed"))
    check(!owner.park(0, process = true))
    check(!owner.processQueue())
}

private class Handoff(val owner: Worker) {
    val waiting = AtomicBoolean(false)
    val ran = AtomicBoolean(false)
    val stopping = AtomicBoolean(false)
    val timerFired = AtomicBoolean(false)
}

// The queue is the only strong root for this capture after we return.
private fun pendingTimer(handoff: Handoff): WeakReference<IntArray> {
    val capture = IntArray(512) { it }
    handoff.owner.executeAfter(3_600_000_000L) {
        handoff.timerFired.store(capture.last() == 511)
    }
    return WeakReference(capture)
}

private fun live(ref: WeakReference<IntArray>) = ref.value != null

private fun blockingHandoff() {
    val worker = Worker.start(errorReporting = false)
    val handoff = Handoff(worker)
    val timer = pendingTimer(handoff)
    val outer = worker.execute(TransferMode.SAFE, { handoff }) { state ->
        val current = Worker.current
        check(current == state.owner)
        val local = IntArray(512) { it }
        state.waiting.store(true)
        check(current.park(TIMEOUT_US, process = true))
        check(state.ran.load())
        state.stopping.store(true)
        // A nested stop removes this worker but the outer job must still
        // finish and publish its result before the thread tears down.
        check(!current.park(TIMEOUT_US, process = true))
        check(runCatching { current.executeAfter {} }.exceptionOrNull() is IllegalStateException)
        GC.collect()
        local.sum()
    }
    try {
        await("outer job") { handoff.waiting.load() }
        check(runCatching { worker.processQueue() }.exceptionOrNull() is IllegalStateException)
        check(runCatching { worker.park(0, process = true) }.exceptionOrNull() is IllegalStateException)
        GC.collect()
        check(live(timer))
        val failed = worker.execute(TransferMode.SAFE, { handoff }) { state ->
            check(Worker.current == state.owner)
            GC.collect()
            state.ran.store(true)
            error("nested failure")
        }
        await("nested failure") { failed.state == FutureState.THROWN }
        check(runCatching { failed.result }.exceptionOrNull() is IllegalStateException)
        await("second park") { handoff.stopping.load() }
    } finally {
        val stop = worker.requestTermination(processScheduledJobs = false)
        await("nested termination") { stop.state != FutureState.SCHEDULED }
        stop.result
    }
    await("outer result") { outer.state != FutureState.SCHEDULED }
    check(outer.result == (0..511).sum())
    await("cancelled timer release") {
        GC.collect()
        !live(timer)
    }
    check(!handoff.timerFired.load())
}

private class Clients(val receiver: Worker) {
    val started = AtomicInt(0)
    val timers = AtomicInt(0)
}

private class Reply(val id: Int) {
    val data = IntArray(128) { id xor it }
}

// More simultaneous callers than future tables. Exercise a mixture of
// direct delivery, queue growth and fallback waits while collections run.
private const val SENDERS = 20
private const val CALLS = 1024
private const val TIMER_INTERVAL = 64

private fun sharedWorker() {
    val clients = Clients(Worker.start())
    val senders = List(SENDERS) { Worker.start() }
    val calls = senders.mapIndexed { index, sender ->
        sender.execute(TransferMode.SAFE, { clients to index }) { (group, senderId) ->
            val _ = group.started.fetchAndAdd(1)
            await("all senders") { group.started.load() == SENDERS }
            var sum = 0L
            repeat(CALLS) { n ->
                if (n % TIMER_INTERVAL == 0) group.receiver.executeAfter(1) {
                    val _ = group.timers.fetchAndAdd(1)
                }
                val id = senderId * CALLS + n
                val reply = group.receiver.execute(TransferMode.SAFE, { id }) { Reply(it) }.result
                check(reply.id == id && reply.data[17] == (id xor 17))
                sum += reply.id
            }
            sum
        }
    }
    try {
        await("senders to start") { clients.started.load() == senders.size }
        repeat(24) { GC.collect() }
        val count = senders.size.toLong() * CALLS
        check(calls.sumOf { it.result } == count * (count - 1) / 2)
    } finally {
        senders.forEach { it.requestTermination().result }
        clients.receiver.requestTermination().result
    }
    check(clients.timers.load() == senders.size * (CALLS / TIMER_INTERVAL))
}

fun main() {
    nestedDispatch()
    blockingHandoff()
    sharedWorker()
    println("OK")
}
