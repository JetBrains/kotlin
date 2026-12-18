/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

import kotlin.native.runtime.GC
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.interpretObjCPointer
import kotlinx.cinterop.interpretObjCPointerOrNull
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.rawValue
import probe.countOnMain
import probe.countOnWorker
import probe.createProbe
import probe.pumpMainLoop
import probe.releaseProbe

private class Payload(val id: Int)

private fun checkConversions() {
    check(interpretObjCPointerOrNull<Any>(null.objcPtr()) == null)
    repeat(8) { id ->
        autoreleasepool {
            // Exercise the initial class lookup, cached converter and
            // associated wrapper paths across a collection.
            val payload = Payload(id)
            val wrapper = payload.objcPtr()
            GC.collect()
            check(payload.objcPtr() == wrapper)
            check(interpretObjCPointer<Payload>(wrapper) === payload)
            val text = "Kotlin $id"
            check(interpretObjCPointer<String>(text.objcPtr()) == text)
        }
    }
}

private fun createObjects(count: Int) {
    repeat(count) {
        val probe = checkNotNull(createProbe())
        // Leave the Kotlin wrapper as the only owner of the NSObject.
        val owner = interpretObjCPointer<Any>(probe.rawValue)
        releaseProbe(probe)
        check(owner.objcPtr() == probe.rawValue)
    }
}

private fun checkCounts(main: Int, worker: Int) {
    check(countOnMain() == main && countOnWorker() == worker) {
        "Expected main=$main worker=$worker, got main=${countOnMain()} worker=${countOnWorker()}"
    }
}

fun main(args: Array<String>) {
    // Before the main loop starts, even objects created on main need a
    // working fallback. A synchronous collection must complete here.
    check(!GC.MainThreadFinalizerProcessor.available)
    checkConversions()
    repeat(2) { batch ->
        createObjects(16)
        repeat(4) { GC.collect() }
        checkCounts(main = 0, worker = (batch + 1) * 16)
    }

    if ("--worker-only" in args) {
        repeat(8) { pumpMainLoop() }
        check(!GC.MainThreadFinalizerProcessor.available)
        createObjects(64)
        repeat(4) { GC.collect() }
        checkCounts(main = 0, worker = 96)
        println("OK")
        return
    }

    val start = TimeSource.Monotonic.markNow()
    while (!GC.MainThreadFinalizerProcessor.available) {
        check(start.elapsedNow() < 15.seconds) { "Main finalizer source did not attach" }
        pumpMainLoop()
    }
    GC.MainThreadFinalizerProcessor.maxTimeInTask = Duration.ZERO
    GC.MainThreadFinalizerProcessor.minTimeBetweenTasks = 100.microseconds
    GC.MainThreadFinalizerProcessor.batchSize = 3uL
    check(GC.MainThreadFinalizerProcessor.maxTimeInTask == Duration.ZERO)
    check(GC.MainThreadFinalizerProcessor.minTimeBetweenTasks == 100.microseconds)
    check(GC.MainThreadFinalizerProcessor.batchSize == 3uL)

    // Main-thread work can accumulate across epochs without blocking GC.
    repeat(32) {
        createObjects(64)
        GC.collect()
    }
    repeat(4) { GC.collect() }
    checkCounts(main = 0, worker = 32)

    while (countOnMain() < 2048) {
        check(start.elapsedNow() < 15.seconds) { "Main queue stalled at ${countOnMain()} releases" }
        val before = countOnMain()
        pumpMainLoop()
        // A zero time budget still allows one batch per source callback.
        check(countOnMain() - before <= 3)
    }
    GC.collect()
    checkCounts(main = 2048, worker = 32)
    println("OK")
}
