/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.pipeline

import org.jetbrains.kotlin.config.ParallelFrontendStage
import org.jetbrains.kotlin.config.parallelFrontendThreadsFor
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.impl.BufferingDiagnosticReporter
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.util.ParallelFrontendExecutor
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.impl.PendingDiagnosticsReporterImpl
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.collectors.DiagnosticCollectorComponents
import org.jetbrains.kotlin.fir.analysis.collectors.CliDiagnosticsCollector
import org.jetbrains.kotlin.fir.analysis.collectors.components.DiagnosticComponentsFactory
import org.jetbrains.kotlin.fir.analysis.collectors.components.LossDiagnosticCollectorComponent
import org.jetbrains.kotlin.fir.analysis.collectors.components.ReportCommitterDiagnosticComponent
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.transformers.FirTotalResolveProcessor
import org.jetbrains.kotlin.fir.withFileAnalysisExceptionWrapping

fun FirSession.runResolution(firFiles: List<FirFile>): Pair<ScopeSession, List<FirFile>> {
    val resolveProcessor = FirTotalResolveProcessor(this)
    resolveProcessor.process(firFiles)
    return resolveProcessor.scopeSession to firFiles
}

fun FirSession.runCheckers(
    scopeSession: ScopeSession,
    firFiles: Collection<FirFile>,
    diagnosticsCollector: BaseDiagnosticsCollector,
    mppCheckerKind: MppCheckerKind
): Map<FirFile, List<KtDiagnostic>> {
    val collector = DiagnosticComponentsFactory.create(this, scopeSession, mppCheckerKind)
    val diagnosticsReporter = PendingDiagnosticsReporterImpl(diagnosticsCollector)
    val parallelism = languageVersionSettings.parallelFrontendThreadsFor(ParallelFrontendStage.CHECKERS)
    if (parallelism > 1 && firFiles.size > 1) {
        // A collector holds a scope session, which is not thread-safe, so each worker has its own collector.
        // The reporter of the compilation is not thread-safe as well, so the diagnostics of a file are buffered
        // and reported afterward in the order of the files.
        val files = firFiles.toList()
        val scopeSessions = scopeSession.withWorkerScopeSessions(parallelism)
        val collectors = arrayOfNulls<CliDiagnosticsCollector>(parallelism)
        collectors[0] = collector
        val buffers = arrayOfNulls<BufferingDiagnosticReporter>(files.size)
        ParallelFrontendExecutor.forEachParallel(files.indices.toList(), parallelism) { workerSlot, index ->
            val file = files[index]
            val workerCollector = collectors[workerSlot]
                ?: DiagnosticComponentsFactory.create(this, scopeSessions[workerSlot], mppCheckerKind).also { collectors[workerSlot] = it }
            val buffer = BufferingDiagnosticReporter(diagnosticsCollector).also { buffers[index] = it }
            withFileAnalysisExceptionWrapping(file) {
                workerCollector.collectDiagnostics(file, PendingDiagnosticsReporterImpl(buffer))
            }
        }
        buffers.forEach { it?.flush() }
    } else {
        for (file in firFiles) {
            withFileAnalysisExceptionWrapping(file) {
                collector.collectDiagnostics(file, diagnosticsReporter)
            }
        }
    }
    collector.collectDiagnosticsInSettings(diagnosticsReporter)
    return firFiles.associateWith {
        val sourceFile = it.sourceFile ?: return@associateWith emptyList()
        diagnosticsCollector.diagnosticsByFile[sourceFile] ?: emptyList()
    }
}

fun FirSession.collectLostDiagnosticsOnFile(
    scopeSession: ScopeSession,
    file: FirFile,
    diagnosticsCollector: BaseDiagnosticsCollector,
): List<KtDiagnostic> {
    val collector = CliDiagnosticsCollector(this, scopeSession) { reporter ->
        DiagnosticCollectorComponents(
            arrayOf(LossDiagnosticCollectorComponent(this, reporter)),
            ReportCommitterDiagnosticComponent(this, reporter)
        )
    }
    val diagnosticsReporter = PendingDiagnosticsReporterImpl(diagnosticsCollector)
    withFileAnalysisExceptionWrapping(file) {
        collector.collectDiagnostics(file, diagnosticsReporter)
    }
    val sourceFile = file.sourceFile ?: return emptyList()
    return diagnosticsCollector.diagnosticsByFile[sourceFile] ?: emptyList()
}
