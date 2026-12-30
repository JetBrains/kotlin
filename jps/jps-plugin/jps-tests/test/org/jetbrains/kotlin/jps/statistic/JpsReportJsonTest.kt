/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jps.statistic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jetbrains.kotlin.build.report.metrics.BuildAttribute
import org.jetbrains.kotlin.build.report.metrics.JPS_ITERATION
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** External tools read the reports, so the format must stay compatible. Gson wrote the expected values before it was replaced. */
class JpsReportJsonTest {
    @Test
    fun testReportFormat() {
        val expected = Json.parseToJsonElement(javaClass.getResource("/buildReport/jpsData.json")!!.readText()).jsonObject
        assertEquals(expected, encode(reportData(withOptionalValues = true)))

        val optionalKeys = setOf(
            "projectName", "label", "taskResult", "kotlinLanguageVersion", "hostName",
            "gcTimeMetrics", "gcCountMetrics", "fromKotlinPlugin", "skipMessage",
        )
        assertEquals(JsonObject(expected - optionalKeys), encode(reportData(withOptionalValues = false)))
    }

    private fun encode(data: JpsCompileStatisticsData): JsonElement = Json.parseToJsonElement(encodeJpsReportToJson(data))

    private fun reportData(withOptionalValues: Boolean): JpsCompileStatisticsData {
        fun <T> optional(value: T): T? = value.takeIf { withOptionalValues }
        return JpsCompileStatisticsData(
            projectName = optional("project"),
            label = optional("label"),
            taskName = "module",
            taskResult = optional("OK"),
            startTimeMs = 1,
            durationMs = 2,
            tags = setOf(StatTag.INCREMENTAL),
            changes = listOf("a.kt"),
            buildUuid = "uuid",
            kotlinVersion = "2.5.20",
            kotlinLanguageVersion = optional("2.5"),
            hostName = optional("host"),
            finishTime = 3,
            compilerArguments = listOf("-Xfoo=<\"bar\">"),
            nonIncrementalAttributes = setOf(BuildAttribute.NO_BUILD_HISTORY),
            buildTimesMetrics = mapOf(JPS_ITERATION to 5L),
            performanceMetrics = emptyMap(),
            gcTimeMetrics = optional(mapOf("G1" to 6L)),
            gcCountMetrics = optional(mapOf("G1" to 7L)),
            type = "JPS_DATA",
            fromKotlinPlugin = optional(true),
            compiledSources = listOf("b.kt"),
            skipMessage = optional("skipped"),
            icLogLines = listOf("log"),
        )
    }
}
