/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import kotlinx.serialization.Serializable
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import java.io.File

/**
 * What [SwiftExportAction] measures in its worker process, written to a file for [SwiftExportRunMetricsReporter].
 * Plain data, so the worker doesn't need the build report classes.
 */
@Serializable
internal class SwiftExportRunMetrics(
    val translationNanos: Long,
    val inputModulesCount: Int,
    val outputModulesCount: Int,
) {
    fun writeTo(file: File) {
        file.parentFile.mkdirs()
        file.writeText(KgpJson.default.encodeToString(serializer(), this))
    }

    companion object {
        /** Returns `null` if the run didn't write the file. */
        fun readFrom(file: File): SwiftExportRunMetrics? =
            if (file.isFile) KgpJson.default.decodeFromString(serializer(), file.readText()) else null
    }
}
