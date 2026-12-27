/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native.pipeline

import org.jetbrains.kotlin.backend.common.serialization.SerializerOutput
import org.jetbrains.kotlin.backend.konan.sdkFunctionManifest
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.PerformanceNotifications
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.io.canonicalPathString
import org.jetbrains.kotlin.konan.config.konanGeneratedHeaderKlibPath
import org.jetbrains.kotlin.konan.target.isPredefined
import org.jetbrains.kotlin.native.FirSerializerInput
import org.jetbrains.kotlin.native.KlibWriterInput
import org.jetbrains.kotlin.native.NativeFirstStagePhaseContext
import org.jetbrains.kotlin.native.firSerializerBase
import org.jetbrains.kotlin.native.writeKlib
import kotlin.io.path.Path

/**
 * Serialization phase for native klib compilation.
 * Serializes IR to klib format and writes it to disk.
 * Also handles header klib generation if configured.
 */
object NativeIrSerializationPipelinePhase : PipelinePhase<NativeFir2IrArtifact, NativeSerializationArtifact>(
    name = "NativeIrSerializationPhase",
    preActions = setOf(PerformanceNotifications.IrSerializationStarted),
    postActions = setOf(PerformanceNotifications.IrSerializationFinished, CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: NativeFir2IrArtifact): NativeSerializationArtifact? {
        val (fir2IrOutput, configuration, phaseContext) = input
        val sdkFunctionManifest = if (!phaseContext.config.target.isPredefined) {
            input.result.irModuleFragment.sdkFunctionManifest()
        } else emptyMap()
        val headerKlibPath = configuration.konanGeneratedHeaderKlibPath?.removeSuffix(".klib")
        val outputKlibPath = phaseContext.config.outputPath
        if (!headerKlibPath.isNullOrEmpty()) {
            val headerKlib = phaseContext.fir2IrSerializer(
                configuration,
                FirSerializerInput(fir2IrOutput, produceHeaderKlib = true),
            )
            val headerKlibInput = KlibWriterInput(headerKlib, headerKlibPath, produceHeaderKlib = true, sdkFunctionManifest)
            phaseContext.writeKlib(headerKlibInput)

            // Don't overwrite the header klib with the full klib and stop compilation here.
            // By providing the same path for both regular output and header klib we can skip emitting the full klib.
            if (Path(outputKlibPath).canonicalPathString() == Path(headerKlibPath).canonicalPathString()) {
                return null
            }
        }
        val serializerOutput = phaseContext.fir2IrSerializer(
            configuration,
            FirSerializerInput(fir2IrOutput, produceHeaderKlib = false)
        )
        return NativeSerializationArtifact(
            serializerOutput = serializerOutput,
            configuration = configuration,
            phaseContext = phaseContext,
            sdkFunctionManifest = sdkFunctionManifest,
        )
    }

    private fun NativeFirstStagePhaseContext.fir2IrSerializer(configuration: CompilerConfiguration, input: FirSerializerInput): SerializerOutput {
        return firSerializerBase(
            configuration,
            input.firToIrOutput.frontendOutput,
            input.firToIrOutput,
            produceHeaderKlib = input.produceHeaderKlib,
        )
    }
}

object NativeKlibWritingPipelinePhase : PipelinePhase<NativeSerializationArtifact, NativeKlibSerializedArtifact>(
    name = "NativeKlibWritingPhase",
    preActions = setOf(PerformanceNotifications.KlibWritingStarted),
    postActions = setOf(PerformanceNotifications.KlibWritingFinished, CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: NativeSerializationArtifact): NativeKlibSerializedArtifact {
        val (serializerOutput, configuration, phaseContext) = input
        val outputKlibPath = phaseContext.config.outputPath
        phaseContext.writeKlib(
            KlibWriterInput(serializerOutput, outputKlibPath, produceHeaderKlib = false, input.sdkFunctionManifest)
        )
        return NativeKlibSerializedArtifact(
            outputKlibPath = outputKlibPath,
            configuration = configuration,
        )
    }
}

