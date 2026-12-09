/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.daemon

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.progress.CompilationCanceledException
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RunningCompilationsTest {

    private class TestDisposable(val onDispose: (() -> Unit)? = null) : Disposable {
        var isDisposed: Boolean = false

        override fun dispose() {
            isDisposed = true
            onDispose?.invoke()
        }
    }

    @DisplayName("add registers compilation and status check passes")
    @Test
    fun addRegistersCompilation() {
        val runningCompilations = RunningCompilations()
        val disposable = TestDisposable()

        runningCompilations.add(1, disposable)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertDoesNotThrow {
            status.checkCanceled()
        }
        assertFalse(disposable.isDisposed)
    }

    @DisplayName("add with null disposable creates default disposable")
    @Test
    fun addWithNullDisposable() {
        val runningCompilations = RunningCompilations()
        runningCompilations.add(1, null)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertDoesNotThrow {
            status.checkCanceled()
        }

        runningCompilations.cancel(1)
        assertThrows(CompilationCanceledException::class.java) {
            status.checkCanceled()
        }
    }

    @DisplayName("remove untracks compilation without disposing disposable")
    @Test
    fun removeUntracksWithoutDisposing() {
        val runningCompilations = RunningCompilations()
        val disposable = TestDisposable()

        runningCompilations.add(1, disposable)
        runningCompilations.remove(1)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertThrows(CompilationCanceledException::class.java) {
            status.checkCanceled()
        }
        assertFalse(disposable.isDisposed)
    }

    @DisplayName("cancel disposes disposable and compilation status throws")
    @Test
    fun cancelDisposesAndThrows() {
        val runningCompilations = RunningCompilations()
        val disposable = TestDisposable()

        runningCompilations.add(1, disposable)
        assertFalse(disposable.isDisposed)

        runningCompilations.cancel(1)
        assertTrue(disposable.isDisposed)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertThrows(CompilationCanceledException::class.java) {
            status.checkCanceled()
        }
    }

    @DisplayName("cancel before add marks compilation as cancelled and disposes disposable on add")
    @Test
    fun cancelBeforeAddDisposesOnAdd() {
        val runningCompilations = RunningCompilations()
        val disposable = TestDisposable()

        // Pre-emptive cancellation
        runningCompilations.cancel(1)

        // Adding should immediately dispose the disposable and NOT register the compilation
        runningCompilations.add(1, disposable)
        assertTrue(disposable.isDisposed)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertThrows(CompilationCanceledException::class.java) {
            status.checkCanceled()
        }
    }

    @DisplayName("pre-emptive cancel gracefully handles exception in disposable dispose")
    @Test
    fun cancelHandlesDisposalException() {
        val runningCompilations = RunningCompilations()
        val throwingDisposable = TestDisposable {
            throw RuntimeException("Disposal failure")
        }

        runningCompilations.cancel(1)

        assertDoesNotThrow {
            runningCompilations.add(1, throwingDisposable)
        }
        assertTrue(throwingDisposable.isDisposed)

        val status = runningCompilations.getCompilationCanceledStatus(1)
        assertThrows(CompilationCanceledException::class.java) {
            status.checkCanceled()
        }
    }

    @DisplayName("cancelAll disposes all running compilations")
    @Test
    fun cancelAllDisposesAll() {
        val runningCompilations = RunningCompilations()
        val d1 = TestDisposable()
        val d2 = TestDisposable()
        val d3 = TestDisposable()

        runningCompilations.add(1, d1)
        runningCompilations.add(2, d2)
        runningCompilations.add(3, d3)

        runningCompilations.cancelAll()

        assertTrue(d1.isDisposed)
        assertTrue(d2.isDisposed)
        assertTrue(d3.isDisposed)

        for (id in 1..3) {
            assertThrows(CompilationCanceledException::class.java) {
                runningCompilations.getCompilationCanceledStatus(id).checkCanceled()
            }
        }
    }

    @DisplayName("cancelAll continues disposing even if one disposable throws")
    @Test
    fun cancelAllContinuesOnException() {
        val runningCompilations = RunningCompilations()
        val d1 = TestDisposable()
        val throwingDisposable = TestDisposable {
            throw RuntimeException("Failed to dispose")
        }
        val d3 = TestDisposable()

        runningCompilations.add(1, d1)
        runningCompilations.add(2, throwingDisposable)
        runningCompilations.add(3, d3)

        assertDoesNotThrow {
            runningCompilations.cancelAll()
        }

        assertTrue(d1.isDisposed)
        assertTrue(throwingDisposable.isDisposed)
        assertTrue(d3.isDisposed)

        for (id in 1..3) {
            assertThrows(CompilationCanceledException::class.java) {
                runningCompilations.getCompilationCanceledStatus(id).checkCanceled()
            }
        }
    }

    @DisplayName("concurrent add and cancel operations do not throw or deadlock")
    @Test
    fun concurrentAddAndCancel() {
        val runningCompilations = RunningCompilations()
        val executor = Executors.newFixedThreadPool(8)
        val count = 200
        val latch = CountDownLatch(1)
        val failed = AtomicBoolean(false)

        try {
            val futures = (0 until count).map { id ->
                val disposable = TestDisposable()
                executor.submit {
                    try {
                        latch.await()
                        if (id % 2 == 0) {
                            runningCompilations.add(id, disposable)
                            runningCompilations.cancel(id)
                        } else {
                            runningCompilations.cancel(id - 1)
                            runningCompilations.add(id - 1, disposable)
                        }
                    } catch (t: Throwable) {
                        failed.set(true)
                    }
                }
            }

            latch.countDown()
            for (future in futures) {
                future.get(10, TimeUnit.SECONDS)
            }

            assertFalse(failed.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
