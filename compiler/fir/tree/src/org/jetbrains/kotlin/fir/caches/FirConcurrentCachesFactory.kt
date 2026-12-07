/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.caches

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration

/**
 * The [FirCachesFactory] for the compiler, which resolves different files of a module in different threads.
 *
 * It mirrors the guarantees of the factory of the Analysis API, but doesn't depend on the IntelliJ platform:
 * - a value of a regular cache might be computed several times, yet all the threads observe the same value;
 * - a value of a cache with post-compute is computed once under the lock of the value. During the post-compute, the value is visible
 *   only to the thread which computes it.
 *
 * The suggested limits of the caches are ignored, as in [FirThreadUnsafeCachesFactory]: the session lives as long as the compilation.
 */
object FirConcurrentCachesFactory : FirCachesFactory() {
    override fun <K : Any, V, CONTEXT> createCache(createValue: (K, CONTEXT) -> V): FirCache<K, V, CONTEXT> =
        FirConcurrentCache(ConcurrentHashMap(), createValue)

    override fun <K : Any, V, CONTEXT> createCache(
        initialCapacity: Int,
        loadFactor: Float,
        createValue: (K, CONTEXT) -> V,
    ): FirCache<K, V, CONTEXT> =
        FirConcurrentCache(ConcurrentHashMap(initialCapacity, loadFactor), createValue)

    override fun <K : Any, V, CONTEXT, DATA> createCacheWithPostCompute(
        createValue: (K, CONTEXT) -> Pair<V, DATA>,
        postCompute: (K, V, DATA) -> Unit,
    ): FirCache<K, V, CONTEXT> =
        FirConcurrentCacheWithPostCompute(createValue, postCompute)

    override fun <K : Any, V, CONTEXT> createCacheWithSuggestedLimits(
        expirationAfterAccess: Duration?,
        maximumSize: Long?,
        keyStrength: KeyReferenceStrength,
        valueStrength: ValueReferenceStrength,
        createValue: (K, CONTEXT) -> V,
    ): FirCache<K, V, CONTEXT> = createCache(createValue)

    override fun <V> createLazyValue(createValue: () -> V): FirLazyValue<V> =
        FirConcurrentValue(createValue)

    override fun <V> createPossiblySoftLazyValue(createValue: () -> V): FirLazyValue<V> =
        createLazyValue(createValue)

    override fun <V, CONTEXT> createLazyValueWithContext(createValue: (CONTEXT) -> V): FirLazyValueWithContext<V, CONTEXT> =
        FirConcurrentValueWithContext(createValue)
}

/** Stands for `null` in the maps, which don't support `null` values. */
private object NullValue

@Suppress("UNCHECKED_CAST")
private class FirConcurrentCache<K : Any, V, CONTEXT>(
    private val map: ConcurrentHashMap<K, Any>,
    private val createValue: (K, CONTEXT) -> V,
) : FirCache<K, V, CONTEXT>() {
    override fun getValue(key: K, context: CONTEXT): V {
        // The value is computed outside the map, as the computation is allowed to access the cache recursively.
        val value = map[key] ?: run {
            val newValue = createValue(key, context) ?: NullValue
            map.putIfAbsent(key, newValue) ?: newValue
        }
        return value.unwrap()
    }

    override fun getValueIfComputed(key: K): V? = map[key]?.unwrap()

    @FirCacheInternals
    override val cachedValues: Collection<V>
        get() = map.values.map { it.unwrap() }

    @FirCacheInternals
    override fun clear() {
        map.clear()
    }

    private fun <T> Any.unwrap(): T = (if (this === NullValue) null else this) as T
}

private class FirConcurrentCacheWithPostCompute<K : Any, V, CONTEXT, DATA>(
    private val createValue: (K, CONTEXT) -> Pair<V, DATA>,
    private val postCompute: (K, V, DATA) -> Unit,
) : FirCache<K, V, CONTEXT>() {
    private val map = ConcurrentHashMap<K, ValueWithPostCompute<V>>()

    override fun getValue(key: K, context: CONTEXT): V =
        map.computeIfAbsent(key) { ValueWithPostCompute() }.getValue(
            calculate = { createValue(key, context) },
            postCompute = { value, data -> postCompute(key, value, data) },
        )

    override fun getValueIfComputed(key: K): V? = map[key]?.getValueIfComputed()

    @FirCacheInternals
    override val cachedValues: Collection<V>
        get() = map.values.mapNotNull { it.getValueIfComputed() }

    @FirCacheInternals
    override fun clear() {
        map.clear()
    }
}

/**
 * The value, which is visible only to the computing thread until its post-compute is finished.
 * The other threads wait for the end of the post-compute.
 */
private class ValueWithPostCompute<VALUE> {
    private val lock = ReentrantLock()

    /**
     * [NotComputed], [PostComputingNow] or the computed value.
     * It is written under the [lock] and read from any thread.
     */
    @Volatile
    private var value: Any? = NotComputed

    @Suppress("UNCHECKED_CAST")
    inline fun <DATA> getValue(calculate: () -> Pair<VALUE, DATA>, postCompute: (VALUE, DATA) -> Unit): VALUE {
        when (val snapshot = value) {
            is PostComputingNow -> if (snapshot.thread === Thread.currentThread()) return snapshot.value as VALUE
            NotComputed -> {}
            else -> return snapshot as VALUE
        }

        lock.withLock {
            // The other thread might compute the value while this one was waiting for the lock.
            // If that computation failed, the value is still not computed, and this thread computes it again.
            val snapshot = value
            if (snapshot !== NotComputed) return snapshot as VALUE
            check(lock.holdCount == 1) { "The value with post-compute should not be computed recursively" }

            try {
                val [calculated, data] = calculate()
                value = PostComputingNow(calculated, Thread.currentThread())
                postCompute(calculated, data)
                value = calculated
                return calculated
            } catch (e: Throwable) {
                value = NotComputed
                throw e
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getValueIfComputed(): VALUE? = when (val snapshot = value) {
        NotComputed, is PostComputingNow -> null
        else -> snapshot as VALUE
    }
}

private class PostComputingNow(val value: Any?, val thread: Thread)
private object NotComputed

private class FirConcurrentValue<V>(createValue: () -> V) : FirLazyValue<V>() {
    private val lazyValue by lazy(LazyThreadSafetyMode.SYNCHRONIZED, createValue)
    override fun getValue(): V = lazyValue
}

/**
 * The value might be computed several times with the different contexts, yet all the threads observe the same value.
 */
private class FirConcurrentValueWithContext<V, CONTEXT>(
    createValue: (CONTEXT) -> V,
) : FirLazyValueWithContext<V, CONTEXT>() {
    @Volatile
    private var createValue: ((CONTEXT) -> V)? = createValue

    @Volatile
    private var value: Any? = NotComputed

    @Suppress("UNCHECKED_CAST")
    override fun getValue(context: CONTEXT): V {
        val snapshot = value
        if (snapshot !== NotComputed) return snapshot as V

        // If the factory is already dropped, the other thread has published the value.
        val factory = createValue ?: return value as V
        VALUE_UPDATER.compareAndSet(this, NotComputed, factory(context))
        createValue = null
        return value as V
    }

    companion object {
        private val VALUE_UPDATER =
            AtomicReferenceFieldUpdater.newUpdater(FirConcurrentValueWithContext::class.java, Any::class.java, "value")
    }
}
