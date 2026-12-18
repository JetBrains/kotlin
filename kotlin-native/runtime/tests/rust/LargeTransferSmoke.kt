/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

import kotlin.native.NoInline
import kotlin.native.concurrent.Future
import kotlin.native.concurrent.ThreadLocal
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private class Tile(val id: Int, val pixels: ByteArray)
private typealias Batch = List<Array<Tile?>>

@ThreadLocal
private val lifetime = Any()

// The 64-bit Rust heap adds an 8-byte GC link and a 16-byte array header.
// Cover the adjacent aligned sizes at the small-object, reporting and page
// boundaries, as well as common power-of-two payloads and an odd-sized tail.
private val sizes = buildList {
    for (kib in intArrayOf(2, 4, 8, 16, 32, 64)) {
        val payload = kib * 1024 - 24
        add(payload - 8)
        add(payload)
        add(payload + 8)
        add(kib * 1024)
    }
    add(64 * 1024 + 1)
    add(256 * 1024 + 1)
}

private fun pattern(id: Int) = (id % 127 + 1).toByte()

private fun produce(seed: Int): Batch = sizes.mapIndexed { index, size ->
    val id = seed + index
    val pixels = ByteArray(size)
    val slots = arrayOfNulls<Tile>(size / 8)
    // Dirty every byte and reference slot. Later generations allocate the
    // same shapes on fresh workers after the previous objects were swept.
    check(pixels.all { it == 0.toByte() }) { "Dirty byte buffer of size $size" }
    check(slots.all { it == null }) { "Dirty reference array of size ${slots.size}" }
    pixels.fill(pattern(id))
    slots.fill(Tile(id, pixels))
    slots[slots.lastIndex] = Tile(-id, pixels)
    slots
}

@NoInline
private fun cleared(refs: List<WeakReference<Any>>) = refs.all { it.value == null }

private fun awaitRelease(refs: List<WeakReference<Any>>) {
    val start = TimeSource.Monotonic.markNow()
    do {
        GC.collect()
        if (cleared(refs)) return
        check(start.elapsedNow() < 15.seconds) { "A retired worker or transferred object is still rooted" }
        Worker.current.park(1000)
    } while (true)
}

private fun fromDepartedWorker(seed: Int): Future<Batch> {
    val worker = Worker.start()
    val pending: Future<Batch>
    val marker: WeakReference<Any>
    try {
        pending = worker.execute(TransferMode.SAFE, { seed }) { produce(it) }
        marker = worker.execute(TransferMode.SAFE, {}) { WeakReference(lifetime) }.result
    } finally {
        worker.requestTermination().result
    }
    // A completed termination future can precede worker TLS teardown.
    // Keep the entire batch reachable only through its unconsumed future.
    awaitRelease(listOf(marker))
    return pending
}

// Rotate an 8 KiB buffer pool under the default adaptive scheduler. The
// transfer must survive an automatically triggered epoch before consumption.
private fun churn() {
    val before = checkNotNull(GC.lastGCInfo).epoch
    val ring = arrayOfNulls<ByteArray>(64)
    repeat(2048) { i ->
        val slot = i % ring.size
        ring[slot]?.let { check(it.last() == pattern(i - ring.size)) }
        val fresh = ByteArray(8192)
        check(fresh.first() == 0.toByte() && fresh.last() == 0.toByte())
        fresh.fill(pattern(i))
        ring[slot] = fresh
    }
    check(checkNotNull(GC.lastGCInfo).epoch > before) { "Allocation pressure did not trigger a collection" }
}

private fun consume(batch: Batch, seed: Int): List<WeakReference<Any>> {
    check(batch.size == sizes.size)
    for ((index, slots) in batch.withIndex()) {
        val first = checkNotNull(slots.first())
        check(first.id == seed + index && slots.size == sizes[index] / 8)
        slots[slots.size / 2] = Tile(first.id + 1000, first.pixels)
    }
    // The middle and last objects are reachable only through the array.
    GC.collect()
    val witnesses = mutableListOf<WeakReference<Any>>()
    for ((index, slots) in batch.withIndex()) {
        val id = seed + index
        val first = checkNotNull(slots.first())
        val pixels = first.pixels
        check(pixels.size == sizes[index] && pixels.all { it == pattern(id) })
        for (i in slots.indices) {
            val tile = checkNotNull(slots[i])
            when (i) {
                slots.lastIndex -> check(tile.id == -id && tile.pixels === pixels)
                slots.size / 2 -> check(tile.id == id + 1000 && tile.pixels === pixels)
                else -> check(tile === first)
            }
        }
        witnesses.add(WeakReference(slots))
        witnesses.add(WeakReference(pixels))
        witnesses.add(WeakReference(checkNotNull(slots.last())))
    }
    return witnesses
}

private fun transfer(seed: Int): List<WeakReference<Any>> {
    val pending = fromDepartedWorker(seed)
    churn()
    val receiver = Worker.start()
    try {
        return receiver.execute(TransferMode.SAFE, { pending.result to seed }) { (batch, seed) ->
            consume(batch, seed)
        }.result
    } finally {
        receiver.requestTermination().result
    }
}

// Failed submissions must release both the producer's retained argument
// and the delayed closure, even though no worker can consume either one.
@NoInline
private fun rejectedTransfers(): List<WeakReference<Any>> {
    val stopped = Worker.start()
    stopped.requestTermination().result
    val argument = ByteArray(64 * 1024)
    val capture = ByteArray(64 * 1024 + 1)
    val regular = runCatching { stopped.execute(TransferMode.SAFE, { argument }) { it.size } }
    val delayed = runCatching { stopped.executeAfter(1) { capture[0] = 1 } }
    check(regular.exceptionOrNull() is IllegalStateException)
    check(delayed.exceptionOrNull() is IllegalStateException)
    check(runCatching { stopped.requestTermination() }.exceptionOrNull() is IllegalStateException)
    return listOf(WeakReference(argument), WeakReference(capture))
}

fun main() {
    awaitRelease(rejectedTransfers())
    repeat(3) { awaitRelease(transfer(1 + it * sizes.size)) }
    println("OK")
}
