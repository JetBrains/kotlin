/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.report

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.gradle.api.logging.Logging
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Metrics measured in a Gradle worker with process isolation, which can't reach [BuildMetricsService]. The worker writes
 * them to the file from [registerWorkerBuildMetrics], and the service reads it when the task finishes.
 *
 * Holds only names and numbers, because `kotlin-build-statistics` may be missing from the worker classpath. Don't use
 * its classes here.
 */
internal class WorkerBuildMetrics {
    private val values = LinkedHashMap<String, Long>()

    fun add(name: String, value: Long) {
        values[name] = (values[name] ?: 0) + value
    }

    /** Adds the duration of [block] in nanoseconds, also when it throws. */
    inline fun <T> measure(name: String, block: () -> T): T {
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            add(name, System.nanoTime() - start)
        }
    }

    /** Replaces [file] in one step, so a worker killed while writing doesn't leave a part of it. */
    fun writeTo(file: File) {
        val directory = file.absoluteFile.parentFile.toPath()
        Files.createDirectories(directory)
        val temporaryFile = Files.createTempFile(directory, file.name, null)
        try {
            Files.write(temporaryFile, KgpJson.default.encodeToString(serializer, values).toByteArray())
            Files.move(temporaryFile, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporaryFile)
        }
    }

    companion object {
        private val serializer = MapSerializer(String.serializer(), Long.serializer())

        fun readFrom(file: File): Map<String, Long> = KgpJson.default.decodeFromString(serializer, file.readText())
    }
}

/**
 * Runs [block] and writes the metrics it collects to [metricsFile], also when it throws. Writes nothing if [metricsFile]
 * is `null`. A failure to write is only logged: it must not fail the work or hide its exception.
 */
internal inline fun <T> withWorkerBuildMetrics(metricsFile: File?, block: (WorkerBuildMetrics) -> T): T {
    val metrics = WorkerBuildMetrics()
    try {
        return block(metrics)
    } finally {
        if (metricsFile != null) writeOrWarn(metrics, metricsFile)
    }
}

private fun writeOrWarn(metrics: WorkerBuildMetrics, metricsFile: File) {
    try {
        metrics.writeTo(metricsFile)
    } catch (e: IOException) {
        Logging.getLogger(WorkerBuildMetrics::class.java).warn("Could not write build metrics to $metricsFile", e)
    }
}
