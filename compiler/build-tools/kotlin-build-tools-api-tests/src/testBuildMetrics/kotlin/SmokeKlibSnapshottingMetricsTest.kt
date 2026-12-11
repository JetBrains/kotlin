/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.BuildOperation.Companion.METRICS_COLLECTOR
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaV2StrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeKlibSnapshottingIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinJsStdlibKlibLocation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName

class SmokeKlibSnapshottingMetricsTest : BaseCompilationTest() {
    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("Basic klib snapshotting metrics test")
    fun smokeTestKlibSnapshottingMetrics(kotlinToolchain: KotlinToolchains, executionPolicy: ExecutionPolicy) {
        kotlinToolchain.assumeJsIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val snapshottingOperation = kotlinToolchain.js.jsKlibSnapshottingOperationBuilder(currentKotlinJsStdlibKlibLocation)
        val metricsCollector = TestBuildMetricsCollector()
        snapshottingOperation[METRICS_COLLECTOR] = metricsCollector
        kotlinToolchain.createBuildSession().use {
            it.executeOperation(snapshottingOperation.build(), executionPolicy)
        }
        val actualNames = metricsCollector.all().map { it.name }.toSet()
        assertEquals(expectedMetricNames, actualNames) {
            "Unexpected set of metric names for JS stdlib klib snapshot.\n\nMissing: ${expectedMetricNames - actualNames}\nUnexpected: ${actualNames - expectedMetricNames}"
        }
    }

    companion object {
        // TODO(KT-92165): klib snapshotting reports the JVM classpath snapshotting metrics
        private val expectedMetricNames = setOf(
            "Classpath entry snapshot transform -> Snapshot classes",
        )
    }
}
