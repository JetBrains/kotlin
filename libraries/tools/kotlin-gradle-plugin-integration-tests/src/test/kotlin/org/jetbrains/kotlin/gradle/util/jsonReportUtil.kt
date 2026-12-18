/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.gradle.util

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.statistics.StatTag
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.nio.file.Path
import kotlin.io.path.readText

private val reportJson = Json { ignoreUnknownKeys = true }

/** The parts of the JSON build report that the tests check. */
@Serializable
internal class JsonBuildReport(
    val buildOperationRecord: List<JsonBuildOperationRecord>,
    val aggregatedMetrics: JsonBuildMetrics,
)

@Serializable
internal class JsonBuildOperationRecord(
    val path: String,
    val buildMetrics: JsonBuildMetrics,
    val kotlinLanguageVersion: KotlinVersion? = null,
)

@Serializable
internal class JsonBuildMetrics(
    private val buildTimes: BuildTimes,
    private val buildPerformanceMetrics: PerformanceMetrics,
) {
    val timeMetrics: Set<JsonMetric> get() = buildTimes.buildTimesNs.keys
    val performanceMetrics: Set<JsonMetric> get() = buildPerformanceMetrics.myBuildMetrics.keys

    @Serializable
    class BuildTimes(
        @Serializable(with = MetricValuesSerializer::class)
        val buildTimesNs: Map<JsonMetric, Long>,
    )

    @Serializable
    class PerformanceMetrics(
        @Serializable(with = MetricValuesSerializer::class)
        val myBuildMetrics: Map<JsonMetric, Long>,
    )
}

@Serializable
internal data class JsonMetric(
    val name: String,
    val readableString: String,
    val type: String,
    val parent: JsonMetric? = null,
)

internal fun BuildPerformanceMetric.toJsonMetric(): JsonMetric = JsonMetric(name, readableString, type.name, parent?.toJsonMetric())

/** The parts of the task data sent by the HTTP build report that the tests check. */
@Serializable
internal class HttpTaskReport(
    val type: String,
    val taskName: String,
    val tags: Set<StatTag>,
    val nonIncrementalAttributes: Set<String>,
    val compilerArguments: List<String>,
    val kotlinVersion: String,
    @Serializable(with = MetricValuesSerializer::class)
    val buildTimesMetrics: Map<JsonMetric, Long>,
    @Serializable(with = MetricValuesSerializer::class)
    val performanceMetrics: Map<JsonMetric, Long>,
)

/** The parts of the build finish data sent by the HTTP build report that the tests check. */
@Serializable
internal class HttpBuildReport(
    val type: String,
    val startParameters: StartParameters,
    val gitBranch: String,
) {
    @Serializable
    class StartParameters(val tasks: List<String>)
}

/** Metric values are an array of `[metric, value]` pairs, or an empty object if there are none. */
internal object MetricValuesSerializer : KSerializer<Map<JsonMetric, Long>> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun deserialize(decoder: Decoder): Map<JsonMetric, Long> {
        decoder as JsonDecoder
        return when (val element = decoder.decodeJsonElement()) {
            is JsonArray -> element.associate {
                val pair = it.jsonArray
                check(pair.size == 2) { "Expected a metric and its value, but got $pair" }
                decoder.json.decodeFromJsonElement(JsonMetric.serializer(), pair[0]) to pair[1].jsonPrimitive.long
            }
            JsonObject(emptyMap()) -> emptyMap()
            else -> error("Unexpected metric values: $element")
        }
    }

    override fun serialize(encoder: Encoder, value: Map<JsonMetric, Long>) = error("The tests only read reports")
}

internal fun readJsonReport(jsonReport: Path): JsonBuildReport = reportJson.decodeFromString(jsonReport.readText())

internal fun readHttpTaskReport(text: String): HttpTaskReport = reportJson.decodeFromString(text)

internal fun readHttpBuildReport(text: String): HttpBuildReport = reportJson.decodeFromString(text)
