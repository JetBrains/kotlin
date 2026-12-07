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
import org.jetbrains.kotlin.KtSourceFileLinesMapping
import org.jetbrains.kotlin.config.ParallelFrontendStage
import org.jetbrains.kotlin.config.parallelFrontendThreadsFor
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.impl.BufferingDiagnosticReporter
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionConfiguration
import org.jetbrains.kotlin.fir.builder.MultiplatformParsing2Fir
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.lightTree.AbstractTree2Fir
import org.jetbrains.kotlin.fir.lightTree.LightTree2Fir
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.providers.impl.FirProviderImpl
import org.jetbrains.kotlin.fir.session.sourcesToPathsMapper
import org.jetbrains.kotlin.fir.syntax.FirKmpSyntaxComponent
import org.jetbrains.kotlin.fir.syntax.FirLightTreeSyntaxComponent
import org.jetbrains.kotlin.fir.syntax.FirPsiSyntaxComponent
import org.jetbrains.kotlin.fir.syntax.FirSyntaxComponent
import org.jetbrains.kotlin.readSourceFileWithMapping
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.NonPsiSourcesToPathsMapper
import org.jetbrains.kotlin.syntax.ParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.jetbrains.kotlin.util.ParallelFrontendExecutor

/**
 * Registers the [org.jetbrains.kotlin.fir.syntax.FirSyntaxComponent] matching the raw FIR builder selected by [parseTreeKind].
 *
 * The Analysis API doesn't use this function; it always registers [FirPsiSyntaxComponent] in `registerIdeComponents`.
 *
 * The set of implementations is expected to shrink:
 * - The CLI doesn't use [PsiParseTreeKind] anymore (KT-86283), but PSI-based script compilation and some tests still do (KT-91411).
 *   Once they're migrated, [FirPsiSyntaxComponent] stays for the Analysis API only.
 * - [LightTreeParseTreeKind] and [FirLightTreeSyntaxComponent] will be dropped once [KmpParseTreeKind] becomes the default.
 */
@OptIn(SessionConfiguration::class)
fun FirSession.registerSyntaxComponent(parseTreeKind: ParseTreeKind) {
    val syntaxComponent = when (parseTreeKind) {
        PsiParseTreeKind -> FirPsiSyntaxComponent
        LightTreeParseTreeKind -> FirLightTreeSyntaxComponent
        KmpParseTreeKind -> FirKmpSyntaxComponent
        else -> error("Unsupported parse tree kind: ${parseTreeKind::class.simpleName}")
    }
    register(FirSyntaxComponent::class, syntaxComponent)
}

/**
 * The parse tree kind that the `-Xuse-kmp-parser` compiler argument selects.
 *
 * It's declared in this file because [KmpParseTreeKind], like the light tree, is absent in the Analysis API,
 * so the code shipped with the Analysis API (e.g., the processing of compiler arguments) must not refer to it directly.
 */
val kmpParserParseTreeKind: ParseTreeKind get() = KmpParseTreeKind

fun FirSession.buildFirViaLightTree(
    files: Collection<KtSourceFile>,
    diagnosticsReporter: DiagnosticReporter?,
    useMultiplatformParsing: Boolean,
    reportFilesAndLines: ((Int, Int) -> Unit)?,
): List<FirFile> {
    val firProvider = (firProvider as FirProviderImpl)
    val sourcesToPathsMapper = sourcesToPathsMapper
    val shouldCountLines = (reportFilesAndLines != null)
    var linesCount = 0

    fun createBuilder(reporter: DiagnosticReporter?): AbstractTree2Fir = if (useMultiplatformParsing) {
        MultiplatformParsing2Fir(this, firProvider.kotlinScopeProvider, reporter)
    } else {
        LightTree2Fir(this, firProvider.kotlinScopeProvider, reporter)
    }

    fun registerFile(file: KtSourceFile, firFile: FirFile, linesMapping: KtSourceFileLinesMapping) {
        if (shouldCountLines) {
            linesCount += linesMapping.linesCount
        }
        firProvider.recordFile(firFile)
        require(sourcesToPathsMapper is NonPsiSourcesToPathsMapper<*>)
        sourcesToPathsMapper.registerFileSource(firFile.source!!, file.path ?: file.name, linesMapping)
    }

    val parallelism = languageVersionSettings.parallelFrontendThreadsFor(ParallelFrontendStage.RAW_FIR)
    val firFiles = if (parallelism > 1 && files.size > 1) {
        // The files are read, parsed and converted to FIR in parallel. The provider, the mapper and the reporter are not thread-safe,
        // so the results are registered afterward in the order of the files.
        class BuiltFile(val firFile: FirFile, val linesMapping: KtSourceFileLinesMapping, val reporter: BufferingDiagnosticReporter?)

        val sourceFiles = files.toList()
        val builtFiles = arrayOfNulls<BuiltFile>(sourceFiles.size)
        ParallelFrontendExecutor.forEachParallel(sourceFiles.indices.toList(), parallelism) { _, index ->
            val file = sourceFiles[index]
            val reporter = diagnosticsReporter?.let(::BufferingDiagnosticReporter)
            val [code, linesMapping] = file.getContentsAsStream().reader(Charsets.UTF_8).use {
                it.readSourceFileWithMapping()
            }
            builtFiles[index] = BuiltFile(createBuilder(reporter).buildFirFile(code, file, linesMapping), linesMapping, reporter)
        }
        sourceFiles.mapIndexed { index, file ->
            val builtFile = builtFiles[index]!!
            builtFile.reporter?.flush()
            registerFile(file, builtFile.firFile, builtFile.linesMapping)
            builtFile.firFile
        }
    } else {
        val builder = createBuilder(diagnosticsReporter)
        files.map { file ->
            val [code, linesMapping] = file.getContentsAsStream().reader(Charsets.UTF_8).use {
                it.readSourceFileWithMapping()
            }
            builder.buildFirFile(code, file, linesMapping).also { firFile ->
                registerFile(file, firFile, linesMapping)
            }
        }
    }
    reportFilesAndLines?.invoke(files.count(), linesCount)
    return firFiles
}
