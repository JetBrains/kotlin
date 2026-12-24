/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jps.statistic

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric

/**
 * Encodes the data of the HTTP build report.
 *
 * External tools read the reports, so absent values are omitted and metric values are written as `[metric, value]` pairs,
 * as in the reports of the Kotlin Gradle plugin.
 *
 * The serialization runtime comes from the IDE and can be older than the one used here for compilation.
 * Use only the basic API to build JSON elements and no generated serializers.
 */
internal fun encodeJpsReportToJson(data: Any): String {
    check(data is JpsCompileStatisticsData) { "Unexpected build report data: ${data::class.java.name}" }
    return data.toJson().toString()
}

private fun JpsCompileStatisticsData.toJson(): JsonObject = buildJsonObject {
    putIfPresent("projectName", getProjectName()?.let(::JsonPrimitive))
    putIfPresent("label", getLabel()?.let(::JsonPrimitive))
    put("taskName", getTaskName())
    putIfPresent("taskResult", getTaskResult()?.let(::JsonPrimitive))
    put("startTimeMs", getStartTimeMs())
    put("durationMs", getDurationMs())
    put("tags", getTags().map { it.name }.toJson())
    put("changes", getChanges().toJson())
    put("buildUuid", getBuildUuid())
    put("kotlinVersion", getKotlinVersion())
    putIfPresent("kotlinLanguageVersion", getKotlinLanguageVersion()?.let(::JsonPrimitive))
    putIfPresent("hostName", getHostName()?.let(::JsonPrimitive))
    put("finishTime", getFinishTime())
    put("compilerArguments", getCompilerArguments().toJson())
    put("nonIncrementalAttributes", getNonIncrementalAttributes().map { it.name }.toJson())
    put("buildTimesMetrics", metricValuesToJson(getBuildTimesMetrics()))
    put("performanceMetrics", metricValuesToJson(getPerformanceMetrics()))
    putIfPresent("gcTimeMetrics", getGcTimeMetrics()?.toJson())
    putIfPresent("gcCountMetrics", getGcCountMetrics()?.toJson())
    put("type", getType())
    putIfPresent("fromKotlinPlugin", getFromKotlinPlugin()?.let(::JsonPrimitive))
    put("compiledSources", getCompiledSources().toJson())
    putIfPresent("skipMessage", getSkipMessage()?.let(::JsonPrimitive))
    put("icLogLines", getIcLogLines().toJson())
}

private fun JsonObjectBuilder.putIfPresent(key: String, value: JsonElement?) {
    if (value != null) put(key, value)
}

private fun List<String>.toJson(): JsonArray = JsonArray(map { JsonPrimitive(it) })

private fun Map<String, Long>.toJson(): JsonObject = JsonObject(mapValues { JsonPrimitive(it.value) })

/** An array of `[metric, value]` pairs, or an empty object if there are none. */
private fun metricValuesToJson(values: Map<out BuildPerformanceMetric, Long>): JsonElement =
    if (values.isEmpty()) {
        JsonObject(emptyMap())
    } else {
        JsonArray(values.map { JsonArray(listOf(it.key.toJson(), JsonPrimitive(it.value))) })
    }

private fun BuildPerformanceMetric.toJson(): JsonObject = buildJsonObject {
    put("name", name)
    put("readableString", readableString)
    put("type", type.name)
    putIfPresent("parent", parent?.toJson())
}
