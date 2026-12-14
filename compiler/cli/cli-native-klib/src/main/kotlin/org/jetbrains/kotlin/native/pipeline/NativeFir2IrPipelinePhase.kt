/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native.pipeline

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.ir.PreSerializationNativeSymbols.Impl
import org.jetbrains.kotlin.backend.common.phaser.PhaseEngine
import org.jetbrains.kotlin.backend.konan.KonanCompilationException
import org.jetbrains.kotlin.backend.konan.checkers.NativeKlibCheckers
import org.jetbrains.kotlin.backend.konan.lower.SpecialBackendChecksTraversal
import org.jetbrains.kotlin.backend.konan.serialization.KonanManglerIr
import org.jetbrains.kotlin.builtins.DefaultBuiltIns
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.hasMessageCollectorErrors
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.PerformanceNotifications
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.phaseConfig
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaserState
import org.jetbrains.kotlin.fir.backend.Fir2IrConfiguration
import org.jetbrains.kotlin.fir.backend.Fir2IrVisibilityConverter
import org.jetbrains.kotlin.fir.pipeline.convertToIrAndActualize
import org.jetbrains.kotlin.fir.pipeline.processIncrementalCompilationRoundIfNeeded
import org.jetbrains.kotlin.ir.KtDiagnosticReporterWithImplicitIrBasedContext
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.native.Fir2IrOutput
import org.jetbrains.kotlin.native.NativeFir2IrExtensions
import org.jetbrains.kotlin.native.runPreSerializationLowerings

object NativeFir2IrPipelinePhase : PipelinePhase<NativeFrontendArtifact, NativeFir2IrArtifact>(
    name = "NativeFir2IrPhase",
    preActions = setOf(PerformanceNotifications.TranslationToIrStarted),
    postActions = setOf(PerformanceNotifications.TranslationToIrFinished, CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: NativeFrontendArtifact): NativeFir2IrArtifact? {
        val (frontendOutput, configuration, phaseContext) = input
        val diagnosticsReporter = configuration.diagnosticsCollector
        val fir2IrConfiguration = Fir2IrConfiguration.forKlibCompilation(configuration, diagnosticsReporter)
        val actualizedResult = frontendOutput.convertToIrAndActualize(
            NativeFir2IrExtensions,
            fir2IrConfiguration,
            configuration.getCompilerExtensions(IrGenerationExtension),
            irMangler = KonanManglerIr,
            visibilityConverter = Fir2IrVisibilityConverter.Default,
            kotlinBuiltIns = DefaultBuiltIns.Instance,
            createSpecialAnnotationsProvider = null,
            extraActualDeclarationExtractorsInitializer = { emptyList() },
            typeSystemContextProvider = ::IrTypeSystemContextImpl,
        )

        val symbols = Impl(actualizedResult.irBuiltIns)
        if (diagnosticsReporter.hasErrors) {
            return null
        }
        val fir2IrResult = Fir2IrOutput(frontendOutput, symbols, actualizedResult)
        try {
            SpecialBackendChecksTraversal(
                phaseContext,
                fir2IrResult.symbols,
                fir2IrResult.fir2irActualizedResult.irBuiltIns,
            ).lower(fir2IrResult.fir2irActualizedResult.irModuleFragment)
        } catch (_: KonanCompilationException) {
            require(configuration.hasMessageCollectorErrors() || configuration.diagnosticsCollector.hasErrors)
            return null
        }

        return NativeFir2IrArtifact(
            fir2IrOutput = fir2IrResult,
            configuration = configuration,
            phaseContext = phaseContext,
        )
    }
}

object NativePreSerializationPipelinePhase : PipelinePhase<NativeFir2IrArtifact, NativeFir2IrArtifact>(
    name = "NativePreSerializationPhase",
    preActions = setOf(PerformanceNotifications.IrPreLoweringStarted),
    postActions = setOf(PerformanceNotifications.IrPreLoweringFinished, CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: NativeFir2IrArtifact): NativeFir2IrArtifact {
        val (fir2IrOutput, configuration, phaseContext) = input
        processIncrementalCompilationRoundIfNeeded(configuration, fir2IrOutput.frontendOutput, fir2IrOutput.fir2irActualizedResult)
        val phaseConfig = configuration.phaseConfig ?: PhaseConfig()
        val phaserState = PhaserState()
        val engine = PhaseEngine(phaseConfig, phaserState, phaseContext)
        val loweredResult = engine.runPreSerializationLowerings(fir2IrOutput, configuration)

        runCheckers(configuration, loweredResult)

        return NativeFir2IrArtifact(
            fir2IrOutput = loweredResult,
            configuration = configuration,
            phaseContext = phaseContext,
        )
    }

    private fun runCheckers(
        configuration: CompilerConfiguration,
        loweredResult: Fir2IrOutput,
    ) {
        val irDiagnosticReporter =
            KtDiagnosticReporterWithImplicitIrBasedContext(
                configuration.diagnosticsCollector,
                configuration.languageVersionSettings,
                configuration.parseTreeKind,
            )
        val checker = NativeKlibCheckers.makeChecker(
            irDiagnosticReporter,
            configuration
        )
        loweredResult.fir2irActualizedResult.irModuleFragment.acceptVoid(checker)
    }
}
