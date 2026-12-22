/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests.report

import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_INPUT_MODULES_COUNT
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_TRANSLATION
import org.jetbrains.kotlin.gradle.report.WorkerBuildMetrics
import org.jetbrains.kotlin.gradle.report.WorkerBuildMetricsReporter
import org.jetbrains.kotlin.gradle.report.withWorkerBuildMetrics
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URLClassLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkerBuildMetricsTest {

    @TempDir
    lateinit var directory: File

    private val metricsFile get() = directory.resolve("tmp/metrics.json")

    private val metrics = mapOf("time" to SWIFT_EXPORT_TRANSLATION, "count" to SWIFT_EXPORT_INPUT_MODULES_COUNT)

    /** The reported times in milliseconds and the other metrics, by the metric name. */
    private fun reported(reporter: WorkerBuildMetricsReporter = WorkerBuildMetricsReporter(metricsFile, metrics)): Map<String, Long> {
        val reported = reporter.getMetrics()
        return reported.buildTimes.buildTimesMapMs().mapKeys { it.key.name } +
                reported.buildPerformanceMetrics.asMap().mapKeys { it.key.name }
    }

    @Test
    fun `metrics written by the worker are reported`() {
        withWorkerBuildMetrics(metricsFile) {
            it.add("time", 5_000_000)
            it.add("count", 2)
            it.add("count", 1)
        }

        assertEquals(mapOf(SWIFT_EXPORT_TRANSLATION.name to 5L, SWIFT_EXPORT_INPUT_MODULES_COUNT.name to 3L), reported())
        assertEquals(listOf(metricsFile), metricsFile.parentFile.listFiles()?.toList(), "Temporary files are left")
    }

    @Test
    fun `reading a reporter twice doesn't double the metrics`() {
        withWorkerBuildMetrics(metricsFile) { it.add("count", 1) }

        val reporter = WorkerBuildMetricsReporter(metricsFile, metrics)
        reported(reporter)

        assertEquals(mapOf(SWIFT_EXPORT_INPUT_MODULES_COUNT.name to 1L), reported(reporter))
    }

    @Test
    fun `metrics of a failed worker are reported`() {
        val failure = assertFailsWith<IllegalStateException> {
            withWorkerBuildMetrics(metricsFile) { metrics ->
                metrics.add("count", 1)
                metrics.measure("time") { error("failed work") }
            }
        }

        assertEquals("failed work", failure.message)
        val reported = reported()
        assertEquals(setOf(SWIFT_EXPORT_TRANSLATION.name, SWIFT_EXPORT_INPUT_MODULES_COUNT.name), reported.keys)
        assertEquals(1L, reported[SWIFT_EXPORT_INPUT_MODULES_COUNT.name])
    }

    @Test
    fun `failure to write metrics doesn't fail the work`() {
        // The parent of the metrics file is a file, so its directory can't be created
        directory.resolve("tmp").writeText("")

        assertEquals("result", withWorkerBuildMetrics(metricsFile) { "result" })
    }

    @Test
    fun `nothing is written without a metrics file`() {
        withWorkerBuildMetrics(null) { it.add("count", 1) }

        assertFalse(metricsFile.exists())
    }

    @Test
    fun `missing and corrupt files and unknown names are ignored`() {
        assertEquals(emptyMap(), reported())

        metricsFile.parentFile.mkdirs()
        metricsFile.writeText("""{"count":""")
        assertEquals(emptyMap(), reported())

        metricsFile.writeText("""{"other":1}""")
        assertEquals(emptyMap(), reported())
    }

    @Test
    fun `worker side works without kotlin-build-statistics`() {
        val urls = System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).toURI().toURL() }
        val worker = object : URLClassLoader(urls.toTypedArray(), ClassLoader.getPlatformClassLoader()) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name.startsWith("org.jetbrains.kotlin.build.report.")) throw ClassNotFoundException(name)
                return super.loadClass(name, resolve)
            }
        }
        worker.use {
            val metricsClass = it.loadClass(WorkerBuildMetrics::class.java.name)
            assertTrue(metricsClass.classLoader === worker)
            val workerMetrics = metricsClass.getConstructor().newInstance()
            metricsClass.getMethod("add", String::class.java, Long::class.java).invoke(workerMetrics, "count", 7L)
            metricsClass.getMethod("writeTo", File::class.java).invoke(workerMetrics, metricsFile)
        }

        assertEquals(mapOf("count" to 7L), WorkerBuildMetrics.readFrom(metricsFile))
    }
}
