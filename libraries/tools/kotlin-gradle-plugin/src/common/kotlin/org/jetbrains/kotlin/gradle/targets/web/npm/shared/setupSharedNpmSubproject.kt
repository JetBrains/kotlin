/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("TYPEALIAS_EXPANSION_DEPRECATION")

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.bundling.Jar
import org.jetbrains.kotlin.gradle.npm.KotlinNpmDependency
import org.jetbrains.kotlin.gradle.npm.KotlinNpmDependency.DependencyType
import org.jetbrains.kotlin.gradle.npm.npmDependenciesCollector
import org.jetbrains.kotlin.gradle.plugin.mpp.disambiguateName
import org.jetbrains.kotlin.gradle.plugin.mpp.fileExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.isMain
import org.jetbrains.kotlin.gradle.targets.KotlinTargetSideEffect
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetType
import org.jetbrains.kotlin.gradle.targets.js.NpmPackageVersion
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmDependencyDeprecated
import org.jetbrains.kotlin.gradle.targets.js.npm.NpmProject
import org.jetbrains.kotlin.gradle.targets.js.npm.RequiresNpmDependenciesTask
import org.jetbrains.kotlin.gradle.targets.js.npm.toKotlinNpmDependency
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.WebIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.SHARED_NPM_PACKAGES_DIRECTORY
import org.jetbrains.kotlin.gradle.targets.web.webIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.tasks.configureByName
import org.jetbrains.kotlin.gradle.tasks.registerTask
import org.jetbrains.kotlin.gradle.utils.withType

internal val SetupNpmDependencyReportSideEffect = KotlinTargetSideEffect { target ->
    if (target !is KotlinJsIrTarget) return@KotlinTargetSideEffect
    val platform = target.webPlatformType
        ?: return@KotlinTargetSideEffect

    val project = target.project
    val platformDirectoryName = platform.platformName

    project.registerWithSharedNpmProjectsRegistry(platform)
    project.applySharedNpmProjectWithoutEcosystemPlugin()
    val npmDependenciesReport = project.maybeCreateNpmDependenciesReport(platform)
    project.maybeCreateSharedNpmLockFileResolver(platform)
    project.maybeCreateSharedNpmInstallDirectoryResolver(platform)
    if (project.webIsolatedProjectsSupport == WebIsolatedProjectsSupport.Preview) {
        project.useSharedNpmLockFile(target, platform)
    }

    target.compilations.all { compilation ->
        val npmRuntimeDependenciesResolver = project.createNpmRuntimeDependenciesResolver(compilation)
        val reportTask = project.registerTask<KotlinNpmDependencyReportTask>(compilation.npmDependenciesReportTaskName) { task ->
            task.description = "Collects the npm dependencies of $compilation."
            task.target.convention(platformDirectoryName)
            task.compilation.configure(project, compilation, npmRuntimeDependenciesResolver)
            task.outputFile.convention(
                project.layout.buildDirectory.file(
                    compilation.outputModuleName.map { "kotlin-npm/$platformDirectoryName/npm-dep-reports/$it/$NPM_DEPENDENCY_REPORT_FILE_NAME" }
                )
            )
        }

        val reportFile = reportTask.flatMap { it.outputFile }
        npmDependenciesReport.outgoing.artifact(reportFile)
        if (compilation.isMain()) {
            project.createNpmRuntimeDependenciesElements(target, reportFile)
            if (project.webIsolatedProjectsSupport == WebIsolatedProjectsSupport.Preview) {
                // TODO: Stop doing that, see KT-89806
                val convertTask =
                    project.registerTask<ConvertReportJsonToPackageJsonTask>(compilation.convertReportJsonToPackageJsonTaskName) { task ->
                        task.description = "Converts the npm dependency report of $compilation to the package.json of its klib."
                        task.reportFile.convention(reportFile)
                        task.packageVersion.convention(project.provider { project.version.toString() })
                        task.packageJsonFile.convention(
                            project.layout.buildDirectory.file("tmp/${task.name}/${NpmProject.PACKAGE_JSON}")
                        )
                        task.extension.convention(compilation.fileExtension)
                    }
                val packageJsonFile = convertTask.flatMap { it.packageJsonFile }
                val hasNpmDependencies = reportTask.flatMap { it.compilation.directUserDependencies }.map { it.isNotEmpty() }
                project.tasks.configureByName<Jar>(target.artifactsTaskName) { klibTask ->
                    klibTask.from(hasNpmDependencies.map { if (it) listOf(packageJsonFile) else emptyList() })
                }
            }
        }
    }
}

