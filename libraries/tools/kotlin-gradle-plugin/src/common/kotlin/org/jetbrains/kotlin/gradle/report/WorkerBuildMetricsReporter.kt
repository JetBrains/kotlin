/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import org.gradle.api.logging.Logging
import org.jetbrains.kotlin.build.report.metrics.BuildMetrics
import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporterImpl
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import java.io.File

/**
 * Reports the [WorkerBuildMetrics] a worker process wrote to [metricsFile]. [BuildMetricsService] reads the reporter after
 * the task's work items have finished, when the file is complete.
 *
 * [metrics] maps the names the worker uses to the metrics to report. Values of [BuildTimeMetric]s are in nanoseconds.
 */
internal class WorkerBuildMetricsReporter(
    private val metricsFile: File,
    private val metrics: Map<String, BuildPerformanceMetric>,
) : BuildMetricsReporterImpl<BuildTimeMetric, BuildPerformanceMetric>() {

    private var fileRead = false

    @Synchronized
    override fun getMetrics(): BuildMetrics<BuildTimeMetric, BuildPerformanceMetric> {
        if (!fileRead) {
            fileRead = true
            addMetricsFromFile()
        }
        return super.getMetrics()
    }

    private fun addMetricsFromFile() {
        if (!metricsFile.isFile) {
            // The worker process crashed or never started
            log.debug("No build metrics from the worker in {}", metricsFile)
            return
        }
        val values = try {
            WorkerBuildMetrics.readFrom(metricsFile)
        } catch (e: Exception) {
            // An incomplete build report must not fail the build
            log.warn("Could not read build metrics from $metricsFile", e)
            return
        }
        for ((name, value) in values) {
            when (val metric = metrics[name]) {
                null -> log.debug("Unknown build metric '{}' in {}", name, metricsFile)
                is BuildTimeMetric -> addTimeMetricNs(metric, value)
                else -> addMetric(metric, value)
            }
        }
    }

    private companion object {
        private val log = Logging.getLogger(WorkerBuildMetricsReporter::class.java)
    }
}
