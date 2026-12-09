/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.api.logging.Logger
import org.gradle.api.artifacts.component.ComponentSelector
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.internal.resolve.ModuleVersionResolveException
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.ArtifactPath
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.classpathEntry
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.projectDependency
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.unresolved
import org.jetbrains.kotlin.importmodels.proto.artifactPath
import org.jetbrains.kotlin.importmodels.proto.binaryDependency
import org.jetbrains.kotlin.importmodels.proto.dependenciesModel
import org.jetbrains.kotlin.importmodels.proto.mavenCoordinates
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/**
 * The compile configuration's leniently resolved artifacts for [unit], in resolution order,
 * and its failed module selections. Classpath additions and replacements are outside the model.
 */
internal fun Project.dependenciesImportModel(
    parameters: DependenciesModel.Parameters,
    unit: ImportModelUnit,
): DependenciesModel {
    // Resolving the configuration runs no tasks, so a project's artifact may not be built yet
    val artifacts = unit.compilation.internal.configurations.compileDependencyConfiguration
        .incoming.artifactView { view -> view.isLenient = true }
        .artifacts
    val artifactsByFile = artifacts.artifacts.associateBy { artifact -> artifact.file }

    val filesInOrder = artifacts.artifactFiles.files.toList()
    val knownRoots = importModelArtifactRoots()
    val rootedPaths = filesInOrder.map { file -> file.toPath().toRootedArtifactPath(knownRoots) }
    // One entry per distinct root, ordered for byte stability
    val roots = rootedPaths.map { it.root }.distinct().sorted()
    val rootIndexByRoot = roots.withIndex().associate { (index, root) -> root to index }

    return dependenciesModel {
        id = KotlinImportModelIds.DEPENDENCIES
        this.parameters = parameters
        artifactRoots += roots.map(Path::invariantSeparatorsPathString)
        classpathEntries += filesInOrder.zip(rootedPaths) { file, rootedPath ->
            classpathEntryOf(artifactsByFile.getValue(file), rootedPath.toArtifactPath(rootIndexByRoot))
        }
        val unresolvedByFailure = artifacts.failures.associateWith(::toUnresolvedDependency)
        logger.logUnmodeledFailures(unresolvedByFailure)
        // Ordered for byte stability; the contract does not require it
        unresolvedDependencies += unresolvedByFailure.values.filterNotNull()
            .sortedWith(compareBy({ it.coordinates.group }, { it.coordinates.module }, { it.coordinates.version }, { it.failureMessage }))
    }
}

/** The serialized parameters of the compile-classpath dependencies request for [unit]. */
internal fun dependenciesRequestParameters(unit: ImportModelUnit): ByteArray =
    parameters {
        compilationUnitId = unit.id
        scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
        coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
    }.toByteArray()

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

        // File dependencies and other components without Maven identity carry no coordinates
        else -> binary = binaryDependency {
            this.artifactPath = path
        }
    }
}

/**
 * Only failed module selections become unresolved entries; a module whose jar is absent
 * fails after its selection, not during it.
 */
private fun toUnresolvedDependency(failure: Throwable): DependenciesModel.Unresolved? {
    val selector = failure.selectorOrNull() as? ModuleComponentSelector ?: return null
    return unresolved {
        coordinates = mavenCoordinates {
            group = selector.group
            module = selector.module
            version = selector.version
        }
        failureMessage = failure.guardedMessage() ?: "Failed to resolve dependency"
    }
}

private fun Logger.logUnmodeledFailures(unresolvedByFailure: Map<Throwable, DependenciesModel.Unresolved?>) {
    if (!isDebugEnabled) return
    unresolvedByFailure.forEach { (failure, unresolved) ->
        if (unresolved == null) {
            // The selector is a plain field read, so the log names a failed project
            // selection even when the failure's message getter throws
            debug(
                "Kotlin import model 'dependencies' does not serve resolution failure: {}: {}{}",
                failure.javaClass.name,
                failure.selectorOrNull()?.let { "[$it] " } ?: "",
                failure.guardedMessage() ?: "no message",
            )
        }
    }
}

/** The failed selection's identity, null when the failure carries none. */
private fun Throwable.selectorOrNull(): ComponentSelector? =
    (this as? ModuleVersionResolveException)?.selector

/** The failure's message, or null if its getter throws an [Exception] (https://github.com/gradle/gradle/issues/36284). */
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
        // A filesystem root has no parent or file name: it is its own root with no relative part
        else -> RootedArtifactPath(this, "")
    }
}

private data class RootedArtifactPath(val root: Path, val relativePath: String)

private fun RootedArtifactPath.toArtifactPath(rootIndexByRoot: Map<Path, Int>): ArtifactPath = artifactPath {
    rootIndex = rootIndexByRoot.getValue(root)
    relativePath = this@toArtifactPath.relativePath
}