/**
 * `null` for WASI, which doesn't use npm.
 */
internal val KotlinJsIrTarget.webPlatformType: KotlinWebPlatformType?
    get() = when (wasmTargetType) {
        null -> KotlinWebPlatformType.JS
        KotlinWasmTargetType.JS -> KotlinWebPlatformType.WasmJS
        KotlinWasmTargetType.WASI -> null
    }

/**
 * Named after [KotlinJsIrCompilation.outputModuleName] by [KotlinSetupSharedNpmProjectTask].
 *
 * npm hoists workspace dependencies into the installation's `node_modules`.
 * Node.js finds them by walking up from the workspace.
 *
 * Fails when queried for WASI compilations.
 */
internal fun KotlinJsIrCompilation.sharedNpmWorkspaceDirectory(): Provider<Directory> {
    val platform = target.webPlatformType
        ?: return project.provider { error("$this does not use npm, so it has no npm workspace") }
    return project.sharedNpmInstallDirectory(platform).zip(outputModuleName) { installDirectory, moduleName ->
        installDirectory.dir("$SHARED_NPM_PACKAGES_DIRECTORY/$moduleName")
    }
}

private val KotlinJsIrCompilation.npmDependenciesReportTaskName: String
    get() = disambiguateName("npmDependenciesReport")

/**
 * Tasks of [target] that use npm dependencies track the lock file instead of `node_modules`.
 * The lock file also carries their task dependency on the install.
 */
private fun Project.useSharedNpmLockFile(target: KotlinJsIrTarget, platform: KotlinWebPlatformType) {
    val lockFile = sharedNpmLockFile(platform)
    tasks.withType<RequiresNpmDependenciesTask>().configureEach { task ->
        if (task.compilation.target == target) {
            task.npmDependenciesLockFiles.from(lockFile)
        }
    }
}

internal val KotlinJsIrCompilation.convertReportJsonToPackageJsonTaskName: String
    get() = disambiguateName("convertReportJsonToPackageJson")

private fun CompilationNpmDependencies.configure(
    project: Project,
    compilation: KotlinJsIrCompilation,
    npmRuntimeDependenciesResolver: Configuration,
) {
    moduleName.convention(compilation.outputModuleName)
    directUserDependencies.convention(project.provider {
        collectDirectDeclaredNpmDependencies(
            compilation,
            npmRuntimeDependenciesResolver,
            project.providers,
        )
    })
    npmToolingDependencies.convention(project.provider { project.collectDevNpmDependencies(compilation) })
    val runtimeDependencies = npmRuntimeDependenciesResolver.incoming.artifacts.resolvedArtifacts
    dependencyReports.from(runtimeDependencies.map { npmDependencyReportFiles(it, reports = true) })
    dependenciesWithoutReport.from(runtimeDependencies.map { npmDependencyReportFiles(it, reports = false) })
}

private fun collectDirectDeclaredNpmDependencies(
    compilation: KotlinJsIrCompilation,
    npmRuntimeDependenciesResolver: Configuration,
    providers: ProviderFactory,
): Set<KotlinNpmDependency> {
    val fromCollectors = (compilation.allAssociatedCompilations + compilation)
        .flatMap { it.allKotlinSourceSets }
        .flatMap { sourceSet -> sourceSet.npmDependenciesCollector.npmDependencies.get() }
    val fromConfigurations = npmRuntimeDependenciesResolver.allDependencies
        .withType(NpmDependencyDeprecated::class.java)
        .map { it.toKotlinNpmDependency(providers) }
    return (fromCollectors + fromConfigurations).toSet()
}

private fun Project.collectDevNpmDependencies(compilation: KotlinJsIrCompilation): Set<KotlinNpmDependency> =
    tasks.withType<RequiresNpmDependenciesTask>()
        .filter { task ->
            task.enabled &&
                    task.compilation.disambiguatedName == compilation.disambiguatedName &&
                    !(task is KotlinJsTest && task.testFramework == null)
        }
        .flatMap { it.requiredNpmDependencies }
        .filterIsInstance<NpmPackageVersion>()
        .mapTo(mutableSetOf()) {
            KotlinNpmDependency(
                it.name,
                DependencyType.DEV,
                provider { it.version },
            )
        }
