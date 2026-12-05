/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.hot

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.allFiles
import org.jetbrains.kotlin.cli.common.allowNoSourceFiles
import org.jetbrains.kotlin.cli.common.buildResolveAndCheckFir
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.collectSources
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.PerformanceNotifications
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelineArtifact
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.pipeline.AllModulesFrontendOutput
import org.jetbrains.kotlin.fir.pipeline.runPlatformCheckers

/**
 * The resident counterpart of `JvmFrontendPipelinePhase`: same body, same post-actions
 * (`CheckDiagnosticCollector` still aborts the transaction on errors), but the expensive
 * environment and the library sessions come from the resident [HotDependencyState] instead of
 * being rebuilt from scratch.
 *
 * The phase runs `collectSources` (which re-reads file contents from disk every time — the CLI
 * local VFS does not cache them), builds a fresh source session against the warm library
 * sessions, and resolves the whole module. Whole-module granularity means every change class
 * (signature changes, inline ripple, class shape, added/removed declarations, coroutines) is
 * handled with exactly the semantics of a cold compile; only the granularity is coarse, which
 * is a latency — not a correctness — property.
 */
class HotFrontendPipelinePhase(private val dependencies: HotDependencyState) :
    PipelinePhase<ConfigurationPipelineArtifact, JvmFrontendPipelineArtifact>(
        name = "HotFrontendPipelinePhase",
        postActions = setOf(PerformanceNotifications.AnalysisFinished, CheckCompilationErrors.CheckDiagnosticCollector),
    ) {
    override fun executePhase(input: ConfigurationPipelineArtifact): JvmFrontendPipelineArtifact? {
        val configuration = input.configuration
        val environment: VfsBasedProjectEnvironment = dependencies.projectEnvironment

        val sources = collectSources(configuration, environment)
        val allSources: List<KtSourceFile> = sources.allFiles
        if (allSources.isEmpty() && !configuration.allowNoSourceFiles) {
            configuration.report(CliDiagnostics.COMPILER_ARGUMENTS_ERROR, "No source files")
            return null
        }

        val sessionsWithSources = configuration.prepareJvmSessionsCached(dependencies, sources)

        val outputs = sessionsWithSources.map { sessionWithSources ->
            buildResolveAndCheckFir(sessionWithSources.session, sessionWithSources.files, configuration)
        }
        outputs.runPlatformCheckers(configuration.diagnosticsCollector)

        return JvmFrontendPipelineArtifact(
            AllModulesFrontendOutput(outputs),
            configuration,
            environment,
            allSources,
        )
    }
}
