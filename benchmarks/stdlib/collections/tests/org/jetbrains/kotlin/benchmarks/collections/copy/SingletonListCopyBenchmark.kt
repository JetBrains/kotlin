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
open class CleanSingletonListCopyBenchmark : CopyBenchmarkTools {
    /**
     * @see CleanIterableCopyBenchmark.iterables
     */
    protected lateinit var iterables: Array<Iterable<String>>

    @Setup(Iteration)
    open fun setUp(iterationParams: IterationParams) {
        iterables = arrayOf(iterable("singleton", size = -1))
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
open class PollutedSingletonListCopyBenchmark : CleanSingletonListCopyBenchmark() {
    override fun setUp(iterationParams: IterationParams) {
        iterables = when (iterationParams.type) {
            WARMUP -> warmupIterables(listOf(0, 1, 2, 10, 100))
            MEASUREMENT -> arrayOf(iterable("singleton", size = -1))
            else -> throw IllegalArgumentException("Invalid iteration type: ${iterationParams.type}")
        }
    }
}
