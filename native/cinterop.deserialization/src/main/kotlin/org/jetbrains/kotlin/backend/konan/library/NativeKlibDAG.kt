/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.library

import org.jetbrains.kotlin.backend.common.IdSignaturesExtractor
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractorFromRegularKlib
import org.jetbrains.kotlin.backend.common.InternalKlibDAGApi
import org.jetbrains.kotlin.backend.common.KlibDAG
import org.jetbrains.kotlin.backend.common.KlibDAGBuilder
import org.jetbrains.kotlin.backend.common.deserializeFrom
import org.jetbrains.kotlin.backend.konan.serialization.IdSignaturesExtractorFromCInteropKlib
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.konan.library.SerializedKlibDAG
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.components.ir
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.name.NativeForwardDeclarationKind
import org.jetbrains.kotlin.utils.mapToSetOrEmpty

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

/**
 * Whether this is a signature of a declaration that no library declares, as it is synthesized by the Kotlin/Native IR linker:
 * a forward declaration, see `KonanForwardDeclarationModuleDeserializer`.
 *
 * Supposed to be passed as [KlibDAGBuilder.Parameters.isSynthesizedByPlatformIrLinker].
 */
fun isSynthesizedByKotlinNativeIrLinker(signature: IdSignature): Boolean =
    signature.packageFqName() in NativeForwardDeclarationKind.packageFqNameToKind

/**
 * Serialize [KlibDAG] to [SerializedKlibDAG].
 */
fun KlibDAG.serialize(): SerializedKlibDAG = SerializedKlibDAG(
    librariesReverseTopoSorted.associate { library ->
        library.canonicalPath to getDirectDependencies(library).mapToSetOrEmpty { it.canonicalPath }
    },
    unresolvedSignatures,
    duplicatedSignatures,
)

/**
 * Deserialize [SerializedKlibDAG] to [KlibDAG]:
 * - [this] is used as the source of information about dependencies (via paths).
 * - [librariesUsedInCurrentCompilation] is the list of [KotlinLibrary]s used in the current compilation.
 *
 * Note: The returned [KlibDAG] must include all libraries from [librariesUsedInCurrentCompilation].
 * Which means that all libraries from [librariesUsedInCurrentCompilation] should be represented in
 * the deserialized [SerializedKlibDAG].
 */
fun SerializedKlibDAG.deserialize(librariesUsedInCurrentCompilation: List<KotlinLibrary>, onError: (String) -> Nothing): KlibDAG {
    @OptIn(InternalKlibDAGApi::class)
    return deserializeFrom(dag, unresolvedSignatures, duplicatedSignatures, librariesUsedInCurrentCompilation, onError)
}
