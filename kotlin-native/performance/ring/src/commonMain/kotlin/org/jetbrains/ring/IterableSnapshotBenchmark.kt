/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.ring

import kotlinx.benchmark.*

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
@Measurement(time = 500, timeUnit = BenchmarkTimeUnit.MILLISECONDS)
class IterableSnapshotBenchmark {
    @Param(
            "ArrayList",
            // Name rationale: it implements `List` but does not override `Collection.toArray`.
            "ListWorstCase",
            "HashSet",
    )
    var sourceKind: String = ""

    @Param("0", "1", "2", "10", "100", "1000", "10000", "100000")
    var size: Int = 0

    private lateinit var collection: Collection<String>

    @Setup
    fun setUp() {
        collection = when (sourceKind) {
            "ArrayList" -> sizedArrayList(size)
            "ListWorstCase" -> object : List<String> by sizedArrayList(size) {}
            "HashSet" -> HashSet(sizedArrayList(size))
            else -> throw IllegalStateException("Unknown source kind: $sourceKind")
        }
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        blackhole.consume((collection as Iterable<String>).toList())
    }

    @Benchmark
    fun toTypedArray(blackhole: Blackhole) {
        blackhole.consume(collection.toTypedArray())
    }

    private fun sizedArrayList(count: Int) = ArrayList<String>().apply {
        repeat(count) { index ->
            add(index.toString())
        }
    }
}
