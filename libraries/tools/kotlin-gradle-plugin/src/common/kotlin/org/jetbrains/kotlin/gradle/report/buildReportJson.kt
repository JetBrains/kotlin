/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import org.jetbrains.kotlin.build.report.metrics.BuildMetrics
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.statistics.BuildFinishStatisticsData
import org.jetbrains.kotlin.build.report.statistics.BuildStartParameters
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import org.jetbrains.kotlin.gradle.report.data.BuildExecutionData
import org.jetbrains.kotlin.gradle.report.data.BuildOperationRecord
import org.jetbrains.kotlin.gradle.report.data.GradleCompileStatisticsData

/**
 * Encodes the data of the JSON and HTTP build reports.
 *
 * External tools read these reports, so the format is the one Gson produced from the private fields of the report classes.
 * That is where property names such as `myBuildMetrics` come from.
 */
internal fun encodeBuildReportToJson(data: Any): String = when (data) {
    is BuildExecutionData -> KgpJson.default.encodeToString(BuildExecutionDataJson.serializer(), data.toJson())
    is GradleCompileStatisticsData -> KgpJson.default.encodeToString(CompileStatisticsDataJson.serializer(), data.toJson())
    is BuildFinishStatisticsData -> KgpJson.default.encodeToString(BuildFinishStatisticsDataJson.serializer(), data.toJson())
    else -> error("Unexpected build report data: ${data::class.java.name}")
}

@Serializable
private class BuildExecutionDataJson(
    val metrics: List<MetricJson>,
    val startParameters: BuildStartParametersJson,
    val failureMessages: List<String?>,
    val buildOperationRecord: List<BuildOperationRecordJson>,
    val aggregatedMetrics: BuildMetricsJson,
)

@Serializable
private class BuildStartParametersJson(
    val tasks: List<String>,
    val excludedTasks: Set<String>,
    val currentDir: String?,
    val projectProperties: List<String>,
    val systemProperties: List<String>,
)

/** The properties after [icLogLines] are only present for a [TaskRecord]. */
@Serializable
private class BuildOperationRecordJson(
    val path: String,
    val classFqName: String,
    val isFromKotlinPlugin: Boolean,
    val startTimeMs: Long,
    val totalTimeMs: Long,
    val buildMetrics: BuildMetricsJson,
    val didWork: Boolean,
    val skipMessage: String?,
    val icLogLines: List<String>,
    val kotlinLanguageVersion: String?,
    val changedFiles: SourcesChangesJson?,
    val compilerArguments: List<String>?,
    val statTags: List<String>?,
)

/** Both properties are absent unless the changes are [SourcesChanges.Known]. */
@Serializable
private class SourcesChangesJson(
    val modifiedFiles: List<String>?,
    val removedFiles: List<String>?,
)

@Serializable
private class BuildMetricsJson(
    val buildTimes: BuildTimesJson,
    val buildPerformanceMetrics: BuildPerformanceMetricsJson,
    val buildAttributes: BuildAttributesJson,
    val gcMetrics: GcMetricsJson,
)

@Serializable
private class BuildTimesJson(
    @Serializable(with = MetricValuesSerializer::class)
    val buildTimesNs: Map<MetricJson, Long>,
)

@Serializable
private class BuildPerformanceMetricsJson(
    @Serializable(with = MetricValuesSerializer::class)
    val myBuildMetrics: Map<MetricJson, Long>,
)

@Serializable
private class BuildAttributesJson(val myAttributes: Map<String, Int>)

@Serializable
private class GcMetricsJson(val myGcMetrics: Map<String, GcMetricJson>)

@Serializable
private class GcMetricJson(val time: Long, val count: Long)

@Serializable
private class MetricJson(
    val name: String,
    val readableString: String,
    val type: String,
    val parent: MetricJson?,
)

@Serializable
private class CompileStatisticsDataJson(
    val projectName: String?,
    val label: String?,
    val taskName: String,
    val taskResult: String?,
    val startTimeMs: Long,
    val durationMs: Long,
    val tags: List<String>,
    val changes: List<String>,
    val buildUuid: String,
    val kotlinVersion: String,
    val kotlinLanguageVersion: String?,
    val hostName: String?,
    val finishTime: Long,
    val compilerArguments: List<String>,
    val nonIncrementalAttributes: List<String>,
    @Serializable(with = MetricValuesSerializer::class)
    val buildTimesMetrics: Map<MetricJson, Long>,
    @Serializable(with = MetricValuesSerializer::class)
    val performanceMetrics: Map<MetricJson, Long>,
    val gcTimeMetrics: Map<String, Long>?,
    val gcCountMetrics: Map<String, Long>?,
    val type: String,
    val fromKotlinPlugin: Boolean?,
    val compiledSources: List<String>,
    val skipMessage: String?,
    val icLogLines: List<String>,
)

@Serializable
private class BuildFinishStatisticsDataJson(
    val projectName: String,
    val startParameters: BuildStartParametersJson,
    val buildUuid: String,
    val label: String?,
    val totalTime: Long,
    val type: String,
    val finishTime: Long,
    val timestamp: String,
    val hostName: String?,
    val tags: List<String>,
    val gitBranch: String,
)

