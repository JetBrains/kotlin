/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Internal
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi

internal interface UsesKotlinToolingDiagnosticsParameters {
    @get:Internal
    val toolingDiagnosticsCollector: Property<KotlinToolingDiagnosticsCollector>

    @get:Internal
    val toolingDiagnosticsContext: Property<ToolingDiagnosticsContext>
}

/**
 * Use this interface to make your [Task] able to report [ExecutionTimeDiagnostic] from its actions.
 */
internal interface UsesKotlinToolingDiagnostics : UsesKotlinToolingDiagnosticsParameters, Task {
    @InternalKotlinGradlePluginApi
    fun reportDiagnostic(diagnostic: ExecutionTimeDiagnostic, reportOnce: Boolean = false) {
        toolingDiagnosticsCollector.get().report(this, diagnostic, reportOnce = reportOnce)
    }
}

/**
 * Use this interface to make your [TransformAction] able to report [ExecutionTimeDiagnostic].
 * You must use [setupKotlinToolingDiagnosticsParameters] to set up the parameters.
 */
internal interface TransformActionUsingKotlinToolingDiagnostics<P : TransformActionUsingKotlinToolingDiagnostics.Parameters> :
    TransformAction<P> {
    interface Parameters : TransformParameters, UsesKotlinToolingDiagnosticsParameters

    fun reportDiagnostic(diagnostic: ExecutionTimeDiagnostic) {
        parameters.toolingDiagnosticsCollector.get().report(parameters, diagnostic)
    }
}

/**
 * Use this interface to make your [BuildService] able to report [ExecutionTimeDiagnostic].
 * You must use [setupKotlinToolingDiagnosticsParameters] to set up the parameters.
 */
internal interface BuildServiceUsingKotlinToolingDiagnostics<P : BuildServiceUsingKotlinToolingDiagnostics.Parameters> :
    BuildService<P> {
    interface Parameters : BuildServiceParameters, UsesKotlinToolingDiagnosticsParameters

    fun reportDiagnostic(diagnostic: ExecutionTimeDiagnostic) {
        parameters.toolingDiagnosticsCollector.get().report(parameters, diagnostic)
    }
}

/**
 * Initializes diagnostics parameters without passing a [Project] reference.
 */
internal fun UsesKotlinToolingDiagnosticsParameters.setupKotlinToolingDiagnosticsParameters(
    collectorProvider: Provider<KotlinToolingDiagnosticsCollector>,
    context: ToolingDiagnosticsContext,
) {
    toolingDiagnosticsCollector.set(collectorProvider)
    toolingDiagnosticsContext.set(context)
}

/**
 * Initializes diagnostics parameters from [project].
 */
internal fun UsesKotlinToolingDiagnosticsParameters.setupKotlinToolingDiagnosticsParameters(project: Project) {
    setupKotlinToolingDiagnosticsParameters(
        project.kotlinToolingDiagnosticsCollectorProvider,
        project.toolingDiagnosticsContext,
    )
}
