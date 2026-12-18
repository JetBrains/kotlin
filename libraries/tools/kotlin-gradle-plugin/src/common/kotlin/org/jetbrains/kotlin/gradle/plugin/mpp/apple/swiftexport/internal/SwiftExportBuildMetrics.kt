/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporter
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.build.report.metrics.DoNothingBuildMetricsReporter
import org.jetbrains.kotlin.gradle.report.BuildMetricsService
import org.jetbrains.kotlin.gradle.report.GradleBuildMetricsReporter
import org.jetbrains.kotlin.gradle.report.UsesBuildMetricsService

/**
 * Registers a reporter for this task in [BuildMetricsService], which adds its metrics to the build report when the task
 * finishes. Call it once, from the task action. Returns [DoNothingBuildMetricsReporter] when no build report is requested.
 *
 * Unlike [org.jetbrains.kotlin.compilerRunner.addBuildMetricsForTaskAction], records no task execution result, so FUS
 * doesn't count the task as a compilation.
 */
internal fun UsesBuildMetricsService.registerBuildMetricsReporter(): BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric> =
    registerBuildMetricsReporter { GradleBuildMetricsReporter() } ?: DoNothingBuildMetricsReporter

/**
 * Registers the reporter [create] makes, or returns `null` without calling [create] when no build report is requested.
 *
 * The service reads the reporter after the task's work items have finished, so a reporter can collect a worker's
 * results then, and the task doesn't have to wait for the worker.
 */
internal fun <R : BuildMetricsReporter<BuildTimeMetric, BuildPerformanceMetric>> UsesBuildMetricsService.registerBuildMetricsReporter(
    create: () -> R,
): R? {
    val service = buildMetricsService.orNull ?: return null
    return create().also { service.addTask(path, javaClass, it) }
}
