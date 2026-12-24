/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.FileCollectionDependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.attributes.Category
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.ConfigurableFileTree
import org.gradle.api.file.FileSystemLocation
import org.gradle.internal.resolve.ModuleVersionResolveException
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.utils.currentBuildId
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.ArtifactPath
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.classpathEntry
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.projectDependency
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.unresolved
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.artifactPath
import org.jetbrains.kotlin.importmodels.proto.binaryDependency
import org.jetbrains.kotlin.importmodels.proto.dependenciesModel
import org.jetbrains.kotlin.importmodels.proto.mavenCoordinates
import java.io.File
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

// Classpath additions and replacements are outside the model
internal fun Project.dependenciesImportModel(
    parameters: DependenciesModel.Parameters,
    unit: ImportModelUnit,
): DependenciesModel = when (parameters.coverage) {
    DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL -> resolvedDependenciesModel(parameters, unit)
    DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL -> declaredDependenciesModel(parameters, unit)
    else -> unservableRequest(
        Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
        "Kotlin import model '${KotlinImportModelIds.DEPENDENCIES}' does not serve coverage '${parameters.coverageValue}'",
    )
}

private fun Project.resolvedDependenciesModel(
    parameters: DependenciesModel.Parameters,
    unit: ImportModelUnit,
): DependenciesModel {
    // Resolving the configuration runs no tasks, so a project's artifact may not be built yet
    val artifacts = dependencyConfigurationOf(parameters, unit)
        .incoming.artifactView { view -> view.isLenient = true }
        .artifacts
    val knownRoots = importModelArtifactRoots()
    // Keep one entry per file. Its first occurrence in resolution order determines its position and component identity
    val rootedArtifacts = artifacts.artifacts.distinctBy { artifact -> artifact.file }
        .map { artifact -> artifact to artifact.file.toPath().toRootedArtifactPath(knownRoots) }
    // Ordered for byte stability
    val roots = rootedArtifacts.map { (_, rootedPath) -> rootedPath.root }.distinct().sorted()
    val rootIndexByRoot = roots.withIndex().associate { (index, root) -> root to index }
    val artifactRootPaths = roots.map(Path::invariantSeparatorsPathString)
    // Ordered for byte stability; the contract does not require it
    val unresolvedEntries = artifacts.failures
        .map(::toUnresolvedDependency)
        .distinct()
        .sortedWith(compareBy({ it.coordinates.group }, { it.coordinates.module }, { it.coordinates.version }, { it.failureMessage }))

    return dependenciesModel {
        id = KotlinImportModelIds.DEPENDENCIES
        this.parameters = parameters
        artifactRoots += artifactRootPaths
        classpathEntries += rootedArtifacts.map { (artifact, rootedPath) ->
            classpathEntryOf(artifact, rootedPath.toArtifactPath(rootIndexByRoot))
        }
        unresolvedDependencies += unresolvedEntries
    }
}

private fun Project.declaredDependenciesModel(
    parameters: DependenciesModel.Parameters,
    unit: ImportModelUnit,
): DependenciesModel {
    val declared = dependencyConfigurationOf(parameters, unit).allDependencies
    val projectPaths = declared.filterIsInstance<ProjectDependency>().filterNot(::isPlatform).map { it.path }.distinct()
    val knownRoots = importModelArtifactRoots()
    val rootedPaths = declared.filterIsInstance<FileCollectionDependency>().map { it.files }.filter(::isDeclaredByPath)
        .flatten().distinct().map { file -> file.toPath().toRootedArtifactPath(knownRoots) }
    val roots = rootedPaths.map { it.root }.distinct().sorted()
    val rootIndexByRoot = roots.withIndex().associate { (index, root) -> root to index }
    val currentBuildPath = currentBuildId().buildPath

    return dependenciesModel {
        id = KotlinImportModelIds.DEPENDENCIES
        this.parameters = parameters
        artifactRoots += roots.map(Path::invariantSeparatorsPathString)
        classpathEntries += projectPaths.map { path ->
            classpathEntry {
                project = projectDependency {
                    buildPath = currentBuildPath
                    projectPath = path
                }
            }
        }
        classpathEntries += rootedPaths.map { rootedPath ->
            classpathEntry { binary = binaryDependency { artifactPath = rootedPath.toArtifactPath(rootIndexByRoot) } }
        }
    }
}

