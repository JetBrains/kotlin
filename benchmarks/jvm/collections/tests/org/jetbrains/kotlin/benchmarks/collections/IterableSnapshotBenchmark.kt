/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.collections

import kotlinx.benchmark.*
import org.openjdk.jmh.annotations.Level
import org.openjdk.jmh.infra.IterationParams

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
open class CleanIterableSnapshotBenchmark : SnapshotBenchmarkTools {
    @Param(
        "ArrayList",
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase",
        "HashSet",
    )
    var sourceKind: String = ""

    @Param("0", "1", "2", "10", "100", "100000")
    var size: Int = 0

    protected lateinit var iterables: ArrayList<Iterable<String>>

    @Setup(Level.Iteration)
    open fun setUp(iterationParams: IterationParams) {
        iterables = arrayListOf(iterable(sourceKind, size))
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        for (iterable in iterables) {
            blackhole.consume(iterable.toList())
        }
    }

    @Benchmark
    fun listCopyOf(blackhole: Blackhole) {
        for (iterable in iterables) {
            blackhole.consume(java.util.List.copyOf(iterable as Collection))
        }
    }
}

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
open class PollutedIterableSnapshotBenchmark : CleanIterableSnapshotBenchmark() {
    override fun setUp(iterationParams: IterationParams) {
        iterables = when (iterationParams.type) {
            // Mixed small sizes cover every size branch of `toList`; the measured `size` is kept to warm up its large-input paths.
            WARMUP -> warmupIterables((listOf(0, 1, 2, 10, 100) + size).distinct())
            MEASUREMENT -> arrayListOf(iterable(sourceKind, size))
            else -> throw IllegalArgumentException("Invalid iteration type: ${iterationParams.type}")
        }
    }
}
