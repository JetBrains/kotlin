/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline.jvm

import org.jetbrains.kotlin.backend.jvm.JvmIrCodegenFactory
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.progress.ProgressIndicatorAndCompilationCanceledStatus

object JvmCodegenPipelinePhase : PipelinePhase<JvmLoweredIrPipelineArtifact, JvmBackendPipelineArtifact>(
    name = JvmCodegenPipelinePhase::class.java.name,
    postActions = setOf(
        CheckCompilationErrors.CheckDiagnosticCollector
    )
) {
    override fun executePhase(input: JvmLoweredIrPipelineArtifact): JvmBackendPipelineArtifact {
        val (configuration, environmentFactory, mainClassFqName, codegenInputs) = input
        ProgressIndicatorAndCompilationCanceledStatus.checkCanceled()
        val outputs = codegenInputs.map(JvmIrCodegenFactory(configuration)::invokeCodegen)
        return JvmBackendPipelineArtifact(configuration, environmentFactory, mainClassFqName, outputs)
    }
}
