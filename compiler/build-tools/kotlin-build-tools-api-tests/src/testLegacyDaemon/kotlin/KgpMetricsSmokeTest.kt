/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.BuildOperation
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaV2StrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName

class KgpMetricsSmokeTest : BaseCompilationTest() {
    @BtaV2StrategyAgnosticCompilationTest
    @DisplayName("KGP metrics output contains daemon memory metrics when compiling with the daemon")
    @TestMetadata("basic-multimodule-project/module-1")
    fun testKgpMetricsContainDaemonMemoryMetrics(strategyConfig: CompilerExecutionStrategyConfiguration) {
        assumeTrue(strategyConfig.second is ExecutionPolicy.WithDaemon)
        jvmProject(strategyConfig) {
            val module1 = module("basic-multimodule-project/module-1")
            var operation: JvmCompilationOperation? = null
            module1.compile(
                compilationConfigAction = {
                    @Suppress("DEPRECATION_ERROR")
                    it[BuildOperation.createCustomOption("XX_KGP_METRICS_COLLECTOR")] = true
                },
                compilationAction = { operation = it },
            ) {
                @Suppress("DEPRECATION_ERROR")
                val out: ByteArray = operation!![BuildOperation.createCustomOption("XX_KGP_METRICS_COLLECTOR_OUT")]
                assertNotNull(out) { "XX_KGP_METRICS_COLLECTOR_OUT is not populated" }
                val serialized = String(out)
                val missing = listOf("DAEMON_MEMORY_USAGE", "DAEMON_INCREASED_MEMORY").filter { it !in serialized }
                assertTrue(missing.isEmpty()) { "Missing daemon memory metrics in KGP metrics output: $missing" }
            }
        }
    }
}
