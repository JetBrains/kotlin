/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.report.metrics

import java.io.Serializable

class BuildTimes<T : BuildTimeMetric> : Serializable {
    private val buildTimesNs = HashMap<T, Long>()

    fun addAll(other: BuildTimes<out T>) {
        for ([buildTime, timeNs] in other.buildTimesNs) {
            addTimeNs(buildTime, timeNs)
        }
    }

    fun addTimeNs(buildTime: T, timeNs: Long) {
        buildTimesNs[buildTime] = buildTimesNs.getOrDefault(buildTime, 0) + timeNs
    }

    fun addTimeMs(buildTime: T, timeMs: Long) = addTimeNs(buildTime, timeMs * 1_000_000)

    fun buildTimesMapMs(): Map<T, Long> = buildTimesNs.mapValues { it.value / 1_000_000 }

    /** Exact values for the JSON build report. [buildTimesMapMs] rounds them down to milliseconds. */
    fun buildTimesMapNs(): Map<T, Long> = buildTimesNs

    companion object {
        const val serialVersionUID = 1L
    }
}
