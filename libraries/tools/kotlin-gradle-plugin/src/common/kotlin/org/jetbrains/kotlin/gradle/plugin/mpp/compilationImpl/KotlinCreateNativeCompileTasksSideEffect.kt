/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.compilationImpl

import org.gradle.api.plugins.BasePlugin
import org.jetbrains.kotlin.compilerRunner.btapi.konan.runKotlinNativeCompilerViaBuildToolsApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.artifacts.klibOutputDirectory
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.topLevelExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilationInfo
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.SubpluginEnvironment
import org.jetbrains.kotlin.gradle.plugin.addToAssemble
import org.jetbrains.kotlin.gradle.plugin.internal.BuildIdService
import org.jetbrains.kotlin.gradle.plugin.launchInStage
import org.jetbrains.kotlin.gradle.plugin.mpp.*
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinMetadataCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.crossCompilationSharedData
import org.jetbrains.kotlin.gradle.plugin.statistics.KotlinCrossCompilationMetrics
import org.jetbrains.kotlin.gradle.targets.native.toolchain.chooseKotlinNativeProvider
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.dependsOn
import org.jetbrains.kotlin.gradle.tasks.registerTask

/**
 * Will register (and configure) the corresponding [KotlinNativeCompile] task for a given
 * [AbstractKotlinNativeCompilation] (which includes shared native metadata and 'platform compilations')
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class)
internal val KotlinCreateNativeCompileTasksSideEffect = KotlinCompilationSideEffect<AbstractKotlinNativeCompilation> { compilation ->
    val project = compilation.project
    val extension = project.topLevelExtension
    val compilationInfo = KotlinCompilationInfo(compilation)
    val crossCompilationSharedData = compilation.crossCompilationSharedData
    val buildIdService = BuildIdService.registerIfAbsent(project)

    val kotlinNativeCompile = project.registerTask<KotlinNativeCompile>(
        compilation.compileKotlinTaskName,
        @Suppress("DEPRECATION")
        listOf(compilationInfo, compilation.compilerOptions.options)
    ) { task ->
        task.group = BasePlugin.BUILD_GROUP
        task.description = "Compiles a klibrary from the '${compilationInfo.compilationName}' " +
                "compilation in target '${compilationInfo.targetDisambiguationClassifier}'."
        val enabledOnCurrentHost = project.provider {
            compilation.crossCompilationOnCurrentHostSupported
        }

        task.onlyIf("Compilation of target '${compilationInfo.targetDisambiguationClassifier}' is supported on this host") {
            enabledOnCurrentHost.get()
        }

        task.onlyIf("Cross-compilation of target '${compilationInfo.targetDisambiguationClassifier}' with project dependencies is supported on this host") {
            crossCompilationSharedData.dataForAllDependencies.all { it.crossCompilationSupported }
        }

        task.crossCompilationMetadata.setFrom(crossCompilationSharedData.files)
        task.destinationDirectory.set(project.klibOutputDirectory(compilationInfo).dir("klib"))
        task.runViaBuildToolsApi
            .convention(project.runKotlinNativeCompilerViaBuildToolsApi)
            .finalizeValueOnRead()
        task.buildIdService.value(buildIdService).disallowChanges()
        task.generateCompilerRefIndex.value(false).disallowChanges() // CRI is not supported for K/N

        task.explicitApiMode.value(
            project.providers.provider {
                // Plugin explicitly does not configures 'explicitApi' mode for test sources
                // compilation, as test sources are not published
                if (compilationInfo.isMain) {
                    extension.explicitApi
                } else {
                    ExplicitApiMode.Disabled
                }
            }
        ).finalizeValueOnRead()
        task.returnValueCheckerMode.convention(
            // The return value checker mode applies to both production and test sources by default.
            // The test-specific mode is used only when it was explicitly configured.
            // Shared/intermediate native metadata compilations (e.g. 'nativeMain') are production code, not tests,
            // so they must use the production mode like 'isMain' compilations do.
            if (compilationInfo.isMain || compilationInfo.compilation is KotlinMetadataCompilation<*>) {
                extension.returnValueCheckerMode
            } else {
                extension.returnValueCheckerModeForTests.orElse(extension.returnValueCheckerMode)
            }
        ).finalizeValueOnRead()
        task.kotlinNativeProvider.set(
            enabledOnCurrentHost.map { enabled ->
                task.chooseKotlinNativeProvider(
                    enabled,
                    compilation.konanTarget,
                    project
                )
            }
        )
        task.kotlinCompilerArgumentsLogLevel
            .value(project.kotlinPropertiesProvider.kotlinCompilerArgumentsLogLevel)
            .finalizeValueOnRead()
        task.separateKmpCompilation.convention(project.kotlinPropertiesProvider.separateKmpCompilation)
    }

    (compilation as? KotlinNativeCompilation)?.let { nativeCompilation ->
        KotlinCrossCompilationMetrics.collectMetrics(project, nativeCompilation)
    }

    compilationInfo.classesDirs.from(kotlinNativeCompile.map { it.outputFile })
    project.tasks.named(compilation.compileAllTaskName).dependsOn(kotlinNativeCompile)
    project.addToAssemble(kotlinNativeCompile)
    compilation.addCompilerPlugins()
}

private fun AbstractKotlinNativeCompilation.addCompilerPlugins() {
    val project = target.project

    project.launchInStage(KotlinPluginLifecycle.Stage.AfterEvaluateBuildscript) {
        SubpluginEnvironment
            .loadSubplugins(project)
            .addSubpluginOptions(project, this@addCompilerPlugins)

        compileTaskProvider.configure {
            it.compilerPluginClasspath = this@addCompilerPlugins.configurations.pluginConfiguration
        }
    }
}
