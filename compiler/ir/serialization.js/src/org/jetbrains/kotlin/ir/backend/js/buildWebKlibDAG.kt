/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.backend.common.IdSignaturesExtractorFromRegularKlib
import org.jetbrains.kotlin.backend.common.KlibDAG
import org.jetbrains.kotlin.backend.common.KlibDAGBuilder
import org.jetbrains.kotlin.backend.common.LoadedKlibs
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageDiagnostics
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.library.KotlinLibrary

/**
 * Build the [KlibDAG] of Kotlin/JS or Kotlin/Wasm KLIBs.
 *
 * @param libraries All libraries that were loaded for the current compilation. The order of libraries matters:
 *  it should be the load order, see [LoadedKlibs.all] and [KlibDAG.librariesReverseTopoSorted].
 * @param configuration The current compiler configuration.
 */
fun buildWebKlibDAG(libraries: List<KotlinLibrary>, configuration: CompilerConfiguration): KlibDAG =
    KlibDAGBuilder(
        KlibDAGBuilder.Parameters(
            libraries = libraries,
            onWarning = { message -> configuration.report(PartialLinkageDiagnostics.IR_LINKER_WARNING, message) },
            onError = { message ->
                configuration.report(PartialLinkageDiagnostics.IR_LINKER_ERROR, message)
                throw CompilationErrorException(message)
            },
            createSignaturesExtractor = ::IdSignaturesExtractorFromRegularKlib,
            // Every loaded library gets an IR module, and all IR modules need to be sorted. So no library can be left out of the DAG.
            isRoot = { true },
        )
    ).build()
