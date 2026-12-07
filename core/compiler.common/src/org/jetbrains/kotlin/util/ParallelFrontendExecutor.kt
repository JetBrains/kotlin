/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs the file-independent stages of the frontend in several threads.
 *
 * The pool of the worker threads is shared by all the compilations of the process. A build system might run many compilations
 * in the same process at the same time (e.g. in the Kotlin daemon), so a pool per compilation would multiply the number of the threads
 * by the number of the compilations. With the shared pool, the number of the worker threads is bound by the number of the processors.
 *
 * The thread, which calls [forEachParallel], processes the items together with the workers. Hence, a compilation makes progress even
 * if all the workers are busy with the other compilations, and it never waits for a free worker.
 *
 * The worker threads are daemon threads, which die after a short period of inactivity, so the pool doesn't prevent
 * the unloading of the compiler classes and doesn't keep the process alive.
 */
object ParallelFrontendExecutor {
    /**
     * Carries the thread-bound state of the calling thread (e.g. the cancellation status of the compilation) to the worker threads.
     */
    fun interface ThreadContextPropagator {
        /**
         * Is called in the calling thread. The result is called in a worker thread before it starts to process the items
         * and returns the action, which restores the state of the worker thread.
         */
        fun capture(): () -> (() -> Unit)
    }

    private const val KEEP_ALIVE_SECONDS = 10L

    private val propagators = CopyOnWriteArrayList<ThreadContextPropagator>()

    private val threadCounter = AtomicInteger()

    private val pool: ThreadPoolExecutor by lazy {
        val size = (Runtime.getRuntime().availableProcessors() - 1).coerceAtLeast(1)
        ThreadPoolExecutor(size, size, KEEP_ALIVE_SECONDS, TimeUnit.SECONDS, LinkedBlockingQueue()) { runnable ->
            Thread(runnable, "kotlin-frontend-worker-${threadCounter.incrementAndGet()}").apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }
    }

    fun registerThreadContextPropagator(propagator: ThreadContextPropagator) {
        propagators.addIfAbsent(propagator)
    }

    /**
     * Calls [action] for each of the [items] using up to [parallelism] threads, including the calling one.
     * Returns after all the calls are finished, so no worker touches the state of the compilation after the return.
     *
     * The first argument of the [action] is the index of the worker slot in `0 until parallelism`.
     * A slot is never used by two threads at the same time, so the [action] is free to keep a non-thread-safe state per slot.
     * The slot `0` belongs to the calling thread.
     *
     * If an [action] throws an exception, the remaining items are skipped, and the exception is rethrown in the calling thread.
     */
    fun <T> forEachParallel(items: List<T>, parallelism: Int, action: (workerSlot: Int, item: T) -> Unit) {
        if (parallelism <= 1 || items.size <= 1) {
            for (item in items) action(0, item)
            return
        }

        val nextIndex = AtomicInteger()
        val failure = AtomicReference<Throwable?>()

        fun processItems(workerSlot: Int) {
            while (failure.get() == null) {
                val index = nextIndex.getAndIncrement()
                if (index >= items.size) return
                try {
                    action(workerSlot, items[index])
                } catch (e: Throwable) {
                    if (!failure.compareAndSet(null, e)) failure.get()?.addSuppressed(e)
                }
            }
        }

        val contexts = propagators.map { it.capture() }
        val helpers = List(minOf(parallelism, items.size) - 1) { Helper(workerSlot = it + 1, contexts, ::processItems) }
        try {
            helpers.forEach(pool::execute)
            processItems(workerSlot = 0)
        } finally {
            // The helpers, which are not started yet, have nothing to do: the calling thread has taken all the items.
            for (helper in helpers) {
                if (helper.cancelIfNotStarted()) pool.remove(helper) else helper.awaitFinish()
            }
        }

        failure.get()?.let { throw it }
    }

    private class Helper(
        private val workerSlot: Int,
        private val contexts: List<() -> (() -> Unit)>,
        private val processItems: (workerSlot: Int) -> Unit,
    ) : Runnable {
        private val isClaimed = AtomicBoolean()
        private val finished = CountDownLatch(1)

        fun cancelIfNotStarted(): Boolean = isClaimed.compareAndSet(false, true)

        fun awaitFinish() {
            var isInterrupted = false
            while (true) {
                try {
                    finished.await()
                    break
                } catch (_: InterruptedException) {
                    // The helper still works with the state of the compilation, so the calling thread has to wait for it.
                    isInterrupted = true
                }
            }
            if (isInterrupted) Thread.currentThread().interrupt()
        }

        override fun run() {
            if (!isClaimed.compareAndSet(false, true)) return
            try {
                val restoreActions = contexts.map { it() }
                try {
                    processItems(workerSlot)
                } finally {
                    restoreActions.forEach { it() }
                }
            } finally {
                finished.countDown()
            }
        }
    }
}
