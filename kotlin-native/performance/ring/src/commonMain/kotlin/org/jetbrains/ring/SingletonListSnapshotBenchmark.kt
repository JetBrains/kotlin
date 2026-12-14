package org.jetbrains.ring

import kotlinx.benchmark.*

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
@Measurement(time = 500, timeUnit = BenchmarkTimeUnit.MILLISECONDS)
class SingletonListSnapshotBenchmark {
    private lateinit var collection: Collection<String>

    @Setup
    fun setUp() {
        collection = listOf("single element")
    }

    @Benchmark
    fun toList(blackhole: Blackhole) {
        blackhole.consume((collection as Iterable<String>).toList())
    }

    @Benchmark
    fun toTypedArray(blackhole: Blackhole) {
        blackhole.consume(collection.toTypedArray())
    }
}
