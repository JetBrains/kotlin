/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.caches

import org.jetbrains.kotlin.analysis.low.level.api.fir.LINCHECK_RESOURCE_LOCK
import org.jetbrains.kotlin.analysis.low.level.api.fir.caches.CleanableWeakValueReferenceCacheLincheckTest.Value
import org.jetbrains.kotlin.analysis.low.level.api.fir.caches.cleanable.CleanableWeakValueReferenceCache
import org.jetbrains.kotlin.analysis.low.level.api.fir.caches.cleanable.ValueReferenceCleaner
import org.jetbrains.kotlinx.lincheck.RandomProvider
import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.annotations.Param
import org.jetbrains.kotlinx.lincheck.annotations.Validate
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.paramgen.ParameterGenerator
import org.jetbrains.kotlinx.lincheck.paramgen.StringGen
import org.jetbrains.kotlinx.lincheck.strategy.managed.modelchecking.ModelCheckingOptions
import org.jetbrains.kotlinx.lincheck.strategy.stress.StressOptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import java.io.Serializable
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Verifies the linearizability of [CleanableWeakValueReferenceCache]. As the weak value cache only differs from
 * [CleanableSoftValueReferenceCache][org.jetbrains.kotlin.analysis.low.level.api.fir.caches.cleanable.CleanableSoftValueReferenceCache] in
 * the choice of reference and Lincheck tests can be expensive, we avoid a duplicate test for the soft value cache.
 *
 * While this test cannot rely on garbage collector and reference queue semantics to test cleanup after garbage collection, it still
 * verifies the cleanup of values which are removed from the cache by its operations:
 *
 * - [put] and [remove] check that the removed value has been cleaned up by the time the operation returns. The compute functions cannot
 *   check this because they don't return the removed value.
 * - [everyAddedValueIsEitherCachedOrCleanedUp] checks the final state of each invocation. It covers all operations, including the compute
 *   functions, and also finds values which have been cleaned up although they are still in the cache.
 *
 * We cannot test that operations returning a new value always return values which haven't been cleaned up yet, because the value might be
 * cleaned up by another thread between the return point of the operation and cleanup checking.
 *
 * Lincheck checks the results of concurrent executions against [SequentialSpecification], not against the cache itself. See its KDoc for
 * the reason.
 *
 * Various functions of the cache are not checked by Lincheck:
 *
 * - [CleanableWeakValueReferenceCache.clear] is not checked because it must be executed in a write action, which guarantees
 *   single-threadedness.
 * - [CleanableWeakValueReferenceCache.size] and [CleanableWeakValueReferenceCache.isEmpty] are not checked because the underlying
 *   `ConcurrentHashMap`'s implementation of these properties isn't guaranteed to immediately take effect after map operations (see the
 *   `ConcurrentHashMap` section in the book "Java Concurrency in Practice").
 * - [CleanableWeakValueReferenceCache.keys] is not checked for linearizability because it is only weakly consistent via the underlying
 *   concurrent hash map implementation.
 */
@Param(name = "value", gen = ValueGenerator::class)
@ResourceLock(LINCHECK_RESOURCE_LOCK)
class CleanableWeakValueReferenceCacheLincheckTest {
    /**
     * The values which have been added to [cache] in the current invocation, regardless of whether they are still cached. See
     * [cleanedUpValues] for why the test instance tracks this state.
     */
    private val addedValues: MutableSet<Value> = createIdentitySet()

    /**
     * The values which [cache] has cleaned up in the current invocation.
     *
     * The test has to track cleanup in its own instance instead of in the values: Lincheck runs all invocations of a scenario with the
     * same argument objects, so cleanup state stored in a value in one invocation would still be visible in all later invocations. Such
     * stale state would hide a cleanup which the cache misses only under a specific interleaving. The test instance, on the other hand, is
     * created anew for each invocation.
     *
     * [addedValues] and this set reference their values strongly, so the values can't be garbage-collected during an invocation. This is
     * fine: the test doesn't cover cleanup after garbage collection, and Lincheck keeps all arguments strongly reachable anyway.
     */
    private val cleanedUpValues: MutableSet<Value> = createIdentitySet()

    private val cleaner = ValueReferenceCleaner<Value> { value ->
        // The value cannot have been garbage-collected, since Lincheck keeps all arguments strongly reachable.
        if (value != null) {
            cleanedUpValues.add(value)
        }
    }

    private val cache = CleanableWeakValueReferenceCache<Int, Value> { value ->
        // The cache requests the cleaner of a value exactly once, when it adds the value.
        addedValues.add(value)
        cleaner
    }

    @Operation
    fun get(key: Int): Value? = cache[key]

    @Operation
    fun computeIfAbsent(
        key: Int,
        @Param(name = "value") value: Value,
    ): Value = cache.computeIfAbsent(key) { value }

    /**
     * Models a computation that replaces the cache's existing value for [key] with [newValue].
     */
    @Operation
    fun computeReplaceValue(
        key: Int,
        @Param(name = "value") newValue: Value,
    ): Value? = cache.compute(key) { _, _ -> newValue }

    /**
     * Models a computation that keeps the cache's existing value for [key].
     */
    @Operation
    fun computeKeepValue(key: Int): Value? = cache.compute(key) { _, existingValue -> existingValue }

    /**
     * Models a computation that removes the cache's existing value for [key] (if any).
     */
    @Operation
    fun computeRemoveValue(key: Int): Value? = cache.compute(key) { _, _ -> null }

    @Operation
    fun put(
        key: Int,
        @Param(name = "value") value: Value,
    ): RemovalResult? = withRemovalResult { cache.put(key, value) }

