/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.integration

import com.google.gson.JsonParser
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class ParallelBuildTest : KotlinIntegrationTestBase() {
    @Test
    fun crossFileInliningPreservesClassFiles() {
        val sources = File(tmpdir, "sources").apply { mkdir() }
        repeat(16) { group ->
            repeat(8) { caller ->
                File(sources, "Caller${group}_$caller.kt").writeText("fun call${group}_$caller() = inline$group { $caller }")
            }
            File(sources, "Owner$group.kt").writeText("inline fun inline$group(block: () -> Int) = block()")
        }

        fun compile(threads: Int): File {
            val output = File(tmpdir, "classes-$threads")
            val report = File(tmpdir, "perf-$threads.json")
            val exitCode = K2JVMCompiler().exec(
                System.err, sources.path, "-kotlin-home", getKotlinPaths().homePath.path, "-d", output.path,
                "-Xbackend-threads=$threads", "-Xdump-perf=${report.path}"
            )
            assertEquals(ExitCode.OK, exitCode)
            val stats = JsonParser.parseString(report.readText()).asJsonObject
            assertEquals(false, stats.get("hasErrors").asBoolean)
            assertTrue(stats.getAsJsonObject("backendStats").get("nanos").asLong > 0)
            return output
        }

        val serial = compile(1)
        val parallel = compile(8)
        fun File.outputFiles() = walkTopDown().filter { it.isFile }.map { it.relativeTo(this) }.toSet()

        val expectedFiles = serial.outputFiles()
        assertEquals(expectedFiles, parallel.outputFiles())
        for (path in expectedFiles) {
            assertArrayEquals(serial.resolve(path).readBytes(), parallel.resolve(path).readBytes(), path.path)
        }
    }

    @Test
    fun testParallelBuild() {
        fun rawString(text: String): String = "\"\"\"$text\"\"\""

        val testDataDir = ForTestCompileRuntime.transformTestDataPath("compiler/tests-integration/testData/integration/smoke/helloApp").absolutePath
        val program = ProgramWithDependencyOnCompiler(
            tmpdir, """
            import org.jetbrains.kotlin.cli.common.messages.MessageRenderer
            import org.jetbrains.kotlin.cli.common.ExitCode
            import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
            import java.util.concurrent.Executors
            import java.util.concurrent.TimeUnit

            // Increase `totalRuns` and change `threads` to `Runtime.getRuntime().availableProcessors()` to reproduce more reliably locally
            val totalRuns = 100
            val threads = 2

            fun main() {
                var errors = 0 

                val pool = Executors.newFixedThreadPool(threads)
                repeat(totalRuns) {
                    pool.submit {
                        try {
                            val code = K2JVMCompiler().exec(
                                System.err, MessageRenderer.PLAIN_RELATIVE_PATHS,
                                ${rawString("$testDataDir/hello.kt")},
                                "-d", ${rawString("${tmpdir.path}/output")}
                            )
                            if (code != ExitCode.OK) errors++
                        } catch (e: Throwable) {
                            errors++
                            throw e
                        }
                    }
                }
                pool.shutdown()
                pool.awaitTermination(120L, TimeUnit.SECONDS)

                println("" + errors + " errors")
                if (errors > 0) {
                    System.exit(1)
                }
            }
            """.trimIndent()
        )

        program.compile()

        val result = program.run(File(testDataDir))
        assertEquals("0 errors", result)
    }
}
