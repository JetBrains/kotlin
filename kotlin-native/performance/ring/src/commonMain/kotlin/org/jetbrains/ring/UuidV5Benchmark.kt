/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.ring

import kotlinx.benchmark.*
import kotlin.random.Random
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val BENCHMARK_SIZE = 1000

/**
 * Measures name-based (version 5) uuid generation, dominated by the portable SHA-1 implementation
 * used by Kotlin/Native. Name sizes cover typical names (domain names, URLs) as well as multi-block inputs.
 */
@OptIn(ExperimentalUuidApi::class)
@State(Scope.Benchmark)
@Measurement(time = 100, timeUnit = BenchmarkTimeUnit.MILLISECONDS)
class UuidV5Benchmark {
    @Param("16", "64", "1024", "16384")
    var nameSize: Int = 0

    private lateinit var namespace: Uuid
    private lateinit var name: ByteArray

    @Setup
    fun setUp() {
        val random = Random(42)
        namespace = Uuid.fromLongs(random.nextLong(), random.nextLong())
        name = random.nextBytes(nameSize)
    }

    @Benchmark
    fun generateV5(blackhole: Blackhole) {
        repeat(BENCHMARK_SIZE) {
            blackhole.consume(Uuid.generateV5(namespace, name))
        }
    }
}