    @Operation
    fun remove(key: Int): RemovalResult? = withRemovalResult { cache.remove(key) }

    /**
     * Checks that every value which was added to the cache is either still cached or has been cleaned up, but not both.
     *
     * Lincheck calls this function at the end of each invocation, when all operations have finished. No removed value can still be waiting
     * for its cleanup at that point.
     */
    @Validate
    fun everyAddedValueIsEitherCachedOrCleanedUp() {
        val cachedValues = cache.values
        for (value in addedValues) {
            val isCached = cachedValues.any { it === value }
            val isCleanedUp = value in cleanedUpValues
            check(isCached != isCleanedUp) { "$value: isCached = $isCached, isCleanedUp = $isCleanedUp" }
        }
    }

    /**
     * A value of the tested cache. [ValueGenerator] creates a distinct [Value] object for each argument, which [cleanedUpValues] and
     * [SequentialSpecification] rely on.
     *
     * [Value] compares names instead of identities, because Lincheck compares the results of the tested cache with the results of
     * [SequentialSpecification], which receives copies of the arguments.
     *
     * This class implements [Serializable] so that it can be contained in scenarios generated by Lincheck.
     */
    data class Value(val name: String) : Serializable

    /**
     * [RemovalResult] makes the cleanup state of [value] explicit, allowing Lincheck to detect differences between the cleanup state of a
     * single-threaded and concurrent execution.
     *
     * [CleanableValueReferenceCacheTest] separately ensures that deterministic cleanup behaves correctly in non-concurrent scenarios.
     *
     * This class implements [Serializable] so that it can be contained in scenarios generated by Lincheck.
     */
    data class RemovalResult(
        val value: Value,
        val isCleanedUp: Boolean,
    ) : Serializable

    private fun withRemovalResult(operation: () -> Value?): RemovalResult? {
        val value = operation() ?: return null
        return RemovalResult(value, isCleanedUp = value in cleanedUpValues)
    }

    /**
     * The sequential specification against which Lincheck checks the results of the *tested cache*. The specification models the cache
     * with a plain [HashMap], the *specification map*, which references its values strongly.
     *
     * By default, Lincheck would use the test class itself as the sequential specification. A second [CleanableWeakValueReferenceCache],
     * the *specification cache*, would then serve as the reference for the tested cache. This leads to spurious failures, because Lincheck
     * passes a fresh copy of each argument to every operation that it executes on the specification. Such an argument copy is referenced
     * only weakly by the specification cache, so the garbage collector may collect it at any time.
     *
     * The specification map has no cleanup mechanics, but [put] and [remove] must return the same [RemovalResult] as the tested cache,
     * including whether the returned value has been cleaned up. So the specification has to simulate the cleanup state of each value. It
     * can always report `isCleanedUp = true`:
     *
     * - [put] returns the value which it replaced. The tested cache cleans up the replaced value before it returns, unless the replaced
     *   value is the very same object as the new value. This cannot happen here, because each [Value] argument is a distinct object which
     *   is passed to a single operation, so whenever `put` returns a value, the tested cache has cleaned it up.
     * - [remove] returns the value which it removed. The tested cache always cleans up the removed value before it returns.
     */
    @Suppress("unused") // Lincheck invokes the operations reflectively.
    class SequentialSpecification {
        private val map = HashMap<Int, Value>()

        fun get(key: Int): Value? = map[key]

        fun computeIfAbsent(key: Int, value: Value): Value = map.getOrPut(key) { value }

        fun computeReplaceValue(key: Int, newValue: Value): Value {
            map[key] = newValue
            return newValue
        }

        fun computeKeepValue(key: Int): Value? = map[key]

        fun computeRemoveValue(key: Int): Value? {
            map.remove(key)
            return null
        }

        fun put(key: Int, value: Value): RemovalResult? =
            map.put(key, value)?.let { RemovalResult(it, isCleanedUp = true) }

        fun remove(key: Int): RemovalResult? =
            map.remove(key)?.let { RemovalResult(it, isCleanedUp = true) }
    }

    @Test
    fun modelCheckingTest() = ModelCheckingOptions()
        .iterations(ITERATIONS)
        .invocationsPerIteration(INVOCATIONS_PER_ITERATION)
        .sequentialSpecification(SequentialSpecification::class.java)
        .check(this::class)

    @Test
    fun stressTest() = StressOptions()
        .iterations(ITERATIONS)
        .invocationsPerIteration(INVOCATIONS_PER_ITERATION)
        .sequentialSpecification(SequentialSpecification::class.java)
        .check(this::class)

    private companion object {
        /**
         * The number of Lincheck iterations in [modelCheckingTest] and [stressTest].
         *
         * We run the tests with reduced budgets instead of Lincheck's defaults (100 iterations with 10,000 invocations each), which take
         * minutes. When `put`, `computeIfAbsent`, or `remove` of the cache are made non-atomic, model checking finds each violation within
         * the first 10 iterations, and stress testing within its first iterations. The reduced budgets leave ample headroom, while both
         * tests finish in seconds.
         */
        const val ITERATIONS = 50

        /**
         * The number of invocations per Lincheck iteration in [modelCheckingTest] and [stressTest]. See [ITERATIONS] for the choice of the
         * budgets.
         */
        const val INVOCATIONS_PER_ITERATION = 1000

        /**
         * Creates a thread-safe set which is based on identity, because [Value] compares names.
         */
        fun createIdentitySet(): MutableSet<Value> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))
    }
}

class ValueGenerator(randomProvider: RandomProvider, configuration: String) : ParameterGenerator<Value> {
    private val stringGenerator: StringGen = StringGen(randomProvider, "")

    override fun generate(): Value = Value(stringGenerator.generate())
}