/**
 * Writes metric values as an array of `[metric, value]` pairs, or as an empty object if there are none.
 * This is how Gson writes a map with complex keys. `Json.allowStructuredMapKeys` uses a flat array instead.
 */
private object MetricValuesSerializer : KSerializer<Map<MetricJson, Long>> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun serialize(encoder: Encoder, value: Map<MetricJson, Long>) {
        encoder as JsonEncoder
        encoder.encodeJsonElement(
            if (value.isEmpty()) {
                JsonObject(emptyMap())
            } else {
                buildJsonArray {
                    for (entry in value) {
                        add(buildJsonArray {
                            add(encoder.json.encodeToJsonElement(MetricJson.serializer(), entry.key))
                            add(JsonPrimitive(entry.value))
                        })
                    }
                }
            }
        )
    }

    override fun deserialize(decoder: Decoder): Map<MetricJson, Long> =
        throw SerializationException("Reading build reports is not supported")
}

private fun BuildExecutionData.toJson() = BuildExecutionDataJson(
    metrics = metrics.map { it.toJson() },
    startParameters = startParameters.toJson(),
    failureMessages = failureMessages,
    buildOperationRecord = buildOperationRecord.map { it.toJson() },
    aggregatedMetrics = aggregatedMetrics.toJson(),
)

private fun BuildStartParameters.toJson() = BuildStartParametersJson(
    tasks = tasks,
    excludedTasks = excludedTasks,
    currentDir = currentDir,
    projectProperties = projectProperties,
    systemProperties = systemProperties,
)

private fun BuildOperationRecord.toJson(): BuildOperationRecordJson {
    val taskRecord = this as? TaskRecord
    return BuildOperationRecordJson(
        path = path,
        classFqName = classFqName,
        isFromKotlinPlugin = isFromKotlinPlugin,
        startTimeMs = startTimeMs,
        totalTimeMs = totalTimeMs,
        buildMetrics = buildMetrics.toJson(),
        didWork = didWork,
        skipMessage = skipMessage,
        icLogLines = icLogLines,
        kotlinLanguageVersion = taskRecord?.kotlinLanguageVersion?.toJson(),
        changedFiles = taskRecord?.changedFiles?.toJson(),
        compilerArguments = taskRecord?.compilerArguments?.asList(),
        statTags = taskRecord?.statTags?.map { it.name },
    )
}

/** Keeps the old KGP enum names in reports, like `KOTLIN_2_5`. */
private fun KotlinVersion.toJson(): String = "KOTLIN_" + stringValue.replace('.', '_')

private fun SourcesChanges.toJson(): SourcesChangesJson {
    val known = this as? SourcesChanges.Known
    return SourcesChangesJson(
        modifiedFiles = known?.modifiedFiles?.map { it.path },
        removedFiles = known?.removedFiles?.map { it.path },
    )
}

private fun BuildMetrics<*, *>.toJson() = BuildMetricsJson(
    buildTimes = BuildTimesJson(buildTimes.buildTimesMapNs().toJson()),
    buildPerformanceMetrics = BuildPerformanceMetricsJson(buildPerformanceMetrics.asMap().toJson()),
    buildAttributes = BuildAttributesJson(buildAttributes.asMap().mapKeys { it.key.name }),
    gcMetrics = GcMetricsJson(gcMetrics.asMap().mapValues { GcMetricJson(it.value.time, it.value.count) }),
)

private fun Map<out BuildPerformanceMetric, Long>.toJson(): Map<MetricJson, Long> = mapKeys { it.key.toJson() }

private fun BuildPerformanceMetric.toJson(): MetricJson = MetricJson(
    name = name,
    readableString = readableString,
    type = type.name,
    parent = parent?.toJson(),
)

private fun GradleCompileStatisticsData.toJson() = CompileStatisticsDataJson(
    projectName = getProjectName(),
    label = getLabel(),
    taskName = getTaskName(),
    taskResult = getTaskResult(),
    startTimeMs = getStartTimeMs(),
    durationMs = getDurationMs(),
    tags = getTags().map { it.name },
    changes = getChanges(),
    buildUuid = getBuildUuid(),
    kotlinVersion = getKotlinVersion(),
    kotlinLanguageVersion = getKotlinLanguageVersion(),
    hostName = getHostName(),
    finishTime = getFinishTime(),
    compilerArguments = getCompilerArguments(),
    nonIncrementalAttributes = getNonIncrementalAttributes().map { it.name },
    buildTimesMetrics = getBuildTimesMetrics().toJson(),
    performanceMetrics = getPerformanceMetrics().toJson(),
    gcTimeMetrics = getGcTimeMetrics(),
    gcCountMetrics = getGcCountMetrics(),
    type = getType(),
    fromKotlinPlugin = getFromKotlinPlugin(),
    compiledSources = getCompiledSources(),
    skipMessage = getSkipMessage(),
    icLogLines = getIcLogLines(),
)

private fun BuildFinishStatisticsData.toJson() = BuildFinishStatisticsDataJson(
    projectName = projectName,
    startParameters = startParameters.toJson(),
    buildUuid = buildUuid,
    label = label,
    totalTime = totalTime,
    type = type,
    finishTime = finishTime,
    timestamp = timestamp,
    hostName = hostName,
    tags = tags.map { it.name },
    gitBranch = gitBranch,
)
