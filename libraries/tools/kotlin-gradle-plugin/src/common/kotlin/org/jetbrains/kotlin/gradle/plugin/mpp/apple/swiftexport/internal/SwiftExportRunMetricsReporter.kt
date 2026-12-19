/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import org.jetbrains.kotlin.build.report.metrics.BuildMetrics
import org.jetbrains.kotlin.build.report.metrics.BuildMetricsReporterImpl
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_GENERATED_SOURCES_SIZE
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_INPUT_MODULES_COUNT
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_OUTPUT_MODULES_COUNT
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_TRANSLATION
import java.io.File

/**
 * Reports a Swift Export run from what its worker process wrote. The build metrics service reads the reporter after the
 * task has finished, when [metricsFile] and [generatedSourcesDirectory] are complete.
 */
internal class SwiftExportRunMetricsReporter(
    /** Where the worker writes [SwiftExportRunMetrics]. */
    val metricsFile: File,
    private val generatedSourcesDirectory: File,
) : BuildMetricsReporterImpl<BuildTimeMetric, BuildPerformanceMetric>() {

    private var runMetricsCollected = false

    @Synchronized
    override fun getMetrics(): BuildMetrics<BuildTimeMetric, BuildPerformanceMetric> {
        if (!runMetricsCollected) {
            runMetricsCollected = true
            collectRunMetrics()
        }
        return super.getMetrics()
    }

    private fun collectRunMetrics() {
        // No file means the run failed. Its output isn't measured either.
        val runMetrics = SwiftExportRunMetrics.readFrom(metricsFile) ?: return
        addTimeMetricNs(SWIFT_EXPORT_TRANSLATION, runMetrics.translationNanos)
        addMetric(SWIFT_EXPORT_INPUT_MODULES_COUNT, runMetrics.inputModulesCount.toLong())
        addMetric(SWIFT_EXPORT_OUTPUT_MODULES_COUNT, runMetrics.outputModulesCount.toLong())
        addMetric(SWIFT_EXPORT_GENERATED_SOURCES_SIZE, generatedSourcesDirectory.walkTopDown().filter { it.isFile }.sumOf { it.length() })
    }
}