private fun isPlatform(dependency: ProjectDependency): Boolean =
    dependency.attributes.getAttribute(Category.CATEGORY_ATTRIBUTE)?.name in setOf(Category.REGULAR_PLATFORM, Category.ENFORCED_PLATFORM)

// Reading any other source can resolve a configuration or fail
private fun isDeclaredByPath(source: Any): Boolean = when (source) {
    is ConfigurableFileCollection -> source.from.all(::isDeclaredByPath)
    is CharSequence, is File, is Path, is FileSystemLocation, is ConfigurableFileTree -> true
    else -> false
}

internal fun dependenciesRequestParameters(
    unit: ImportModelUnit,
    scope: DependenciesModel.Scope,
    coverage: DependenciesModel.Coverage,
): ByteArray = parameters {
    compilationUnitId = unit.id
    this.scope = scope
    this.coverage = coverage
}.toByteArray()

internal val ImportModelUnit.compileDependencyConfiguration: Configuration
    get() = compilation.internal.configurations.compileDependencyConfiguration

internal val ImportModelUnit.runtimeDependencyConfiguration: Configuration?
    get() = compilation.internal.configurations.runtimeDependencyConfiguration

internal val ImportModelUnit.compilerPluginDependencyConfiguration: Configuration
    get() = compilation.internal.configurations.pluginConfiguration

private fun dependencyConfigurationOf(
    parameters: DependenciesModel.Parameters,
    unit: ImportModelUnit,
): Configuration = when (parameters.scope) {
    DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE -> unit.compileDependencyConfiguration
    DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME -> unit.runtimeDependencyConfiguration
    DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN -> unit.compilerPluginDependencyConfiguration
    else -> null
} ?: unservableRequest(
    Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
    "Kotlin import model '${KotlinImportModelIds.DEPENDENCIES}' does not serve scope '${parameters.scopeValue}' " +
            "for compilation unit '${unit.id.value}'",
)

private fun classpathEntryOf(
    artifact: ResolvedArtifactResult,
    path: ArtifactPath,
): DependenciesModel.ClasspathEntry = classpathEntry {
    when (val component = artifact.id.componentIdentifier) {
        is ProjectComponentIdentifier -> project = projectDependency {
            buildPath = component.build.buildPath
            projectPath = component.projectPath
            this.artifactPath = path
        }

        is ModuleComponentIdentifier -> binary = binaryDependency {
            coordinates = mavenCoordinates {
                group = component.group
                module = component.module
                version = component.version
            }
            this.artifactPath = path
        }

        else -> binary = binaryDependency {
            this.artifactPath = path
        }
    }
}

private fun toUnresolvedDependency(failure: Throwable): DependenciesModel.Unresolved = unresolved {
    (failure.selectorOrNull() as? ModuleComponentSelector)?.let { selector ->
        coordinates = mavenCoordinates {
            group = selector.group
            module = selector.module
            version = selector.version
        }
    }
    failureMessage = failure.guardedMessage()?.takeIf(String::isNotBlank) ?: failure.javaClass.name
}

// TODO KT-92754 Read the selector from the public resolution result
private fun Throwable.selectorOrNull(): ComponentSelector? =
    (this as? ModuleVersionResolveException)?.selector

/** The failure's message, guarded because its getter can throw: https://github.com/gradle/gradle/issues/36284. */
private fun Throwable.guardedMessage(): String? = try {
    message
} catch (_: Exception) {
    null
}

private fun Project.importModelArtifactRoots(): List<Path> = listOf(
    gradle.gradleUserHomeDir.toPath(),
    isolated.rootProject.projectDirectory.asFile.toPath(),
)

private fun Path.toRootedArtifactPath(knownRoots: List<Path>): RootedArtifactPath {
    val knownRoot = knownRoots.firstOrNull { startsWith(it) }
    return when {
        knownRoot != null -> RootedArtifactPath(knownRoot, knownRoot.relativize(this).invariantSeparatorsPathString)
        parent != null -> RootedArtifactPath(parent, fileName.invariantSeparatorsPathString)
        // A filesystem root has no parent or file name, so it serves as its own root
        else -> RootedArtifactPath(this, "")
    }
}

private data class RootedArtifactPath(val root: Path, val relativePath: String)

private fun RootedArtifactPath.toArtifactPath(rootIndexByRoot: Map<Path, Int>): ArtifactPath = artifactPath {
    rootIndex = rootIndexByRoot.getValue(root)
    relativePath = this@toArtifactPath.relativePath
}
