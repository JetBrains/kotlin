/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.report.statistics.json

import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer
import org.jetbrains.kotlin.build.report.metrics.BuildPerformanceMetric
import org.jetbrains.kotlin.build.report.metrics.BuildTimeMetric
import org.jetbrains.kotlin.build.report.metrics.CustomBuildTimeMetric
import org.jetbrains.kotlin.build.report.metrics.KlibSizeMetric
import org.jetbrains.kotlin.build.report.metrics.allBuildTimeMetrics
import org.jetbrains.kotlin.build.report.metrics.getAllMetrics
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import java.io.File
import java.lang.reflect.Type

private fun BuildPerformanceMetric.matches(metricName: String, parentMetricName: String?): Boolean {
    return if (this is CustomBuildTimeMetric) {
        this.name == metricName && this.parent?.name == parentMetricName
    } else {
        this.name == metricName
    }
}

@Deprecated("Declare your own Gson instance to read build reports. Scheduled for removal in Kotlin 2.7.")
val buildExecutionDataGson = GsonBuilder()
    .enableComplexMapKeySerialization()
    .registerTypeAdapter(File::class.java, object : JsonSerializer<File> {
        override fun serialize(src: File?, typeOfSrc: Type?, context: JsonSerializationContext?): JsonElement {
            return src?.path?.let { JsonPrimitive(it) } ?: JsonNull.INSTANCE
        }
    })
    .registerTypeAdapter(File::class.java, object : JsonDeserializer<File> {
        override fun deserialize(json: JsonElement?, typeOfT: Type?, context: JsonDeserializationContext?): File? {
            val path = context?.deserialize<String>(json, String::class.java)
            return path?.let { File(it) }
        }
    })
    .registerTypeAdapter(KotlinVersion::class.java, object : JsonSerializer<KotlinVersion> {
        // Keep the old KGP enum names in reports, like 'KOTLIN_2_5'
        override fun serialize(src: KotlinVersion, typeOfSrc: Type?, context: JsonSerializationContext?): JsonElement =
            JsonPrimitive("KOTLIN_" + src.stringValue.replace('.', '_'))
    })
    .registerTypeAdapter(BuildPerformanceMetric::class.java, object : JsonDeserializer<BuildPerformanceMetric> {
        override fun deserialize(
            json: JsonElement?,
            typeOfT: Type?,
            context: JsonDeserializationContext?,
        ): BuildPerformanceMetric? {
            val metricName = json?.asJsonObject["name"]?.let { context?.deserialize<String>(it, String::class.java) } ?: return null
            val parentMetricName =
                json.asJsonObject["parent"]?.asJsonObject["name"]?.let { context?.deserialize<String>(it, String::class.java) }

            val metric = getAllMetrics().firstOrNull { it.matches(metricName, parentMetricName) }
            if (metric != null) return metric

            if (metricName.startsWith(KlibSizeMetric.ROOT_METRIC_NAME)) {
                return KlibSizeMetric.createIfDoesNotExistAndReturn(metricName)
            }

            val parentMetric = allBuildTimeMetrics.firstOrNull { it.name == parentMetricName }

            return CustomBuildTimeMetric.createIfDoesNotExistAndReturn(name = metricName, parentMetric)
        }

    }).registerTypeAdapter(BuildTimeMetric::class.java, object : JsonDeserializer<BuildTimeMetric> {
        override fun deserialize(
            json: JsonElement?,
            typeOfT: Type?,
            context: JsonDeserializationContext?,
        ): BuildTimeMetric? {
            val metricName = json?.asJsonObject["name"]?.let { context?.deserialize<String>(it, String::class.java) } ?: return null
            val parentMetricName =
                json.asJsonObject["parent"]?.asJsonObject["name"]?.let { context?.deserialize<String>(it, String::class.java) }
            val metric = allBuildTimeMetrics.firstOrNull { it.matches(metricName, parentMetricName) }
            if (metric != null) return metric

            val parentMetric = allBuildTimeMetrics.firstOrNull { it.name == parentMetricName }

            return CustomBuildTimeMetric.createIfDoesNotExistAndReturn(name = metricName, parentMetric)
        }
    })
    .create()

/** Used by JPS, which gets Gson from the IntelliJ Platform. KGP passes its own encoder. */
@Suppress("DEPRECATION")
internal val gsonReportEncoder: (Any) -> String = { buildExecutionDataGson.toJson(it) }
