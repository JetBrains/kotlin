/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFile
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.categoryByName
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages
import org.jetbrains.kotlin.gradle.plugin.mpp.archive.usesPlatformKlibsOf
import org.jetbrains.kotlin.gradle.plugin.mpp.disambiguateName
import org.jetbrains.kotlin.gradle.plugin.sources.KotlinDependencyScope.*
import org.jetbrains.kotlin.gradle.plugin.sources.compilationDependencyConfigurationByScope
import org.jetbrains.kotlin.gradle.plugin.usageByName
import org.jetbrains.kotlin.gradle.plugin.usesPlatformOf
import org.jetbrains.kotlin.gradle.targets.js.KotlinWasmTargetAttribute
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrCompilation
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.utils.*

internal val KotlinWebPlatformType.npmDependenciesReportConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "npmDependenciesReport", platformName)

internal val KotlinWebPlatformType.npmSharedDependenciesConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "npmSharedDependencies", platformName)

internal val KotlinWebPlatformType.npmDependenciesReportResolverConfigurationName: String
    get() = lowerCamelCaseName(npmDependenciesReportConfigurationName, "resolver")

internal val KotlinJsIrTarget.npmRuntimeDependenciesConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "npmRuntimeDependencies", disambiguationClassifier)

internal val KotlinJsIrCompilation.npmRuntimeDependenciesResolverConfigurationName: String
    get() = disambiguateName("npmRuntimeDependenciesResolver")

internal val KotlinWebPlatformType.sharedNpmProjectConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmProject", platformName)

internal val KotlinWebPlatformType.sharedNpmLockFileElementsConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmLockFile", platformName, "elements")

internal val KotlinWebPlatformType.sharedNpmInstallDirectoryElementsConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmInstallDirectory", platformName, "elements")

internal val KotlinWebPlatformType.sharedNpmLockFileResolverConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmLockFile", platformName, "resolver")

internal val KotlinWebPlatformType.sharedNpmInstallDirectoryResolverConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmInstallDirectory", platformName, "resolver")

private const val NPM_DEPENDENCIES_REPORT_USAGE = "kotlinNpmDependenciesReport"

private const val SHARED_NPM_LOCK_FILE_USAGE = "kotlinSharedNpmLockFile"

private const val SHARED_NPM_INSTALL_DIRECTORY_USAGE = "kotlinSharedNpmInstallDirectory"

/** Sets the attributes that tell the JS and the WasmJS npm dependency reports apart. */
private fun AttributeContainer.platformAttributes(platform: KotlinWebPlatformType) {
    when (platform) {
        KotlinWebPlatformType.JS -> attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        KotlinWebPlatformType.WasmJS -> {
            attribute(KotlinPlatformType.attribute, KotlinPlatformType.wasm)
            attribute(KotlinWasmTargetAttribute.wasmTargetAttribute, KotlinWasmTargetAttribute.js)
        }
    }
}

private fun Project.npmDependenciesReportAttributes(attributes: AttributeContainer, platform: KotlinWebPlatformType) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, usageByName(NPM_DEPENDENCIES_REPORT_USAGE))
    attributes.attribute(Category.CATEGORY_ATTRIBUTE, categoryByName(Category.LIBRARY))
    attributes.platformAttributes(platform)
}

private fun Project.sharedNpmProjectAttributes(
    attributes: AttributeContainer,
    platform: KotlinWebPlatformType,
    usage: String,
) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, usageByName(usage))
    attributes.attribute(Category.CATEGORY_ATTRIBUTE, categoryByName(Category.LIBRARY))
    attributes.platformAttributes(platform)
}

internal fun Project.maybeCreateNpmDependenciesReport(platform: KotlinWebPlatformType): Configuration =
    configurations.maybeCreateConsumable(platform.npmDependenciesReportConfigurationName) {
        setInvisibleIfSupported()
        description = "npm dependency reports of this project for the shared-npm-project."
        npmDependenciesReportAttributes(attributes, platform)
    }

internal fun Project.createNpmDependenciesReportResolver(platform: KotlinWebPlatformType): Configuration {
    val sharedDependencies = configurations.createDependencyScope(platform.npmSharedDependenciesConfigurationName) {
        setInvisibleIfSupported()
        description = "Projects contributing to the shared-npm-project."
    }

    return configurations.createResolvable(platform.npmDependenciesReportResolverConfigurationName) {
        setInvisibleIfSupported()
        description =
            "Resolves the '${platform.npmDependenciesReportConfigurationName}' npm dependency reports of the projects in '${platform.npmSharedDependenciesConfigurationName}'."
        extendsFrom(sharedDependencies.get())
        npmDependenciesReportAttributes(attributes, platform)
    }
}

/**
 * Creates consumable configurations for the installed shared npm project.
 */
internal fun createSharedNpmProjectElements(
    project: Project,
    platform: KotlinWebPlatformType,
    installDirectory: Provider<Directory>,
    lockFile: Provider<RegularFile>,
    npmInstallTask: TaskProvider<KotlinInstallNpmDependenciesTask>,
) {
    project.configurations.createConsumable(platform.sharedNpmLockFileElementsConfigurationName) {
        setInvisibleIfSupported()
        description = "The lock file of the installed '${platform.platformName}' shared npm project."
        project.sharedNpmProjectAttributes(attributes, platform, SHARED_NPM_LOCK_FILE_USAGE)
        outgoing.artifact(lockFile) {
            it.builtBy(npmInstallTask)
        }
    }
    project.configurations.createConsumable(platform.sharedNpmInstallDirectoryElementsConfigurationName) {
        setInvisibleIfSupported()
        description = "The install directory of the installed '${platform.platformName}' shared npm project."
        project.sharedNpmProjectAttributes(attributes, platform, SHARED_NPM_INSTALL_DIRECTORY_USAGE)
        // Location only, without `builtBy`: see `sharedNpmProjectDirectory`.
        outgoing.artifact(installDirectory)
    }
}

