/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native

import org.jetbrains.kotlin.backend.common.serialization.SerializerOutput

data class KlibWriterInput(
    val serializerOutput: SerializerOutput,
    val outputPath: String,
    val produceHeaderKlib: Boolean,
    val sdkFunctionManifest: Map<String, String>,
)
