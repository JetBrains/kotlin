/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.jvm.lowerings

import org.jetbrains.kotlin.backend.common.phaser.FilePhaseSkipping
import org.jetbrains.kotlin.backend.common.phaser.LoweringProfiler
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.File

/**
 * Compiles the module described by a compiler argument file repeatedly in this JVM and writes the per-phase
 * numbers of every iteration collected by [LoweringProfiler] as TSV: `iteration, mode, name, nanos, bytes, count`.
 *
 * `-Dlowering.bench.out=<dir>` keeps the class files of the last compilation in `<dir>`.
 *
 * Arguments: `<argfile> <iterations> <output.tsv> [<mode>...]`. Each mode is a comma-separated list of
 * `key=value` system properties applied before an iteration (use `-` for none); modes alternate between iterations.
 */
fun main(args: Array<String>) {
    val argFile = args[0]
    val iterations = args[1].toInt()
    val output = File(args[2])
    val modes = args.drop(3).ifEmpty { listOf("-") }
    val keptOutput = System.getProperty("lowering.bench.out")
    val outDir = keptOutput?.let(::File) ?: File(System.getProperty("java.io.tmpdir"), "lowering-bench-out-${System.nanoTime()}")

    output.printWriter().use { out ->
        for (iteration in 0 until iterations) {
            // Rotate the starting mode so that no mode always runs right after the same other mode.
            for (m in modes.indices) {
                val mode = modes[(m + iteration) % modes.size]
                val properties = if (mode == "-") emptyList() else mode.split(",").map { it.substringBefore("=") to it.substringAfter("=") }
                properties.forEach { System.setProperty(it.first, it.second) }
                outDir.deleteRecursively()
                System.gc()
                val snapshotsBefore = LoweringProfiler.snapshots.size
                val start = System.nanoTime()
                val exitCode = K2JVMCompiler().exec(System.err, "@$argFile", "-d", outDir.path)
                val total = System.nanoTime() - start
                properties.forEach { System.clearProperty(it.first) }
                check(exitCode == ExitCode.OK) { "Compilation failed: $exitCode" }
                val snapshots = LoweringProfiler.snapshots.drop(snapshotsBefore)
                check(snapshots.size == 1) { "Expected one module per compilation, got ${snapshots.size}" }
                out.println("$iteration\t$mode\t<total compilation>\t$total\t0\t1")
                for (entry in snapshots.single().entries.values) {
                    out.println("$iteration\t$mode\t${entry.name}\t${entry.nanos}\t${entry.bytes}\t${entry.count}")
                }
                for ([name, value] in snapshots.single().counters) {
                    out.println("$iteration\t$mode\t#$name\t0\t0\t$value")
                }
                out.flush()
                System.err.println("iteration $iteration mode $mode: ${total / 1_000_000} ms")
            }
        }
    }
    if (keptOutput == null) outDir.deleteRecursively()
    check(FilePhaseSkipping.violations.isEmpty()) { "${FilePhaseSkipping.violations.size} skip violations" }
}