internal fun Project.maybeCreateSharedNpmLockFileResolver(platform: KotlinWebPlatformType): Configuration =
    maybeCreateSharedNpmProjectResolver(
        project = this,
        name = platform.sharedNpmLockFileResolverConfigurationName,
        usage = SHARED_NPM_LOCK_FILE_USAGE,
        configurationDescription = "Resolves the lock file of the installed '${platform.platformName}' shared npm project from '${platform.sharedNpmProjectConfigurationName}'.",
        platform = platform,
    )

internal fun Project.maybeCreateSharedNpmInstallDirectoryResolver(platform: KotlinWebPlatformType): Configuration =
    maybeCreateSharedNpmProjectResolver(
        project = this,
        name = platform.sharedNpmInstallDirectoryResolverConfigurationName,
        usage = SHARED_NPM_INSTALL_DIRECTORY_USAGE,
        configurationDescription = "Resolves the install directory of the installed '${platform.platformName}' shared npm project from '${platform.sharedNpmProjectConfigurationName}'.",
        platform = platform,
    )

/**
 * The resolvers of the lock file and of the install directory share one dependency scope,
 * which declares the project that provides the shared npm project.
 */
private fun maybeCreateSharedNpmProjectResolver(
    project: Project,
    name: String,
    usage: String,
    configurationDescription: String,
    platform: KotlinWebPlatformType,
): Configuration {
    project.configurations.findResolvable(name)
        ?.let { return it }

    val sharedNpmProject = project.configurations.maybeCreateDependencyScope(platform.sharedNpmProjectConfigurationName) {
        setInvisibleIfSupported()
        description = "The project that installs the '${platform.platformName}' shared npm project."
        addCollectorProjectFromRegistry(project, this, platform)
    }

    return project.configurations.createResolvable(name) {
        setInvisibleIfSupported()
        description = configurationDescription
        extendsFrom(sharedNpmProject)
        project.sharedNpmProjectAttributes(attributes, platform, usage)
    }
}

/**
 * Location only. It carries no task dependency, so tasks that read it must also take [sharedNpmProjectPackageLock] as an input.
 *
 * It cannot carry the task dependency: other tasks use locations inside it before the install runs,
 * for example as their output directory, and Gradle forbids querying a provider made from resolved artifacts
 * before the task that builds them has completed.
 *
 * Fails when queried if no project provides the shared npm project.
 */
internal fun Project.sharedNpmProjectDirectory(platform: KotlinWebPlatformType): Provider<Directory> {
    val projectPath = path
    val installDirectories = maybeCreateSharedNpmInstallDirectoryResolver(platform).incoming.files
    return layout.dir(installDirectories.elements.map { dirs ->
        dirs.singleOrNull()?.asFile
            ?: error("Expected one '${platform.platformName}' shared npm project for $projectPath, but found ${dirs.size}: $dirs")
    })
}

/**
 * Tasks track it instead of `node_modules`. It carries the task dependency on the install.
 */
internal fun Project.sharedNpmProjectPackageLock(platform: KotlinWebPlatformType): FileCollection =
    maybeCreateSharedNpmLockFileResolver(platform).incoming.files

/**
 * Offers [report] as the npm dependency report of [target] to projects that depend on this one.
 *
 * Not a variant of `runtimeElements`: it would inherit the klib's attributes, and consumers selecting `runtimeElements`
 * by name could not tell the report from the klib.
 */
internal fun Project.createNpmRuntimeDependenciesElements(
    target: KotlinJsIrTarget,
    report: Provider<RegularFile>,
) {
    configurations.createConsumable(target.npmRuntimeDependenciesConfigurationName) {
        setInvisibleIfSupported()
        description = "npm dependency report of $target, for the projects that depend on it."
        usesPlatformOf(target)
        attributes.attribute(Usage.USAGE_ATTRIBUTE, usageByName(KotlinUsages.KOTLIN_NPM_RUNTIME_DEPENDENCIES))
        attributes.attribute(Category.CATEGORY_ATTRIBUTE, categoryByName(Category.LIBRARY))
        outgoing.artifact(report)
    }
}

/**
 * Resolves the npm dependency report of project dependencies,
 * and falls back to the klib of other dependencies, see [KotlinUsages.KOTLIN_NPM_RUNTIME_DEPENDENCIES].
 */
internal fun Project.createNpmRuntimeDependenciesResolver(compilation: KotlinJsIrCompilation): Configuration =
    configurations.createResolvable(compilation.npmRuntimeDependenciesResolverConfigurationName) {
        setInvisibleIfSupported()
        description = "Resolves the runtime dependencies of $compilation to collect their npm dependencies."
        usesPlatformKlibsOf(compilation.target)
        attributes.attribute(Usage.USAGE_ATTRIBUTE, usageByName(KotlinUsages.KOTLIN_NPM_RUNTIME_DEPENDENCIES))
        attributes.attribute(Category.CATEGORY_ATTRIBUTE, categoryByName(Category.LIBRARY))
        listOf(API_SCOPE, IMPLEMENTATION_SCOPE, RUNTIME_ONLY_SCOPE).forEach { scope ->
            extendsFrom(compilationDependencyConfigurationByScope(compilation, scope))
        }
    }
