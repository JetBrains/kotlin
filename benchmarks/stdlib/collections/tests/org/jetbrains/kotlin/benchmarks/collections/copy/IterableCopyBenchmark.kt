/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.collections.copy

import kotlinx.benchmark.*
import org.openjdk.jmh.infra.IterationParams

@State(Benchmark)
@BenchmarkMode(AverageTime)
@OutputTimeUnit(NANOSECONDS)
open class CleanIterableCopyBenchmark : CopyBenchmarkTools {
    @Param(
        "ArrayList",
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase",
        "HashSet",
    )
    var sourceKind: String = ""

    @Param("0", "1", "2", "10", "100", "100000")
    var size: Int = 0

    /**
     * `Array` is used instead of an `ArrayList` to avoid an implicit intrinsic cast from `Object` to `Iterable` in the benchmark loop.
     * `Array<Iterable>` has `Iterable` as its elements on JVM, no casting needed, unlike real generic types like `ArrayList`.
     *
     * Why: `is Interface` checks are not cheap on JVM < 21 (see https://bugs.openjdk.org/browse/JDK-8180450) & the implementation of
     * `Iterable.toList()` at the time of writing this benchmark already had two such checks (`is Collection` and `is List`), so the third
     * check in the benchmark code itself affected the results significantly on JVM versions below 21.
     */
    protected lateinit var iterables: Array<Iterable<String>>

    @Setup(Iteration)
    open fun setUp(iterationParams: IterationParams) {
        iterables = arrayOf(iterable(sourceKind, size))
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        for (iterable in iterables) {
            blackhole.consume(iterable.toList())
        }
    }
}

@State(Benchmark)
@BenchmarkMode(AverageTime)
@OutputTimeUnit(NANOSECONDS)
open class PollutedIterableCopyBenchmark : CleanIterableCopyBenchmark() {
    override fun setUp(iterationParams: IterationParams) {
        iterables = when (iterationParams.type) {
            // Mixed small sizes cover every size branch of `toList`; the measured `size` is kept to warm up its large-input paths.
            WARMUP -> warmupIterables((listOf(0, 1, 2, 10, 100) + size).distinct())
            MEASUREMENT -> arrayOf(iterable(sourceKind, size))
            else -> throw IllegalArgumentException("Invalid iteration type: ${iterationParams.type}")
        }
    }
}
