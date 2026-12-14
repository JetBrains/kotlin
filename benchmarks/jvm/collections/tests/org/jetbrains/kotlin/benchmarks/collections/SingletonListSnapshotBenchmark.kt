/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.collections

import kotlinx.benchmark.*

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
open class SingletonListSnapshotBenchmark {
    private lateinit var iterable: Iterable<String>

    @Setup
    fun setUp() {
        iterable = listOf("single element")
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        blackhole.consume(iterable.toList())
    }
}
