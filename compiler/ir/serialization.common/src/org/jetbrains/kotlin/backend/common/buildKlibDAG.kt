/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common

import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageDiagnostics
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.library.KotlinLibrary

/**
 * Build the [KlibDAG] of Kotlin/Native, Kotlin/JS or Kotlin/Wasm KLIBs.
 *
 * @param libraries All libraries that were loaded for the current compilation. The order of libraries matters:
 *  it should be the load order, see [LoadedKlibs.all] and [KlibDAG.librariesReverseTopoSorted].
 */
fun CompilerConfiguration.buildKlibDAG(
    libraries: List<KotlinLibrary>,
    createSignaturesExtractor: (KotlinLibrary) -> IdSignaturesExtractor = ::IdSignaturesExtractorFromRegularKlib,
    isSynthesizedByPlatformIrLinker: (IdSignature) -> Boolean = { false },
    isRoot: (KotlinLibrary) -> Boolean = { true },
): KlibDAG =
    KlibDAGBuilder(
        KlibDAGBuilder.Parameters(
            libraries = libraries,
            onWarning = ::reportIrLinkerWarning,
            onError = ::reportIrLinkerErrorAndInterruptCompilation,
            createSignaturesExtractor = createSignaturesExtractor,
            isSynthesizedByPlatformIrLinker = isSynthesizedByPlatformIrLinker,
            isRoot = isRoot,
        )
    ).build()

fun CompilerConfiguration.reportIrLinkerWarning(message: String) {
    report(PartialLinkageDiagnostics.IR_LINKER_WARNING, message)
}

fun CompilerConfiguration.reportIrLinkerErrorAndInterruptCompilation(message: String): Nothing {
    report(PartialLinkageDiagnostics.IR_LINKER_ERROR, message)
    throw CompilationErrorException(message)
}
