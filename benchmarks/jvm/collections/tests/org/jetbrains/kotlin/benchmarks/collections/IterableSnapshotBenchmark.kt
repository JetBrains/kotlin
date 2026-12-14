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
open class IterableSnapshotBenchmark {
    @Param(
        "ArrayList",
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase",
        "HashSet",
    )
    var sourceKind: String = ""

    @Param("0", "1", "2", "10", "100", "1000", "10000", "100000")
    var size: Int = 0

    private lateinit var iterables: List<Iterable<String>>

    @Setup(Level.Iteration)
    fun setUp(iterationParams: IterationParams) {
        when (iterationParams.type) {
            WARMUP -> {
                val kinds = mutableListOf("ArrayList", "ListWorstCase", "HashSet", "singleton")
                kinds.remove(sourceKind)
                kinds.add(0, sourceKind)
                iterables = kinds.map(::iterable)
            }
            MEASUREMENT -> {
                iterables = arrayListOf(iterable(sourceKind))
            }
            else -> throw IllegalArgumentException("Invalid iteration type: ${iterationParams.type}")
        }
        assert(iterables is ArrayList<*>) { "iterables must always be ArrayList so the loop over it is monomorphic" }
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        for (iterable in iterables) {
            blackhole.consume(iterable.toList())
        }
    }

    private fun sizedArrayList(count: Int) = ArrayList<String>().apply {
        repeat(count) { index ->
            add(index.toString())
        }
    }

    private fun iterable(kind: String) = when (kind) {
        "ArrayList" -> sizedArrayList(size)
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase" -> object : List<String> by sizedArrayList(size) {}
        "HashSet" -> HashSet(sizedArrayList(size))
        "singleton" -> listOf(size.toString()) // warmups only
        else -> throw IllegalStateException("Unknown source kind: $kind")
    }
}
