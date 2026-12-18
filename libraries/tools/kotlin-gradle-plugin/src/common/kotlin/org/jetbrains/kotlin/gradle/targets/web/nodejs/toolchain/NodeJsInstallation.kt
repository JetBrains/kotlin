/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain

import org.gradle.api.Task
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsExecutable
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.plugin.diagnostics.kotlinToolingDiagnosticsCollectorProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.setupKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.web.nodejs.BaseNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.web.nodejs.nodeJsEnvSpec
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.gradle.utils.property
import java.io.File

/**
 * Provides simple access to Node.js environment.
 *
 * Encapsulates modern [NodeJsToolchainService] infrastructure
 * and legacy one via [BaseNodeJsEnvSpec].
 *
 * This class is intended to be stored in task field, and later accessed
 * during task execution. Because it is a task input it must be annotated with [Nested].
 *
 * Factory method [createNodeJsInstallation] should be used to create [NodeJsInstallation]
 */
internal abstract class NodeJsInstallation : UsesKotlinToolingDiagnosticsParameters {

    @get:Nested
    internal abstract val nodeJsRequest: Property<NodeJsRequest>

    @get:Internal
    internal abstract val nodeJsToolchainService: Property<NodeJsToolchainService<*>>

    @get:Input
    @get:Optional
    internal abstract val legacyNodeJsExecutable: Property<String>

    @get:Internal
    val nodeJsExecutable: Provider<String> get() = nodeJsToolchainService.map { service ->
            if (service.isNodeJsToolchainDisabled()) {
                return@map legacyNodeJsExecutable.orNull
                    ?: failWith(KotlinToolingDiagnostics.NodeJsToolchainDisabled())
            }
            service.provision().executable.orNull
                ?: failWith(KotlinToolingDiagnostics.NodeJsExecutableNotProvisioned())
        }

    @get:Internal
    val bundledNpmCliFile: Provider<File> = nodeJsToolchainService.map { service ->
        if (service.isNodeJsToolchainDisabled()) return@map null
        return@map service.provision().findBundledNpmCliFile()
    }

    private fun NodeJsToolchainService<*>.provision(): NodeJsExecutable = request(nodeJsRequest.get()).get()

    /**
     * Reports the fatal [diagnostic], which fails the build at execution time.
     */
    private fun failWith(diagnostic: ExecutionTimeDiagnostic): Nothing {
        toolingDiagnosticsCollector.get().report(this, diagnostic)
        error(diagnostic.message)
    }
}

internal fun createNodeJsInstallation(task: Task, compilation: KotlinJsIrCompilation): NodeJsInstallation =
    @Suppress("DEPRECATION")
    createNodeJsInstallation(task, compilation.project.provider {
        compilation.nodeJsEnvSpec.executable.get()
    })

/**
 * @param legacyNodeJsExecutable is only called when the toolchain is disabled.
 */
internal fun createNodeJsInstallation(
    task: Task,
    legacyNodeJsExecutable: Provider<String>?,
): NodeJsInstallation {
    val project = task.project
    val objects = project.objects
    val nodeJsToolchainService = registerIfAbsent(project)
    task.usesService(nodeJsToolchainService)
    task.usesService(project.kotlinToolingDiagnosticsCollectorProvider)

    return objects.newInstance<NodeJsInstallation>().apply {
        this.nodeJsToolchainService.value(nodeJsToolchainService).disallowChanges()
        nodeJsRequest.value(project.requestDefaultNodeJs()).disallowChanges()
        this.legacyNodeJsExecutable.value(
            nodeJsToolchainService.flatMap { service ->
                if (legacyNodeJsExecutable != null && service.isNodeJsToolchainDisabled()) {
                    legacyNodeJsExecutable
                } else {
                    objects.property()
                }
            }
        ).disallowChanges()
        setupKotlinToolingDiagnosticsParameters(project)
    }
}
