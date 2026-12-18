/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.jetbrains.kotlin.build.report.metrics.*
import org.jetbrains.kotlin.build.report.statistics.BuildFinishStatisticsData
import org.jetbrains.kotlin.build.report.statistics.BuildStartParameters
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import org.jetbrains.kotlin.gradle.report.data.BuildExecutionData
import org.jetbrains.kotlin.gradle.report.data.BuildOperationRecord
import org.jetbrains.kotlin.gradle.report.data.GradleCompileStatisticsData
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** External tools read the reports, so the format must stay compatible. Gson wrote the expected values before it was replaced. */
class BuildReportJsonTest {

    @Test
    fun `build execution data`() {
        assertJson(
            readJson("buildExecutionData"),
            BuildExecutionData(
                metrics = listOf(customMetric),
                startParameters = startParameters,
                failureMessages = listOf("""<a href="x">'failed' & more</a>""", null, "line\nbreak \u2028 Привет"),
                buildOperationRecord = listOf(
                    taskRecord(SourcesChanges.Known(listOf(File("a.kt"), File("b.kt")), listOf(File("c.kt")))),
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
        val expected = readJson("taskData")
        assertJson(expected, taskData(withOptionalValues = true))
        assertJson(
            expected.without(
                "projectName", "label", "taskResult", "kotlinLanguageVersion", "hostName",
                "gcTimeMetrics", "gcCountMetrics", "fromKotlinPlugin", "skipMessage",
            ),
            taskData(withOptionalValues = false),
        )
    }

    @Test
    fun `build finish data`() {
        val startParameters = """
            "tasks": ["assemble"], "excludedTasks": ["test"], "projectProperties": ["a=b"], "systemProperties": ["c=d"]
        """
        val requiredValues = """
            "projectName": "project", "buildUuid": "uuid", "totalTime": 1, "type": "BUILD_DATA", "finishTime": 2,
            "timestamp": "1970-01-01T00:00:00", "tags": ["BUILD_CACHE"], "gitBranch": "master"
        """
        assertJson(
            parseJson("""{ $requiredValues, "startParameters": { $startParameters, "currentDir": "/dir" }, "label": "label", "hostName": "host" }"""),
            buildFinishData(withOptionalValues = true),
        )
        assertJson(
            parseJson("""{ $requiredValues, "startParameters": { $startParameters } }"""),
            buildFinishData(withOptionalValues = false),
        )
    }

    private fun assertJson(expected: JsonObject, data: Any) {
        assertEquals(expected, parseJson(encodeBuildReportToJson(data)))
    }

    private fun readJson(name: String): JsonObject = parseJson(javaClass.getResource("/buildReport/$name.json")!!.readText())

    private fun parseJson(text: String): JsonObject = KgpJson.default.parseToJsonElement(text).jsonObject

    private fun JsonObject.without(vararg keys: String) = JsonObject(this - keys.toSet())

    private fun taskData(withOptionalValues: Boolean): GradleCompileStatisticsData {
        fun <T> optional(value: T): T? = value.takeIf { withOptionalValues }
        val metrics = filledMetrics()
        return GradleCompileStatisticsData(
            projectName = optional("project"),
            label = optional("label"),
            taskName = ":compileKotlin",
            taskResult = optional("SUCCESS"),
            startTimeMs = 1,
            durationMs = 2,
            tags = setOf(StatTag.INCREMENTAL, StatTag.KOTLIN_2),
            changes = listOf("a.kt"),
            buildUuid = "uuid",
            kotlinVersion = "2.5.20",
            kotlinLanguageVersion = optional("2.5"),
            hostName = optional("host"),
            finishTime = 3,
            compilerArguments = listOf("-Xfoo=<bar>"),
            nonIncrementalAttributes = setOf(BuildAttribute.NO_BUILD_HISTORY),
            buildTimesMetrics = metrics.buildTimes.buildTimesMapMs(),
            performanceMetrics = metrics.buildPerformanceMetrics.asMap(),
            gcTimeMetrics = optional(mapOf("G1" to 4L)),
            gcCountMetrics = optional(mapOf("G1" to 5L)),
            type = "CUSTOM_TYPE",
            fromKotlinPlugin = optional(true),
            compiledSources = listOf("b.kt"),
            skipMessage = optional("skipped"),
            icLogLines = listOf("log"),
        )
    }

    private fun buildFinishData(withOptionalValues: Boolean) = BuildFinishStatisticsData(
        projectName = "project",
        startParameters = startParameters.copy(currentDir = "/dir".takeIf { withOptionalValues }),
        buildUuid = "uuid",
        label = "label".takeIf { withOptionalValues },
        totalTime = 1,
        finishTime = 2,
        hostName = "host".takeIf { withOptionalValues },
        tags = setOf(StatTag.BUILD_CACHE),
        gitBranch = "master",
    )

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
