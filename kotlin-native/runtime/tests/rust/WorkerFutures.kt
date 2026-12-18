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
import kotlin.native.concurrent.Future
import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.concurrent.waitForMultipleFutures
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private inline fun await(description: String, ready: () -> Boolean) {
    val start = TimeSource.Monotonic.markNow()
    while (!ready()) {
        check(start.elapsedNow() < 15.seconds) { "Timed out waiting for $description" }
        Worker.current.park(500)
    }
}

private fun Future<*>.expectFailure(expectedMessage: String? = null) {
    val failure = runCatching { result }.exceptionOrNull()
    check(failure is IllegalStateException)
    if (expectedMessage != null) check(failure.message == expectedMessage) { failure }
}

private fun Future<Unit>.join() {
    await("worker termination") { state != FutureState.SCHEDULED }
    result
}

private fun groupWait(workers: List<Worker>, rustOnly: Boolean) {
    val releaseFirst = AtomicBoolean(false)
    val releaseSecond = AtomicBoolean(false)
    val first = workers[0].execute<AtomicBoolean, Int?>(TransferMode.SAFE, { releaseFirst }) {
        await("first release") { it.load() }
        42
    }
    val second = workers[1].execute<AtomicBoolean, Int?>(TransferMode.SAFE, { releaseSecond }) {
        await("second release") { it.load() }
        null
    }
    try {
        val group = listOf(second, first, first)
        check(waitForMultipleFutures(group, 0).isEmpty())
        check(waitForMultipleFutures(group, 2).isEmpty())
        check(group.all { it.state == FutureState.SCHEDULED })

        // executeAfter has no future of its own. Finishing one waiter cannot
        // signal the other and hide a missed broadcast from the producer.
        val started = AtomicInt(0)
        val woke = AtomicInt(0)
        for (worker in workers.drop(2)) {
            worker.executeAfter {
                val _ = started.fetchAndAdd(1)
                await("first result") {
                    val ready = waitForMultipleFutures(group, 30_000)
                    check(ready.isEmpty() || ready == setOf(first))
                    ready.isNotEmpty()
                }
                val _ = woke.fetchAndAdd(1)
            }
        }
        await("both waiters") { started.load() == 2 }
        GC.collect()
        releaseFirst.store(true)
        await("completion broadcast") { woke.load() == 2 }
        check(second.state == FutureState.SCHEDULED)

        val failed = workers[0].execute<String, Int?>(TransferMode.SAFE, { "expected" }) { error(it) }
        releaseSecond.store(true)
        await("remaining jobs") { failed.state == FutureState.THROWN && second.state == FutureState.COMPUTED }
        check(waitForMultipleFutures(group + failed, 0) == setOf(first, second))
        failed.expectFailure()
        if (rustOnly) check(failed.state == FutureState.INVALID)
        check(first.result == 42)
        check(first.state == FutureState.INVALID)
        first.expectFailure()
        check(waitForMultipleFutures(group, 0) == setOf(second))
        check(second.result == null)
        check(second.state == FutureState.INVALID)
    } finally {
        releaseFirst.store(true)
        releaseSecond.store(true)
    }
}

private class Payload(val id: Int) {
    val data = IntArray(512) { id xor it }
}

private fun resultsAcrossGc(workers: List<Worker>): List<WeakReference<Payload>> {
    val release = AtomicBoolean(false)
    for (worker in workers) {
        worker.executeAfter { await("start of batch") { release.load() } }
    }
    val futures = List(256) { id ->
        workers[id % workers.size].execute(TransferMode.SAFE, { id }) { Payload(it) }
    }
    val pending = futures.toMutableSet()
    check(pending.size == futures.size)
    check(pending.all { it.state == FutureState.SCHEDULED })
    val start = TimeSource.Monotonic.markNow()
    release.store(true)
    while (pending.isNotEmpty()) {
        check(start.elapsedNow() < 15.seconds) { "Missing ${pending.size} completions" }
        val ready = waitForMultipleFutures(pending, 10)
        for (future in ready) {
            check(future.state == FutureState.COMPUTED)
            check(pending.remove(future))
        }
    }

    // No consumer has taken a strong reference yet. Advance every producer
    // past its last result so only the future table keeps the payloads alive.
    for (worker in workers) worker.execute(TransferMode.SAFE, { Unit }) { Unit }.result
    repeat(3) { GC.collect() }
    return futures.mapIndexed { id, future ->
        future.consume { payload ->
            check(future.state == FutureState.INVALID)
            check(payload.id == id)
            check(payload.data.indices.all { payload.data[it] == (id xor it) })
            WeakReference(payload)
        }
    }
}

// Exit the frame that promoted a weak reference before the next collection.
private fun allCleared(refs: List<WeakReference<Payload>>) = refs.all { it.value == null }

private fun raceConsumers(workers: List<Worker>) {
    val release = AtomicBoolean(false)
    val started = AtomicInt(0)
    val future = workers[0].execute(TransferMode.SAFE, { release }) {
        await("consumer race") { it.load() }
        42
    }
    val consumers = workers.drop(2).map { worker ->
        worker.execute(TransferMode.SAFE, { started to future }) { (started, future) ->
            val _ = started.fetchAndAdd(1)
            try {
                future.result
            } catch (_: IllegalStateException) {
                -1
            }
        }
    }
    try {
        await("two consumers") { started.load() == 2 }
        GC.collect()
    } finally {
        release.store(true)
    }
    await("both results") { consumers.all { it.state == FutureState.COMPUTED } }
    check(consumers.map { it.result }.sorted() == listOf(-1, 42))
    check(future.state == FutureState.INVALID)
}

private fun cancellation(observer: Worker, rustOnly: Boolean) {
    val worker = Worker.start()
    val running = AtomicBoolean(false)
    val release = AtomicBoolean(false)
    worker.executeAfter {
        running.store(true)
        await("shutdown") { release.load() }
    }
    await("active job") { running.load() }
    val queued = worker.execute(TransferMode.SAFE, { 42 }) { it }
    val stop = worker.requestTermination(processScheduledJobs = false)
    val started = AtomicBoolean(false)
    val consumer = if (rustOnly) observer.execute(TransferMode.SAFE, { started to queued }) { (started, future) ->
        started.store(true)
        future.expectFailure("Future is cancelled")
    } else null
    try {
        if (rustOnly) await("pending consumer") { started.load() }
    } finally {
        release.store(true)
        stop.join()
    }
    // A termination future can become ready before teardown drains the queue.
    if (consumer == null) {
        await("cancellation") { queued.state == FutureState.CANCELLED }
        queued.expectFailure("Future is cancelled")
    } else {
        await("cancelled consumer") { consumer.state == FutureState.COMPUTED }
        consumer.result
    }
    check(queued.state == FutureState.INVALID)
}

fun main(args: Array<String>) {
    val rustOnly = "--rust-only" in args
    val workers = List(4) { Worker.start(errorReporting = it != 0) }
    try {
        groupWait(workers, rustOnly)
        cancellation(workers[1], rustOnly)
        if (rustOnly) repeat(16) { raceConsumers(workers) }
        val refs = resultsAcrossGc(workers)
        await("consumed results to be reclaimed") {
            GC.collect()
            allCleared(refs)
        }
    } finally {
        workers.forEach { it.requestTermination().join() }
    }
    println("OK")
}
