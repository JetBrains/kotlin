/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.ExperimentalStdlibApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.native.runtime.GC

// Read on the display-link thread. Scene and frame identify the observation.
// A collection may span multiple frames or finish before the next poll.
// Use CLOCK_MONOTONIC_RAW for frame timestamps on Darwin to align the clocks.
class CollectionProbe {
    // GC.lastGCInfo materializes a snapshot. Retain only primitive fields so
    // old snapshots and their maps don't grow the live set during the run.
    private var data = LongArray(256 * FIELDS)
    private var used = 0
    private var lastEpoch = 0L

    fun sample(scene: Int, frame: Int) {
        val info = GC.lastGCInfo ?: return
        if (info.epoch <= lastEpoch) return

        if (used == data.size) data = data.copyOf(data.size * 2)
        val secondStart = info.secondPauseStartTimeNs ?: 0L
        var i = used
        data[i++] = scene.toLong()
        data[i++] = frame.toLong()
        data[i++] = info.epoch
        // Both concurrent collectors number their first collection 1.
        data[i++] = info.epoch - lastEpoch - 1
        data[i++] = info.startTimeNs
        data[i++] = info.endTimeNs
        data[i++] = info.firstPauseRequestTimeNs
        data[i++] = info.firstPauseStartTimeNs
        data[i++] = info.firstPauseEndTimeNs - info.firstPauseStartTimeNs
        data[i++] = info.secondPauseRequestTimeNs ?: 0L
        data[i++] = secondStart
        data[i++] = (info.secondPauseEndTimeNs ?: secondStart) - secondStart
        // These are collector heap counters. Process footprint is measured separately.
        data[i++] = info.memoryUsageBefore["heap"]?.totalObjectsSizeBytes ?: -1L
        data[i++] = info.memoryUsageAfter["heap"]?.totalObjectsSizeBytes ?: -1L
        data[i++] = info.markedCount
        data[i++] = info.sweepStatistics["heap"]?.sweptCount ?: -1L
        used = i
        lastEpoch = info.epoch
    }

    // Only format results after the last measured frame.
    fun report(): String {
        val keys = arrayOf(
            "scene", "frame", "epoch", "skipped", "startNs", "endNs",
            "firstRequestNs", "firstStartNs", "firstPauseNs",
            "secondRequestNs", "secondStartNs", "secondPauseNs",
            "beforeBytes", "afterBytes", "marked", "swept",
        )
        check(keys.size == FIELDS)
        return buildString {
            append('[')
            for (offset in 0 until used step FIELDS) {
                if (offset > 0) append(',')
                append('{')
                for (field in keys.indices) {
                    if (field > 0) append(',')
                    append('"').append(keys[field]).append("\":").append(data[offset + field])
                }
                append('}')
            }
            append(']')
        }
    }

    private companion object {
        const val FIELDS = 16
    }
}
