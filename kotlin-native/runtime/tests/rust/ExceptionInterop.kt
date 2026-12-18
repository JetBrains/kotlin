/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */


@file:OptIn(
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

import kotlin.native.concurrent.FutureState
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.processUnhandledException
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.native.setUnhandledExceptionHook
import kotlin.time.TimeSource
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef

private class Failure(val id: Int) : Exception()

private fun rethrow(failure: Failure): Nothing {
    try {
        throw failure
    } catch (caught: Failure) {
        GC.collect()
        throw caught
    }
}

// Create the only strong root on a worker and use it after the worker exits.
// Keep dereferences out of the frame that verifies eventual reclamation.
private fun crossThreadRoot(): WeakReference<Failure> {
    val worker = Worker.start()
    val (pointer, weak) = try {
        worker.execute(TransferMode.SAFE, { 42 }) {
            val value = Failure(it)
            StableRef.create(value).asCPointer() to WeakReference(value)
        }.result
    } finally {
        worker.requestTermination().result
    }
    GC.collect()
    val stable = pointer.asStableRef<Failure>()
    try {
        var handled = 0
        val previous = setUnhandledExceptionHook { failure ->
            GC.collect()
            check(failure === stable.get() && failure === weak.value)
            handled++
        }
        try {
            try {
                rethrow(stable.get())
            } catch (caught: Failure) {
                check(caught.id == 42)
                processUnhandledException(caught)
            }
            check(handled == 1)
        } finally {
            setUnhandledExceptionHook(previous)
        }
    } finally {
        stable.dispose()
    }
    return weak
}

private fun cleared(weak: WeakReference<Failure>) = weak.value == null

private fun throwAgain(failure: Failure): Nothing = throw failure

private fun workerFailures() {
    var handled = 0
    val previous = setUnhandledExceptionHook { failure ->
        GC.collect()
        check(failure is Failure && failure.id == 42)
        handled++
    }
    try {
        val silent = Worker.start(errorReporting = false)
        try {
            silent.executeAfter { throw Failure(1) }
            val failed = silent.execute<Int, Int>(TransferMode.SAFE, { 2 }) { throw Failure(it) }
            // A subsequent job must run normally after both kinds of failure.
            check(silent.execute(TransferMode.SAFE, { 3 }) { it }.result == 3)
            check(failed.state == FutureState.THROWN)
            check(runCatching { failed.result }.exceptionOrNull() is IllegalStateException)
        } finally {
            silent.requestTermination().result
        }
        check(handled == 0)

        val reporting = Worker.start()
        try {
            reporting.executeAfter { throw Failure(42) }
        } finally {
            reporting.requestTermination(processScheduledJobs = true).result
        }
        check(handled == 1)
    } finally {
        setUnhandledExceptionHook(previous)
    }
}

private inline fun measure(name: String, batch: Int, action: () -> Int) {
    val samples = LongArray(31)
    var checksum = 0
    for (i in -5 until samples.size) {
        val start = TimeSource.Monotonic.markNow()
        repeat(batch) { checksum += action() }
        if (i >= 0) samples[i] = start.elapsedNow().inWholeNanoseconds / batch
    }
    samples.sort()
    check(checksum == 42 * batch * (samples.size + 5))
    println("$name samples=${samples.size} p50=${samples[15]} p95=${samples[29]} checksum=$checksum")
}

fun main(args: Array<String>) {
    val weak = crossThreadRoot()
    for (attempt in 1..100) {
        GC.collect()
        if (cleared(weak)) break
        Worker.current.park(1000)
    }
    check(cleared(weak))
    val permanent = StableRef.create("permanent")
    check(permanent.asCPointer().asStableRef<String>().get() == "permanent")
    permanent.dispose()

    if ("--benchmark" in args) {
        // Reuse a single throwable so stack trace capture is outside the timing.
        val failure = Failure(42)
        measure("stable_roundtrip_ns", 2048) {
            val ref = StableRef.create(failure)
            val id = ref.asCPointer().asStableRef<Failure>().get().id
            ref.dispose()
            id
        }
        GC.collect()
        measure("throw_catch_ns", 512) {
            try {
                throwAgain(failure)
            } catch (caught: Failure) {
                caught.id
            }
        }
    } else {
        workerFailures()
    }
    println("OK")
}
