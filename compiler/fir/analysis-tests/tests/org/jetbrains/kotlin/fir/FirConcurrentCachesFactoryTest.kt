/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import org.jetbrains.kotlin.fir.caches.FirConcurrentCachesFactory
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.getValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class FirConcurrentCachesFactoryTest {
    private val threadsCount = 8

    /** Runs [action] in several threads, which start at the same moment, and returns the results. */
    private fun <T> runConcurrently(action: (threadIndex: Int) -> T): List<T> {
        val barrier = CyclicBarrier(threadsCount)
        val results = arrayOfNulls<Any?>(threadsCount)
        val failures = arrayOfNulls<Throwable>(threadsCount)
        val threads = List(threadsCount) { index ->
            thread {
                try {
                    barrier.await()
                    results[index] = action(index)
                } catch (e: Throwable) {
                    failures[index] = e
                }
            }
        }
        threads.forEach { it.join() }
        failures.firstOrNull { it != null }?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return results.toList() as List<T>
    }

    @Test
    fun allThreadsObserveTheSameValueOfCache() {
        repeat(100) {
            val cache = FirConcurrentCachesFactory.createCache { key: String -> Any() to key }
            val values = runConcurrently { cache.getValue("key") }
            values.forEach { assertSame(values.first(), it) }
        }
    }

    @Test
    fun cacheKeepsNull() {
        val computations = AtomicInteger()
        val cache = FirConcurrentCachesFactory.createCache { _: String ->
            computations.incrementAndGet()
            null
        }
        assertNull(cache.getValue("key"))
        assertNull(cache.getValue("key"))
        assertEquals(1, computations.get())
    }

    @Test
    fun cacheAllowsRecursiveAccess() {
        lateinit var compute: (Int) -> Int
        val cache = FirConcurrentCachesFactory.createCache { key: Int -> compute(key) }
        compute = { key -> if (key == 0) 0 else cache.getValue(key - 1) + 1 }
        assertEquals(50, cache.getValue(50))
    }

    @Test
    fun valueWithPostComputeIsComputedOnce() {
        repeat(100) {
            val computations = AtomicInteger()
            val postComputations = AtomicInteger()
            val cache = FirConcurrentCachesFactory.createCacheWithPostCompute(
                createValue = { _: String, _: Nothing? ->
                    computations.incrementAndGet()
                    Any() to Unit
                },
                postCompute = { _, _, _ -> postComputations.incrementAndGet() },
            )
            val values = runConcurrently { cache.getValue("key") }
            values.forEach { assertSame(values.first(), it) }
            assertEquals(1, computations.get())
            assertEquals(1, postComputations.get())
        }
    }

    @Test
    fun valueIsVisibleOnlyToItsThreadDuringPostCompute() {
        val postComputeStarted = CountDownLatch(1)
        val allowPostComputeToFinish = CountDownLatch(1)
        var isPostComputeFinished = false
        lateinit var valueSeenInPostCompute: Any
        val cache = FirConcurrentCachesFactory.run {
            lateinit var cache: org.jetbrains.kotlin.fir.caches.FirCache<String, Any, Nothing?>
            cache = createCacheWithPostCompute(
                createValue = { _: String, _: Nothing? -> Any() to Unit },
                postCompute = { key, _, _ ->
                    // The thread, which computes the value, is able to read it from the cache.
                    valueSeenInPostCompute = cache.getValue(key)
                    postComputeStarted.countDown()
                    allowPostComputeToFinish.await()
                    isPostComputeFinished = true
                },
            )
            cache
        }

        val computingThread = thread { cache.getValue("key") }
        postComputeStarted.await()
        assertNull(cache.getValueIfComputed("key"))

        var wasPostComputeFinishedForReader = false
        val readingThread = thread {
            cache.getValue("key")
            wasPostComputeFinishedForReader = isPostComputeFinished
        }
        allowPostComputeToFinish.countDown()
        computingThread.join()
        readingThread.join()

        assert(wasPostComputeFinishedForReader) { "The other thread has to wait for the end of the post-compute" }
        assertSame(valueSeenInPostCompute, cache.getValue("key"))
    }

    @Test
    fun valueWithPostComputeIsRecomputedAfterFailure() {
        val computations = AtomicInteger()
        val cache = FirConcurrentCachesFactory.createCacheWithPostCompute(
            createValue = { _: String, _: Nothing? ->
                if (computations.incrementAndGet() == 1) throw IllegalStateException("The first computation fails")
                "value" to Unit
            },
            postCompute = { _, _, _ -> },
        )
        assertThrows(IllegalStateException::class.java) { cache.getValue("key") }
        assertEquals("value", cache.getValue("key"))
    }

    @Test
    fun allThreadsObserveTheSameLazyValues() {
        repeat(100) {
            val lazyValue = FirConcurrentCachesFactory.createLazyValue { Any() }
            val values = runConcurrently { lazyValue.getValue() }
            values.forEach { assertSame(values.first(), it) }

            val lazyValueWithContext = FirConcurrentCachesFactory.createLazyValueWithContext { context: Int -> Any() to context }
            val valuesWithContext = runConcurrently { lazyValueWithContext.getValue(it) }
            valuesWithContext.forEach { assertSame(valuesWithContext.first(), it) }
        }
    }
}
