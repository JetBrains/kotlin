/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.report.metrics

import java.io.Serializable

/**
 * A single measurement of a [BuildTimeMetric].
 *
 * [startTimeMs] is the moment (measured by [System.currentTimeMillis]) when the measurement was started.
 * It is `null` when the start time is unknown or when the measurement is an aggregation of several measurements.
 */
data class BuildTimeMeasurement(
    val startTimeMs: Long?,
    val durationNs: Long,
) : Serializable {
    companion object {
        const val serialVersionUID = 0L
    }
}

class BuildTimes<T : BuildTimeMetric>() : Serializable {
    private val measurements: HashMap<T, MutableList<BuildTimeMeasurement>> = HashMap()

    /**
     * Total time of all measurements per metric
     */
    private val buildTimesNs = HashMap<T, Long>()

    private constructor(buildTimeNs: Map<T, Long>) : this() {
        this.buildTimesNs.putAll(buildTimeNs)
    }

    /**
     * Adds all measurements of [other] as separate measurements, without summing them up.
     */
    fun addAll(other: BuildTimes<out T>) {
        for ([buildTime, otherMeasurements] in other.measurements) {
            measurements.getOrPut(buildTime) { ArrayList() }.addAll(otherMeasurements)
        }
        for ([buildTime, timeNs] in other.buildTimesNs) {
            buildTimesNs[buildTime] = buildTimesNs.getOrDefault(buildTime, 0) + timeNs
        }
    }

    fun addTimeNs(buildTime: T, timeNs: Long, startTimeMs: Long? = null) {
        buildTimesNs[buildTime] = buildTimesNs.getOrDefault(buildTime, 0) + timeNs
        measurements.getOrPut(buildTime) { ArrayList() }.add(BuildTimeMeasurement(startTimeMs, timeNs))
    }

    fun addTimeMs(buildTime: T, timeMs: Long, startTimeMs: Long? = null) = addTimeNs(buildTime, timeMs * 1_000_000, startTimeMs)

    fun measurements(): Map<T, List<BuildTimeMeasurement>> = HashMap(measurements)

    /**
     * Total time in milliseconds of all measurements per metric.
     */
    fun buildTimesMapMs(): Map<T, Long> = buildTimesNs.mapValues { it.value / 1_000_000 }

    companion object {
        const val serialVersionUID = 1L

        fun <T : BuildTimeMetric> aggregate(buildTimes: Iterable<BuildTimes<out T>>): BuildTimes<T> {
            val totalTimesNs = HashMap<T, Long>()
            for (times in buildTimes) {
                for ([buildTime, timeNs] in times.buildTimesNs) {
                    totalTimesNs[buildTime] = totalTimesNs.getOrDefault(buildTime, 0) + timeNs
                }
            }
            return BuildTimes(totalTimesNs)
        }
    }
}
