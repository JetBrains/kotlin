/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.transformers

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase.*
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirBodyResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.body.resolve.FirImplicitTypeBodyResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.contracts.FirContractResolveProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.mpp.FirExpectActualMatcherProcessor
import org.jetbrains.kotlin.fir.resolve.transformers.plugin.*
import org.jetbrains.kotlin.fir.withFileAnalysisExceptionWrapping
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.ParallelFrontendStage
import org.jetbrains.kotlin.config.parallelFrontendThreadsFor
import org.jetbrains.kotlin.util.ParallelFrontendExecutor
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.resolve.optimization.FirAggressivePruningProcessor

class FirTotalResolveProcessor(private val session: FirSession) {
    val scopeSession: ScopeSession = ScopeSession()

    private val processors: List<FirResolveProcessor> = createAllCompilerResolveProcessors(
        session,
        scopeSession
    )

    private val parallelism: Int = session.languageVersionSettings.parallelFrontendThreadsFor(ParallelFrontendStage.RESOLVE)

    private val implicitTypesParallelism: Int =
        session.languageVersionSettings.parallelFrontendThreadsFor(ParallelFrontendStage.IMPLICIT_TYPES)

    fun process(files: List<FirFile>) {
        for (processor in processors) {
            processor.beforePhase()
            try {
                when (processor) {
                    is FirTransformerBasedResolveProcessor -> {
                        if (parallelism > 1 && files.size > 1 && processor.phase in FILE_INDEPENDENT_PHASES) {
                            processFilesInParallel(processor, files, parallelism)
                        } else if (implicitTypesParallelism > 1 && files.size > 1 && processor.phase == IMPLICIT_TYPES_BODY_RESOLVE) {
                            processFilesInParallel(processor, files, implicitTypesParallelism)
                        } else {
                            for (file in files) {
                                withFileAnalysisExceptionWrapping(file) {
                                    processor.processFile(file)
                                }
                            }
                        }
                    }
                    is FirGlobalResolveProcessor -> {
                        processor.process(files)
                    }
                }
            } finally {
                processor.afterPhase()
            }
        }
    }

    /**
     * A processor, its transformer and its scope session are not thread-safe, so each worker gets its own processor of the phase.
     * The processor of the calling thread is the regular [processor].
     */
    private fun processFilesInParallel(processor: FirTransformerBasedResolveProcessor, files: List<FirFile>, parallelism: Int) {
        val phase = processor.phase!!
        val scopeSessions = scopeSession.withWorkerScopeSessions(parallelism)
        val workerProcessors = arrayOfNulls<FirTransformerBasedResolveProcessor>(parallelism)
        workerProcessors[0] = processor
        ParallelFrontendExecutor.forEachParallel(files, parallelism) { workerSlot, file ->
            val workerProcessor = workerProcessors[workerSlot]
                ?: (processor.createProcessorForWorker(scopeSessions[workerSlot])
                    ?: phase.createCompilerProcessorByPhase(session, scopeSessions[workerSlot]) as FirTransformerBasedResolveProcessor)
                    .also { workerProcessors[workerSlot] = it }
            withFileAnalysisExceptionWrapping(file) {
                workerProcessor.processFile(file)
            }
        }
    }

    companion object {
        /**
         * The phases, which transform only the declarations of the processed file and only read the declarations of the other files.
         * What they read is resolved by the previous phases, which are finished for all the files of the module.
         *
         * The other phases are not in the list for the following reasons:
         * - `COMPILER_REQUIRED_ANNOTATIONS` and `SEALED_CLASS_INHERITORS` are global and have the state common for all the files;
         * - `SUPER_TYPES`, `STATUS` and `IMPLICIT_TYPES_BODY_RESOLVE` jump to the declarations of the other files and transform them;
         * - `COMPANION_GENERATION` calls the compiler plugins, which are not required to be thread-safe at this phase;
         * - `CONSTANT_EVALUATION` reads the results of the evaluation of the properties from the other files,
         *    which are written at the same phase.
         */
        private val FILE_INDEPENDENT_PHASES: Set<FirResolvePhase> = setOf(
            IMPORTS,
            TYPES,
            EXPECT_ACTUAL_MATCHING,
            CONTRACTS,
            ANNOTATION_ARGUMENTS,
            BODY_RESOLVE,
        )
    }
}

fun createAllCompilerResolveProcessors(
    session: FirSession,
    scopeSession: ScopeSession? = null
): List<FirResolveProcessor> {
    return createAllResolveProcessors(scopeSession) {
        createCompilerProcessorByPhase(session, it)
    }
}

private inline fun <T : FirResolveProcessor> createAllResolveProcessors(
    scopeSession: ScopeSession? = null,
    creator: FirResolvePhase.(ScopeSession) -> T
): List<T> {
    @Suppress("NAME_SHADOWING")
    val scopeSession = scopeSession ?: ScopeSession()
    val phases = FirResolvePhase.entries.filter {
        !it.noProcessor
    }

    return phases.map { it.creator(scopeSession) }
}

fun FirResolvePhase.createCompilerProcessorByPhase(
    session: FirSession,
    scopeSession: ScopeSession
): FirResolveProcessor {
    return when (this) {
        RAW_FIR -> throw IllegalArgumentException("Raw FIR building phase does not have a transformer")
        COMPILER_REQUIRED_ANNOTATIONS -> FirCompilerRequiredAnnotationsResolveProcessor(session, scopeSession)
        COMPANION_GENERATION -> FirCompanionGenerationProcessor(session, scopeSession)
        IMPORTS -> FirImportResolveProcessor(session, scopeSession)
        SUPER_TYPES -> FirSupertypeResolverProcessor(session, scopeSession)
        SEALED_CLASS_INHERITORS -> FirSealedClassInheritorsProcessor(session, scopeSession)
        TYPES -> FirTypeResolveProcessor(session, scopeSession)
        STATUS -> FirStatusResolveProcessor(session, scopeSession)
        CONTRACTS -> FirContractResolveProcessor(session, scopeSession)
        IMPLICIT_TYPES_BODY_RESOLVE -> FirImplicitTypeBodyResolveProcessor(session, scopeSession)
        CONSTANT_EVALUATION -> FirConstantEvaluationProcessor(session, scopeSession)
        ANNOTATION_ARGUMENTS -> FirAnnotationArgumentsProcessor(session, scopeSession)
        BODY_RESOLVE -> {
            val processor = FirBodyResolveProcessor(session, scopeSession)
            if (session.languageVersionSettings.getFlag(AnalysisFlags.firAggressivePruning)) {
                FirAggressivePruningProcessor(processor)
            } else {
                processor
            }
        }
        EXPECT_ACTUAL_MATCHING -> FirExpectActualMatcherProcessor(session, scopeSession)
    }
}
