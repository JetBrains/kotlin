/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.library

import org.jetbrains.kotlin.backend.common.IdSignaturesExtractor
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractorFromRegularKlib
import org.jetbrains.kotlin.backend.konan.serialization.IdSignaturesExtractorFromCInteropKlib
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.components.ir
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary

/**
 * Create an [IdSignaturesExtractor] for a Kotlin/Native [library]: a C-interop library gets
 * [IdSignaturesExtractorFromCInteropKlib], any other library with IR gets [IdSignaturesExtractorFromRegularKlib].
 *
 * Supposed to be passed as [KlibDAGBuilder.Parameters.createSignaturesExtractor].
 */
fun createSignatureExtractorForKotlinNative(library: KotlinLibrary): IdSignaturesExtractor = when {
    library.isCInteropLibrary() -> IdSignaturesExtractorFromCInteropKlib(library)
    library.ir != null -> IdSignaturesExtractorFromRegularKlib(library)
    else -> error("This library does not have IR and is not a C-interop library: ${library.path}")
}
