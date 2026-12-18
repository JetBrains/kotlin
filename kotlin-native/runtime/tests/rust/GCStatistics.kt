/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicInt
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.GC
import kotlin.native.runtime.GCInfo
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.cinterop.StableRef

private fun GCInfo.verify(twoPauses: Boolean) {
    check(startTimeNs <= firstPauseRequestTimeNs)
    check(firstPauseRequestTimeNs <= firstPauseStartTimeNs)
    check(firstPauseStartTimeNs <= firstPauseEndTimeNs)
    if (twoPauses) {
        val requested = checkNotNull(secondPauseRequestTimeNs)
        val start = checkNotNull(secondPauseStartTimeNs)
        val end = checkNotNull(secondPauseEndTimeNs)
        check(firstPauseEndTimeNs <= requested && requested <= start && start <= end)
        check(end <= endTimeNs)
    } else {
        check(secondPauseRequestTimeNs == null && secondPauseStartTimeNs == null && secondPauseEndTimeNs == null)
        check(firstPauseEndTimeNs <= endTimeNs)
    }
    postGcCleanupTimeNs?.let { check(it >= endTimeNs) }
    check(rootSet.stableReferences > 0)
    check(rootSet.stackReferences >= 0 && rootSet.threadLocalReferences >= 0 && rootSet.globalReferences >= 0)
    check(memoryUsageBefore.getValue("heap").totalObjectsSizeBytes >= 0)
    check(memoryUsageAfter.getValue("heap").totalObjectsSizeBytes > 0)
    val heap = sweepStatistics.getValue("heap")
    check(heap.keptCount == markedCount && markedCount > 0 && heap.sweptCount >= 0)
    val extra = sweepStatistics.getValue("extra")
    check(extra.keptCount >= 0 && extra.sweptCount >= 0)
}

private class Readers(val twoPauses: Boolean) {
    val ready = AtomicInt(0)
    val stop = AtomicBoolean(false)
}

private fun readSnapshots(readers: Readers): Long {
    var previous = checkNotNull(GC.lastGCInfo)
    val _ = readers.ready.fetchAndAdd(1)
    while (true) {
        // Read once more after observing stop, even if a reader was
        // descheduled throughout the last few collections.
        val last = readers.stop.load()
        val info = checkNotNull(GC.lastGCInfo)
        info.verify(readers.twoPauses)
        check(info.epoch >= previous.epoch)
        if (info.epoch == previous.epoch) {
            // Completion of finalizers can add a timestamp to a published
            // record. The rest of the record must already be immutable.
            check(previous.startTimeNs == info.startTimeNs && previous.endTimeNs == info.endTimeNs)
            check(previous.markedCount == info.markedCount)
            check(previous.postGcCleanupTimeNs == null || previous.postGcCleanupTimeNs == info.postGcCleanupTimeNs)
        } else {
            check(previous.endTimeNs <= info.startTimeNs)
        }
        if (last) return info.epoch
        previous = info
    }
}

private fun checkConcurrentReads(twoPauses: Boolean) {
    val readers = Readers(twoPauses)
    val workers = List(4) { Worker.start() }
    try {
        val futures = workers.map { it.execute(TransferMode.SAFE, { readers }, ::readSnapshots) }
        val start = TimeSource.Monotonic.markNow()
        while (readers.ready.load() < workers.size) {
            check(start.elapsedNow() < 15.seconds)
            Worker.current.park(100)
        }
        val first = checkNotNull(GC.lastGCInfo).epoch
        repeat(64) {
            GC.collect()
            checkNotNull(GC.lastGCInfo).verify(twoPauses)
        }
        readers.stop.store(true)
        futures.forEach { check(it.result > first) }
    } finally {
        readers.stop.store(true)
        workers.map { it.requestTermination() }.forEach { it.result }
    }
}

private fun measureReads() {
    val samples = LongArray(15)
    var checksum = 0L
    repeat(samples.size + 3) { i ->
        val start = TimeSource.Monotonic.markNow()
        repeat(1_000) {
            checksum += checkNotNull(GC.lastGCInfo).markedCount
        }
        if (i >= 3) samples[i - 3] = start.elapsedNow().inWholeNanoseconds / 1_000
    }
    check(checksum > 0)
    samples.sort()
    println("last_gc_info_ns p50=${samples[7]} p95=${samples.last()}")
}

fun main(args: Array<String>) {
    val anchor = StableRef.create(IntArray(1024))
    try {
        val twoPauses = "--stw" !in args
        GC.collect()
        checkNotNull(GC.lastGCInfo).verify(twoPauses)
        checkConcurrentReads(twoPauses)
        GC.collect()
        checkNotNull(GC.lastGCInfo?.postGcCleanupTimeNs)
        if ("--benchmark" in args) measureReads()
        if ("--check-logs" in args) {
            // Force an assist warning from a runnable mutator even when
            // the readers never cross the default allocation threshold.
            GC.autotune = false
            GC.targetHeapBytes = 1L shl 20
            GC.pauseOnTargetHeapOverflow = true
            GC.collect()
            val large = ByteArray(2 shl 20)
            GC.collect()
            check(large.last() == 0.toByte())
        }
    } finally {
        anchor.dispose()
    }
    println("OK")
}
