/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporter
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.build.report.metrics.DoNothingBuildMetricsReporter
import java.io.File
import java.nio.file.Files

/**
 * Registers a reporter for this task in [BuildMetricsService], which adds its metrics to the build report when the task
 * finishes. Call it once, from the task action. Returns [DoNothingBuildMetricsReporter] when no build report is requested.
 *
 * Unlike [org.jetbrains.kotlin.compilerRunner.addBuildMetricsForTaskAction], records no task execution result, so FUS
 * doesn't count the task as a compilation.
 */
internal fun UsesBuildMetricsService.registerBuildMetricsReporter(): BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric> {
    val service = buildMetricsService.orNull ?: return DoNothingBuildMetricsReporter
    return GradleBuildMetricsReporter().also { service.addTask(path, javaClass, it) }
}

/**
 * Same as [registerBuildMetricsReporter], for metrics measured in a Gradle worker with process isolation. Returns the file
 * to pass to [withWorkerBuildMetrics] in the worker, or `null` when no build report is requested.
 *
 * The task doesn't have to wait for the worker: Gradle finishes the task, and the service reads the file, only after all
 * its work items are done. The file holds the metrics of one work item. [metrics] maps the names the worker uses to the
 * metrics to report.
 */
internal fun UsesBuildMetricsService.registerWorkerBuildMetrics(metrics: Map<String, BuildPerformanceMetric>): File? {
    val service = buildMetricsService.orNull ?: return null
    val metricsFile = temporaryDir.resolve(WORKER_BUILD_METRICS_FILE_NAME)
    // Otherwise a worker that crashes would leave the metrics of the previous run
    Files.deleteIfExists(metricsFile.toPath())
    service.addTask(path, javaClass, WorkerBuildMetricsReporter(metricsFile, metrics))
    return metricsFile
}

private const val WORKER_BUILD_METRICS_FILE_NAME = "worker-build-metrics.json"
