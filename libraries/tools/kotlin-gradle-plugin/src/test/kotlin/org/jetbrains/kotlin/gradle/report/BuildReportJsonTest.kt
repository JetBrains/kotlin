/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.statistics.BuildFinishStatisticsData
import org.jetbrains.kotlin.build.report.statistics.BuildStartParameters
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.build.report.statistics.json.buildExecutionDataGson
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import org.jetbrains.kotlin.gradle.report.data.BuildExecutionData
import org.jetbrains.kotlin.gradle.report.data.BuildOperationRecord
import org.jetbrains.kotlin.gradle.report.data.GradleCompileStatisticsData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** External tools read the reports, so the format must stay the one Gson produced. */
class BuildReportJsonTest {

    @Test
    fun `build execution data`() {
        assertSameAsGson(
            BuildExecutionData(
                metrics = getAllMetrics(),
                startParameters = startParameters,
                failureMessages = listOf("""<a href="x">'failed' & more</a>""", null, "line\nbreak \u2028 Привет"),
                buildOperationRecord = listOf(
                    taskRecord(SourcesChanges.Known(listOf(File("src/a.kt"), File("/abs/b.kt")), listOf(File("c.kt")))),
                    taskRecord(SourcesChanges.Known(emptyList(), emptyList())),
                    taskRecord(SourcesChanges.Unknown),
                    taskRecord(SourcesChanges.ToBeCalculated),
                    TaskRecord(":empty", "com.example.Task", 0, 0, BuildMetrics(), false, "skipped", emptyList(), null),
                    OtherRecord(":configuration", "", true, 1, 2, filledMetrics(), true, null, listOf("log")),
                ),
            )
        )
    }

    @Test
    fun `task data`() {
        val metrics = filledMetrics()
        assertSameAsGson(
            GradleCompileStatisticsData(
                projectName = "project",
                label = "label",
                taskName = ":compileKotlin",
                taskResult = "SUCCESS",
                startTimeMs = 1,
                durationMs = 2,
                tags = setOf(StatTag.INCREMENTAL, StatTag.KOTLIN_2),
                changes = listOf("a.kt"),
                buildUuid = "uuid",
                kotlinVersion = "2.5.20",
                kotlinLanguageVersion = "2.5",
                hostName = "host",
                finishTime = 3,
                compilerArguments = listOf("-Xfoo=<bar>"),
                nonIncrementalAttributes = setOf(BuildAttribute.NO_BUILD_HISTORY),
                buildTimesMetrics = metrics.buildTimes.buildTimesMapMs(),
                performanceMetrics = metrics.buildPerformanceMetrics.asMap(),
                gcTimeMetrics = mapOf("G1" to 4L),
                gcCountMetrics = mapOf("G1" to 5L),
                type = "CUSTOM_TYPE",
                fromKotlinPlugin = true,
                compiledSources = listOf("b.kt"),
                skipMessage = "skipped",
                icLogLines = listOf("log"),
            )
        )
    }

    @Test
    fun `task data without optional values`() {
        assertSameAsGson(
            GradleCompileStatisticsData(
                projectName = null,
                label = null,
                taskName = ":compileKotlin",
                taskResult = null,
                startTimeMs = 1,
                durationMs = 2,
                tags = emptySet(),
                changes = emptyList(),
                kotlinVersion = "2.5.20",
                kotlinLanguageVersion = null,
                hostName = null,
                finishTime = 3,
                compilerArguments = emptyList(),
                nonIncrementalAttributes = emptySet(),
                buildTimesMetrics = emptyMap(),
                performanceMetrics = emptyMap(),
                gcTimeMetrics = null,
                gcCountMetrics = null,
                fromKotlinPlugin = null,
                skipMessage = null,
                icLogLines = emptyList(),
            )
        )
    }

    @Test
    fun `build finish data`() {
        for (optional in listOf("value", null)) {
            assertSameAsGson(
                BuildFinishStatisticsData(
                    projectName = "project",
                    startParameters = startParameters.copy(currentDir = optional),
                    buildUuid = "uuid",
                    label = optional,
                    totalTime = 1,
                    finishTime = 2,
                    hostName = optional,
                    tags = setOf(StatTag.BUILD_CACHE),
                    gitBranch = "master",
                )
            )
        }
    }

    private fun assertSameAsGson(data: Any) {
        @Suppress("DEPRECATION")
        val expected = buildExecutionDataGson.toJson(data)
        assertEquals(
            KgpJson.default.parseToJsonElement(expected),
            KgpJson.default.parseToJsonElement(encodeBuildReportToJson(data)),
        )
    }

    private val startParameters = BuildStartParameters(
        tasks = listOf("assemble"),
        excludedTasks = setOf("test"),
        currentDir = "/dir",
        projectProperties = listOf("a=b"),
        systemProperties = listOf("c=d"),
    )

    private val customMetric =
        CustomBuildTimeMetric.createIfDoesNotExistAndReturn("child", CustomBuildTimeMetric.createIfDoesNotExistAndReturn("parent"))

    private fun filledMetrics() = BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>().apply {
        buildTimes.addTimeNs(customMetric, 1_234_567)
        buildTimes.addTimeNs(RUN_ENTRY_POINT, 42)
        buildPerformanceMetrics.addLong(KlibSizeMetric.createIfDoesNotExistAndReturn("${KlibSizeMetric.ROOT_METRIC_NAME}/ir"), 7)
        buildAttributes.add(BuildAttribute.NO_BUILD_HISTORY, 2)
        gcMetrics.add("G1", GcMetric(3, 4))
    }

    private fun taskRecord(changes: SourcesChanges) = TaskRecord(
        path = ":compileKotlin",
        classFqName = "org.jetbrains.kotlin.gradle.tasks.KotlinCompile",
        startTimeMs = 1,
        totalTimeMs = 2,
        buildMetrics = filledMetrics(),
        didWork = true,
        skipMessage = null,
        icLogLines = listOf("log 1", "log 2"),
        kotlinLanguageVersion = KotlinVersion.V2_5,
        changedFiles = changes,
        compilerArguments = arrayOf("-Xfoo", "bar"),
        statTags = setOf(StatTag.INCREMENTAL),
    )

    private class OtherRecord(
        override val path: String,
        override val classFqName: String,
        override val isFromKotlinPlugin: Boolean,
        override val startTimeMs: Long,
        override val totalTimeMs: Long,
        override val buildMetrics: BuildMetrics<BuildTimeMetric, BuildPerformanceMetric>,
        override val didWork: Boolean,
        override val skipMessage: String?,
        override val icLogLines: List<String>,
    ) : BuildOperationRecord
}
