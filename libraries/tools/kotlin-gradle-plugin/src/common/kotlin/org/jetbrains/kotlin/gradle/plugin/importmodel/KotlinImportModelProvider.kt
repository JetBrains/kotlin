/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentSelector
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.internal.resolve.ModuleVersionResolveException
import org.gradle.jvm.JvmLibrary
import org.gradle.language.base.artifact.SourcesArtifact
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.internal.compatAccessor
import org.jetbrains.kotlin.gradle.plugin.ide.IdeCompilerArgumentsResolver
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.utils.currentBuildId
import org.jetbrains.kotlin.gradle.utils.invariantSeparatorsPathString
import org.jetbrains.kotlin.gradle.utils.lenientArtifactsView
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.*
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import java.io.File
import java.nio.file.Path
import java.nio.file.Paths

internal class KotlinImportModelProvider(
    private val project: Project,
) {
    fun baseInformation(): BaseModel = baseModel {
        id = KotlinImportModelIds.BASE
        pluginVersion = project.kotlinToolingVersion.toImportModelVersion()
        capabilities += BaseModel.Capability.CAPABILITY_JVM
    }

    fun projectInformation(): ProjectModel = projectModel {
        id = KotlinImportModelIds.PROJECT_INFORMATION
        compilationUnitIds += supportedCompilations().map { compilationUnitId(it.name) }
    }

    fun compilationUnit(id: CompilationUnitId): CompilationUnitModel {
        val compilation = compilation(id)
        val compileTask = compilation.compileTaskProvider.get() as KotlinCompile
        val compileAction = gradleAction(compileTask.path)
        return compilationUnitModel {
            this.id = KotlinImportModelIds.COMPILATION_UNIT
            parameters = CompilationUnitModelKt.parameters { compilationUnitId = id }
            name = compilation.name
            platform = CompilationUnitModel.Platform.PLATFORM_JVM
            isTest = compilation.name == KotlinCompilation.TEST_COMPILATION_NAME
            sourceRoots += sourceRoots(compilation)
            outputs += output(compileTask, compileAction)
        }
    }

    fun compilerArguments(id: CompilationUnitId): CompilerArgumentsModel {
        val compilation = compilation(id)
        return compilerArgumentsModel {
            this.id = KotlinImportModelIds.COMPILER_ARGUMENTS
            parameters = CompilerArgumentsModelKt.parameters { compilationUnitId = id }
            arguments += IdeCompilerArgumentsResolver.instance(project).resolveCompilerArguments(compilation).orEmpty()
        }
    }

    fun dependencies(parameters: DependenciesModel.Parameters): DependenciesModel {
        val compilation = compilation(parameters.compilationUnitId)
        val artifacts = dependencyArtifacts(compilation)

        return dependenciesModel {
            id = KotlinImportModelIds.DEPENDENCIES
            this.parameters = parameters
            binaryDependencies += artifacts.resolved.map(ResolvedDependency::dependency)
            unresolvedDependencies += artifacts.failures.mapNotNull(::toUnresolvedDependency)
            sourceDependencies += sourceDependencies(compilation)
        }
    }

    fun sourceArtifacts(parameters: SourceArtifactsModel.Parameters): SourceArtifactsModel {
        val resolvedDependencies = dependencyArtifacts(compilation(parameters.compilationUnitId)).resolved
        val resolvedDependenciesByBinary = resolvedDependencies.associateBy(ResolvedDependency::dependency)
        val selectedDependencies = parameters.binaryDependenciesList.map { binary ->
            resolvedDependenciesByBinary[binary]
                ?: throw UnsupportedImportModelParametersException("Unsupported binary dependency")
        }
        val componentByBinary = selectedDependencies.mapNotNull { selected ->
            val component = selected.artifact.id.componentIdentifier as? ModuleComponentIdentifier
                ?: return@mapNotNull null
            selected.dependency to component
        }.toMap()
        val sourcePathsByComponent = sourcePathsByComponent(componentByBinary.values.distinct())

        return sourceArtifactsModel {
            id = KotlinImportModelIds.SOURCE_ARTIFACTS
            this.parameters = parameters
            entries += parameters.binaryDependenciesList.mapNotNull { binary ->
                val component = componentByBinary[binary] ?: return@mapNotNull null
                val artifactPaths = sourcePathsByComponent[component]
                    .orEmpty()
                    .map { it.toPath().invariantSeparatorsPathString }
                    .distinct()
                    .sorted()
                if (artifactPaths.isEmpty()) return@mapNotNull null

                SourceArtifactsModelKt.entry {
                    binaryDependency = binary
                    this.artifactPaths += artifactPaths
                }
            }
        }
    }

    private fun compilation(id: CompilationUnitId): KotlinCompilation<*> =
        supportedCompilations().singleOrNull { compilationUnitId(it.name) == id }
            ?: error("Unknown Kotlin import compilation unit '${id.value}' for project '${project.path}'")

    private fun supportedCompilations() = listOf(
        KotlinCompilation.MAIN_COMPILATION_NAME,
        KotlinCompilation.TEST_COMPILATION_NAME,
    ).map { name -> project.kotlinJvmExtension.target.compilations.getByName(name) }

    private fun sourceDependencies(compilation: KotlinCompilation<*>): List<DependenciesModel.SourceDependency> {
        val supportedCompilations = supportedCompilations()
        return compilation.associatedCompilations
            .filter { it in supportedCompilations }
            .sortedBy { compilationUnitId(it.name).value }
            .map { associatedCompilation ->
                DependenciesModelKt.sourceDependency {
                    kind = DependenciesModel.SourceDependencyKind.SOURCE_DEPENDENCY_KIND_FRIEND
                    targetCompilationUnitId = compilationUnitId(associatedCompilation.name)
                }
            }
    }

    private fun dependencyArtifacts(compilation: KotlinCompilation<*>): DependencyArtifacts {
        val artifacts = compilation.internal.configurations.compileDependencyConfiguration.lenientArtifactsView
        val artifactsByFile = artifacts.artifacts.associateBy(ResolvedArtifactResult::getFile)
        val resolved = artifacts.artifactFiles.files.mapNotNull { file ->
            artifactsByFile[file]?.let { artifact ->
                artifact.toBinaryDependency()?.let { dependency -> ResolvedDependency(dependency, artifact) }
            }
        }
        return DependencyArtifacts(resolved, artifacts.failures)
    }

    private fun sourcePathsByComponent(components: List<ModuleComponentIdentifier>): Map<ModuleComponentIdentifier, List<File>> {
        if (components.isEmpty()) return emptyMap()
        return project.dependencies.createArtifactResolutionQuery()
            .forComponents(components)
            .withArtifacts(JvmLibrary::class.java, SourcesArtifact::class.java)
            .execute()
            .resolvedComponents
            .flatMap { component -> component.getArtifacts(SourcesArtifact::class.java).filterIsInstance<ResolvedArtifactResult>() }
            .mapNotNull { artifact ->
                (artifact.id.componentIdentifier as? ModuleComponentIdentifier)?.let { component -> component to artifact.file }
            }
            .groupBy({ (component, _) -> component }, { (_, file) -> file })
    }

    private fun ResolvedArtifactResult.toBinaryDependency(): BinaryDependency? = when (val component = id.componentIdentifier) {
        is ModuleComponentIdentifier -> binaryDependency {
            coordinates = mavenCoordinates {
                group = component.group
                module = component.module
                version = component.version
            }
            artifactPath = file.absolutePath
        }
        is ProjectComponentIdentifier -> {
            // TODO: Support project-to-project dependencies
            null
        }
        else -> binaryDependency {
            artifactPath = file.absolutePath
        }
    }

    private fun toUnresolvedDependency(failure: Throwable): DependenciesModel.Unresolved? {
        val selector = (failure as? ModuleVersionResolveException)?.selector as? ModuleComponentSelector ?: return null
        return DependenciesModelKt.unresolved {
            coordinates = mavenCoordinates {
                group = selector.group
                module = selector.module
                version = selector.version
            }
            failureMessage = runCatching { failure.message }.getOrNull()
                ?: "Failed to resolve dependency"
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun sourceRoots(compilation: KotlinCompilation<*>): List<SourceRoot> {
        fun roots(
            kind: SourceRoot.Kind,
            paths: Iterable<Path>,
            producingActions: (Path) -> List<Action> = { emptyList() },
        ) = paths.map { path ->
            sourceRoot {
                this.path = project.relativeProjectPath(path)
                this.kind = kind
                this.producingActions += producingActions(path)
            }
        }

        val generatedKotlin = compilation.defaultSourceSet.generatedKotlin
        val tasks = project.tasks
        return (
            roots(SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE, compilation.defaultSourceSet.kotlin.srcDirs.map(File::toPath)) +
                roots(SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED, generatedKotlin.srcDirs.map(File::toPath)) { sourceRoot ->
                    tasks
                        .filter { sourceRoot in it.outputs.files.files.map(File::toPath) }
                        .sortedBy { it.path }
                        .map { producer -> gradleAction(producer.path) }
                }
            )
            .sortedWith(compareBy(SourceRoot::getPath).thenBy(SourceRoot::getKindValue))
            .distinctBy(SourceRoot::getPath)
    }

    private fun output(compileTask: KotlinCompile, producingAction: Action): CompilationUnitModel.Output = CompilationUnitModelKt.output {
        path = project.projectDir.toPath()
            .relativize(compileTask.destinationDirectory.get().asFile.toPath())
            .invariantSeparatorsPathString
        producingActions += producingAction
    }

    private fun gradleAction(taskPath: String): Action = action {
        gradleAction = ActionKt.gradleTask { this.taskPath = taskPath }
    }

    private fun Project.relativeProjectPath(path: Path): String =
        Paths.get(relativePath(path.toFile())).invariantSeparatorsPathString

    private fun compilationUnitId(compilationName: String): CompilationUnitId {
        val buildPath = project.currentBuildId().compatAccessor(project).buildPath
        val targetKey = project.kotlinJvmExtension.target.targetName.ifEmpty { "jvm" }
        return compilationUnitId { value = compilationUnitIdValue(buildPath, project.path, targetKey, compilationName) }
    }
}

// Stable opaque format: percent-escape each component before joining with `|`
internal fun compilationUnitIdValue(
    buildPath: String,
    projectPath: String,
    targetKey: String,
    compilationName: String,
): String = listOf(buildPath, projectPath, targetKey, compilationName)
    .joinToString("|") { it.replace("%", "%25").replace("|", "%7C") }

private fun KotlinToolingVersion.toImportModelVersion(): Version = version {
    major = this@toImportModelVersion.major
    minor = this@toImportModelVersion.minor
    patch = this@toImportModelVersion.patch
    this@toImportModelVersion.classifier?.let { classifier = it }
}

private data class DependencyArtifacts(
    val resolved: List<ResolvedDependency>,
    val failures: Collection<Throwable>,
)

private data class ResolvedDependency(
    val dependency: BinaryDependency,
    val artifact: ResolvedArtifactResult,
)
