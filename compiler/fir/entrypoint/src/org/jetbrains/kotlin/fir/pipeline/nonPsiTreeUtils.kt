/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

/*
 * A facade for the non-psi parse trees (LightTree, KMP), which is absent in the Analysis API.
 * All code that directly depends on those trees should be localized in this file.
 */

@file:JvmName("NonPsiTreeUtils")

package org.jetbrains.kotlin.fir.pipeline

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.builder.MultiplatformParsing2Fir
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.lightTree.AbstractTree2Fir
import org.jetbrains.kotlin.fir.lightTree.LightTree2Fir
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirProviderImpl
import org.jetbrains.kotlin.fir.scopes.FirScopeProvider
import org.jetbrains.kotlin.fir.syntax.sourcesToPathsMapper
import org.jetbrains.kotlin.readSourceFileWithMapping
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.NonPsiSourcesToPathsMapper
import org.jetbrains.kotlin.syntax.ParseTreeKind

/**
 * The parse tree kind that the `-Xuse-kmp-parser` compiler argument selects.
 *
 * It's declared in this file because [KmpParseTreeKind], like the light tree, is absent in the Analysis API,
 * so the code shipped with the Analysis API (e.g., the processing of compiler arguments) must not refer to it directly.
 */
val kmpParseTreeKind: ParseTreeKind get() = KmpParseTreeKind

fun createNonPsiFirBuilder(
    isKmpTree: Boolean,
    session: FirSession,
    scopeProvider: FirScopeProvider,
    diagnosticsReporter: DiagnosticReporter?
): AbstractTree2Fir {
    return if (isKmpTree) {
        MultiplatformParsing2Fir(session, scopeProvider, diagnosticsReporter)
    } else {
        LightTree2Fir(session, scopeProvider, diagnosticsReporter)
    }
}

fun FirSession.buildFirViaNonPsiTree(
    files: Collection<KtSourceFile>,
    diagnosticsReporter: DiagnosticReporter?,
    isKmpTree: Boolean,
    reportFilesAndLines: ((Int, Int) -> Unit)?,
): List<FirFile> {
    val firProvider = firProvider as FirProviderImpl
    val sourcesToPathsMapper = sourcesToPathsMapper
    val builder = createNonPsiFirBuilder(isKmpTree, this, firProvider.kotlinScopeProvider, diagnosticsReporter)
    val shouldCountLines = (reportFilesAndLines != null)
    var linesCount = 0
    val firFiles = files.map { file ->
        val [code, linesMapping] = file.getContentsAsStream().reader(Charsets.UTF_8).use {
            it.readSourceFileWithMapping()
        }
        if (shouldCountLines) {
            linesCount += linesMapping.linesCount
        }
        builder.buildFirFile(code, file, linesMapping).also { firFile ->
            firProvider.recordFile(firFile)
            require(sourcesToPathsMapper is NonPsiSourcesToPathsMapper<*>)
            sourcesToPathsMapper.registerFileSource(firFile.source!!, file.path ?: file.name, linesMapping)
        }
    }
    reportFilesAndLines?.invoke(files.count(), linesCount)
    return firFiles
}
