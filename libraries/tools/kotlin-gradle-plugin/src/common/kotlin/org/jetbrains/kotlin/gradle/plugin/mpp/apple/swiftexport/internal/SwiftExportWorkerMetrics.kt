/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_GENERATED_SOURCES_SIZE
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_INPUT_MODULES_COUNT
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_OUTPUT_MODULES_COUNT
import org.jetbrains.kotlin.build.report.metrics.SWIFT_EXPORT_TRANSLATION

// Names of the metrics SwiftExportAction measures. Constants are inlined, so the worker doesn't load this file's class.
internal const val TRANSLATION_TIME = "translationTime"
internal const val INPUT_MODULES_COUNT = "inputModulesCount"
internal const val OUTPUT_MODULES_COUNT = "outputModulesCount"
internal const val GENERATED_SOURCES_SIZE = "generatedSourcesSize"

internal val swiftExportWorkerMetrics: Map<String, BuildPerformanceMetric> = mapOf(
    TRANSLATION_TIME to SWIFT_EXPORT_TRANSLATION,
    INPUT_MODULES_COUNT to SWIFT_EXPORT_INPUT_MODULES_COUNT,
    OUTPUT_MODULES_COUNT to SWIFT_EXPORT_OUTPUT_MODULES_COUNT,
    GENERATED_SOURCES_SIZE to SWIFT_EXPORT_GENERATED_SOURCES_SIZE,
)
