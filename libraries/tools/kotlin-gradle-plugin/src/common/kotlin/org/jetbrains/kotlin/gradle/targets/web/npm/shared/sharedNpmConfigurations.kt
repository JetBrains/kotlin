/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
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

internal val KotlinWebPlatformType.sharedNpmProjectElementsConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmProject", platformName, "elements")

internal val KotlinWebPlatformType.sharedNpmProjectConfigurationName: String
    get() = lowerCamelCaseName("kotlin", "sharedNpmProject", platformName)

internal val KotlinWebPlatformType.sharedNpmProjectResolverConfigurationName: String
    get() = lowerCamelCaseName(sharedNpmProjectConfigurationName, "resolver")

internal val KotlinWebPlatformType.setupSharedNpmProjectTaskName: String
    get() = lowerCamelCaseName("kotlin", platformName, "setupSharedNpmProject")

private const val NPM_DEPENDENCIES_REPORT_USAGE = "kotlinNpmDependenciesReport"

private const val SHARED_NPM_PROJECT_USAGE = "kotlinSharedNpmProject"

/** The artifact type of the directory the shared npm project is installed into. */
private const val SHARED_NPM_INSTALL_DIRECTORY_TYPE = "kotlin-shared-npm-install-directory"

/** The artifact type of the lock file of the installed shared npm project. */
private const val SHARED_NPM_LOCK_FILE_TYPE = "kotlin-shared-npm-lock-file"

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

private fun Project.sharedNpmProjectAttributes(attributes: AttributeContainer, platform: KotlinWebPlatformType) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, usageByName(SHARED_NPM_PROJECT_USAGE))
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
 * Offers the installed shared npm project of [platform] to the projects with JS or WasmJS targets.
 * Until the install task exists (KT-91655), it offers the assembled shared npm project instead.
 *
 * All targets of [platform] in all projects share one installation.
 * Each compilation is a workspace in it, see [KotlinJsIrCompilation.sharedNpmWorkspaceDirectory].
 *
 * The lock file is the primary artifact, and the installation directory is a secondary variant.
 * Both have the same attributes apart from the artifact type, so consumers must request one,
 * see [maybeCreateSharedNpmProjectResolver] and [sharedNpmInstallDirectory].
 *
 * @param[installDirectory] The directory the shared npm project is installed into, containing `node_modules`.
 * @param[lockFile] The lock file of the installation. Consumers use it as an input instead of `node_modules`.
 * @param[builtBy] The task that builds both artifacts. Declared explicitly,
 * because the installation directory is not a tracked output of the install task (KT-91655).
 */
internal fun Project.createSharedNpmProjectElements(
    platform: KotlinWebPlatformType,
    installDirectory: Provider<Directory>,
    lockFile: Provider<RegularFile>,
    builtBy: TaskProvider<*>,
) {
    configurations.createConsumable(platform.sharedNpmProjectElementsConfigurationName) {
        setInvisibleIfSupported()
        description = "The installed '${platform.platformName}' shared npm project."
        sharedNpmProjectAttributes(attributes, platform)
        outgoing.artifact(lockFile) { artifact ->
            artifact.type = SHARED_NPM_LOCK_FILE_TYPE
            artifact.builtBy(builtBy)
        }
        outgoing.variants.create("installDirectory") { variant ->
            variant.attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, SHARED_NPM_INSTALL_DIRECTORY_TYPE)
            variant.artifact(installDirectory) { artifact ->
                artifact.type = SHARED_NPM_INSTALL_DIRECTORY_TYPE
                artifact.builtBy(builtBy)
            }
        }
    }
}

/**
 * Resolves the installed shared npm project of [platform], offered by [createSharedNpmProjectElements].
 *
 * Requests the lock file, so resolving it without an artifact view is not ambiguous,
 * for example when a build resolves every resolvable configuration to write dependency locks.
 * [sharedNpmInstallDirectory] overrides the artifact type to select the installation directory.
 *
 * The project that provides it is added from the registry, see [addCollectorProjectFromRegistry].
 */
internal fun Project.maybeCreateSharedNpmProjectResolver(platform: KotlinWebPlatformType): Configuration {
    configurations.findResolvable(platform.sharedNpmProjectResolverConfigurationName)
        ?.let { return it }

    val sharedNpmProject = configurations.maybeCreateDependencyScope(platform.sharedNpmProjectConfigurationName) {
        setInvisibleIfSupported()
        description = "The project that installs the '${platform.platformName}' shared npm project."
    }
    addCollectorProjectFromRegistry(this, sharedNpmProject, platform)

    return configurations.createResolvable(platform.sharedNpmProjectResolverConfigurationName) {
        setInvisibleIfSupported()
        description =
            "Resolves the installed '${platform.platformName}' shared npm project from '${platform.sharedNpmProjectConfigurationName}'."
        extendsFrom(sharedNpmProject)
        sharedNpmProjectAttributes(attributes, platform)
        attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, SHARED_NPM_LOCK_FILE_TYPE)
    }
}

private fun Configuration.sharedNpmProjectFiles(artifactType: String): FileCollection =
    incoming.artifactView { view ->
        view.attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, artifactType)
    }.files

/**
 * The directory the shared npm project of [platform] is installed into.
 *
 * Only the location: it does not carry the task dependency on the installation,
 * because the installation's content must not be read before it completes.
 * Tasks that use the installation must also register [sharedNpmLockFile] as an input, which carries the task dependency.
 *
 * Fails when queried if no project provides the shared npm project.
 */
internal fun Project.sharedNpmInstallDirectory(platform: KotlinWebPlatformType): Provider<Directory> {
    val projectPath = path
    val installDirectories = maybeCreateSharedNpmProjectResolver(platform)
        .sharedNpmProjectFiles(SHARED_NPM_INSTALL_DIRECTORY_TYPE)
    return layout.dir(providers.provider {
        val directories = installDirectories.files
        directories.singleOrNull()
            ?: error("Expected one '${platform.platformName}' shared npm project for $projectPath, but found ${directories.size}: $directories")
    })
}

/**
 * The lock file of the installed shared npm project of [platform].
 *
 * Tasks that use the installation register it as an input, instead of `node_modules`.
 */
internal fun Project.sharedNpmLockFile(platform: KotlinWebPlatformType): FileCollection =
    maybeCreateSharedNpmProjectResolver(platform).incoming.files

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
