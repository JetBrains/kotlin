/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.native.tasks

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.jetbrains.kotlin.gradle.internal.json.KgpJson
import java.io.File

/**
 * The hashes of the headers, embedded static libraries and .apinotes files a cinterop task saw, by absolute path.
 * Written after a successful run, read by the next run to decide whether the files changed. Build-local, so the
 * format only has to be readable by this code.
 */
private val inputHashesSerializer = MapSerializer(String.serializer(), String.serializer())

internal fun File.writeInputHashes(hashes: Map<String, String>) {
    parentFile.mkdirs()
    writeText(KgpJson.prettyPrinted.encodeToString(inputHashesSerializer, hashes))
}

internal fun File.readInputHashes(): Map<String, String> =
    KgpJson.default.decodeFromString(inputHashesSerializer, readText())
