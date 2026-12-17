/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.internal.json

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

/**
 * Pre-configured [Json] instances for use inside the Kotlin Gradle Plugin.
 *
 * Note: kotlinx-serialization is relocated to
 * `org.jetbrains.kotlin.gradle.internal.kotlinx.serialization` in the fat jar.
 * All KGP code should use these instances rather than creating its own [Json] objects,
 * so that serialization configuration is centralized.
 * The exception is a published format whose exact bytes older Kotlin versions depend on, such as
 * `kotlin-project-structure-metadata.json`: its instance sits next to its DTOs and sets every option itself,
 * so a change here can't alter it.
 */
@OptIn(ExperimentalSerializationApi::class)
internal object KgpJson {
    /**
     * Default instance: lenient parser that ignores unknown JSON keys and coerces invalid
     * enum/primitive values to their defaults.
     * Produces compact (non-pretty) JSON output.
     *
     * Use for reading JSON from external/cached sources where forward-compatibility matters.
     */
    val default: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
    }

    /**
     * As [default], but also accepts unquoted keys and values, comments and trailing commas. For files written by
     * people or other tools, such as a `package.json`, where a quirk the format's own tooling tolerates must not
     * fail the build.
     */
    val lenient: Json = Json(default) {
        isLenient = true
        allowComments = true
        allowTrailingComma = true
    }

    /**
     * Pretty-printed instance for human-readable output (config files, diagnostics, etc.).
     * Inherits all leniency settings from [default].
     */
    val prettyPrinted: Json = Json(default) {
        prettyPrint = true
    }
}

/** kotlinx-serialization fails on a leading byte order mark. */
internal fun String.removeBom(): String = removePrefix("\uFEFF")
