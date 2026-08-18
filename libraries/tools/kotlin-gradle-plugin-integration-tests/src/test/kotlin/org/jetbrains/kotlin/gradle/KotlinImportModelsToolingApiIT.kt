/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.kotlin.dsl.kotlin
import org.gradle.tooling.BuildController
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.uklibs.PublisherConfiguration
import org.jetbrains.kotlin.gradle.uklibs.addPublishedProjectToRepositories
import org.jetbrains.kotlin.gradle.uklibs.publishJava
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.ModelRequest
import org.jetbrains.kotlin.importmodels.proto.*
import org.jetbrains.kotlin.importmodels.proto.action as actionModel
import org.jetbrains.kotlin.importmodels.proto.ActionKt.gradleTask as gradleTaskModel
import org.jetbrains.kotlin.importmodels.proto.sourceRoot as sourceRootModel
import java.io.Serializable
import kotlin.io.path.exists
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@JvmGradlePluginTests
class KotlinImportModelsToolingApiIT : KGPBaseTest() {
    // Configuration Cache and Isolated Projects compatibility is part of the Tooling API contract
    override val defaultBuildOptions = super.defaultBuildOptions.copy(
        configurationCache = BuildOptions.ConfigurationCacheValue.ENABLED,
        isolatedProjects = BuildOptions.IsolatedProjectsMode.ENABLED,
    )

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_0)
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    fun `Tooling API resolves sources for selected JVM binary dependencies`(gradleVersion: GradleVersion) {
        val producer = project("base-kotlin-jvm-library", gradleVersion) {
            buildScriptInjection {
                kotlinJvm.sourceSets.getByName("main").compileSource("class SourceArtifactFixture")
                java.withSourcesJar()
            }
        }.publishJava(PublisherConfiguration(group = "test.source.artifact", version = "1.0"))

        project("empty", gradleVersion) {
            addPublishedProjectToRepositories(producer)
            plugins {
                kotlin("jvm")
            }
            buildScriptInjection {
                project.dependencies.add("implementation", producer.rootCoordinate)
            }

            val sourceArtifacts = Result.parseFrom(
                runBuildAction(KotlinImportSourceArtifactsBuildAction(producer.rootCoordinate))
            ).model.unpack(SourceArtifactsModel::class.java)
            val entry = sourceArtifacts.entriesList.single()

            assertEquals(
                producer.rootCoordinate,
                entry.binaryDependency.coordinates.run { "$group:$module:$version" },
            )
            assertEquals(entry.binaryDependency, sourceArtifacts.parameters.binaryDependenciesList.single())
            assertEquals(
                listOf("${producer.name}-${producer.version}-sources.jar"),
                entry.artifactPathsList.map { path -> path.substringAfterLast('/') },
            )
            assertFalse(projectPath.resolve("build/classes/kotlin/main").exists())
        }
    }

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_0)
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    fun `Tooling API returns stable basic JVM import models`(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            buildScriptInjection {
                kotlinJvm.compilerOptions {
                    optIn.add("my.custom.OptInAnnotation")
                    freeCompilerArgs.add("-Xdebug")
                }
                val generateImportModelSources = project.tasks.register("generateImportModelSources") {
                    it.outputs.dir(project.layout.buildDirectory.dir("generated/import-models"))
                }
                kotlinJvm.sourceSets.getByName("main").generatedKotlin.srcDir(generateImportModelSources)
            }
            val first = runBuildAction(KotlinImportModelsBuildAction()).toModels()
            val second = runBuildAction(KotlinImportModelsBuildAction()).toModels()
            val base = first.base.model.unpack(BaseModel::class.java)
            val project = first.project.model.unpack(ProjectModel::class.java)
            val units = first.compilationUnits.map { it.model.unpack(CompilationUnitModel::class.java) }
            val compilerArguments = first.compilerArguments.map { it.model.unpack(CompilerArgumentsModel::class.java) }
            val dependencies = first.dependencies.map { it.model.unpack(DependenciesModel::class.java) }
            val main = units.single { it.name == "main" }
            val test = units.single { it.name == "test" }
            val mainDependencies = dependencies.single { it.parameters.compilationUnitId == main.parameters.compilationUnitId }
            val testDependencies = dependencies.single { it.parameters.compilationUnitId == test.parameters.compilationUnitId }

            assertEquals(KotlinImportModelIds.BASE, base.id)
            assertEquals(listOf("main", "test"), units.map { it.name })
            assertEquals(project.compilationUnitIdsList, units.map { it.parameters.compilationUnitId })
            assertEquals(project.compilationUnitIdsList, compilerArguments.map { it.parameters.compilationUnitId })
            assertEquals(project.compilationUnitIdsList, dependencies.map { it.parameters.compilationUnitId })
            assertTrue(compilerArguments.all { it.id == KotlinImportModelIds.COMPILER_ARGUMENTS })
            assertTrue(dependencies.all { it.id == KotlinImportModelIds.DEPENDENCIES })
            assertTrue(dependencies.all { it.parameters.scope == DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE })
            assertTrue(dependencies.all { it.parameters.coverage == DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL })
            assertTrue(dependencies.all { it.binaryDependenciesList.isNotEmpty() })
            assertEquals(emptyList(), mainDependencies.sourceDependenciesList)
            assertEquals(
                listOf(
                    DependenciesModelKt.sourceDependency {
                        kind = DependenciesModel.SourceDependencyKind.SOURCE_DEPENDENCY_KIND_FRIEND
                        targetCompilationUnitId = main.parameters.compilationUnitId
                    }
                ),
                testDependencies.sourceDependenciesList,
            )
            assertTrue("-Xdebug" in compilerArguments.first().argumentsList)
            assertTrue("-opt-in my.custom.OptInAnnotation" in compilerArguments.first().argumentsList.joinToString(" "))
            assertEquals(CompilationUnitModel.Platform.PLATFORM_JVM, units.first().platform)
            assertFalse(units.first().isTest)
            assertEquals(
                listOf(output("build/classes/kotlin/main", ":compileKotlin")),
                units.first().outputsList,
            )
            assertEquals(
                sourceRoots(
                    sourceRoot(
                        "build/generated/import-models",
                        SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED,
                        ":generateImportModelSources",
                    ),
                    sourceRoot("src/main/java"),
                    sourceRoot("src/main/kotlin"),
                ),
                units.first().sourceRootsList,
            )
            assertTrue(units.last().isTest)
            assertEquals(
                listOf(output("build/classes/kotlin/test", ":compileTestKotlin")),
                units.last().outputsList,
            )
            assertEquals(
                sourceRoots(sourceRoot("src/test/java"), sourceRoot("src/test/kotlin")),
                units.last().sourceRootsList,
            )
            assertEquals(project.compilationUnitIdsList, second.project.model.unpack(ProjectModel::class.java).compilationUnitIdsList)
            assertEquals(first.dependencies, second.dependencies)
        }
    }
}

private fun sourceRoots(vararg roots: SourceRoot): List<SourceRoot> = roots.toList()

private fun sourceRoot(
    path: String,
    kind: SourceRoot.Kind = SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE,
    vararg producingTaskPaths: String,
): SourceRoot = sourceRootModel {
    this.path = path
    this.kind = kind
    producingActions += producingTaskPaths.map(::gradleAction)
}

private fun gradleAction(taskPath: String): Action = actionModel {
    gradleAction = gradleTaskModel { this.taskPath = taskPath }
}

private fun output(path: String, vararg producingTaskPaths: String): CompilationUnitModel.Output = CompilationUnitModelKt.output {
    this.path = path
    producingActions += producingTaskPaths.map(::gradleAction)
}

private class KotlinImportModelsBuildAction : org.gradle.tooling.BuildAction<KotlinImportModelsBuildActionResult> {
    override fun execute(controller: BuildController): KotlinImportModelsBuildActionResult {
        fun request(modelId: String, parameters: ByteArray? = null): ByteArray = controller.getModel(
            KotlinGradleModel::class.java,
            ModelRequest::class.java,
        ) { request ->
            request.kotlinModelId = modelId
            request.kotlinModelParameters = parameters
        }.kotlinModelResult

        val base = request(KotlinImportModelIds.BASE)
        val projectInformation = request(KotlinImportModelIds.PROJECT_INFORMATION)
        val project = Result.parseFrom(projectInformation).model.unpack(ProjectModel::class.java)
        val compilationUnits = project.compilationUnitIdsList.map { compilationUnitId ->
            request(
                KotlinImportModelIds.COMPILATION_UNIT,
                CompilationUnitModelKt.parameters { this.compilationUnitId = compilationUnitId }.toByteArray(),
            )
        }
        val compilerArguments = project.compilationUnitIdsList.map { compilationUnitId ->
            request(
                KotlinImportModelIds.COMPILER_ARGUMENTS,
                CompilerArgumentsModelKt.parameters { this.compilationUnitId = compilationUnitId }.toByteArray(),
            )
        }
        val dependencies = project.compilationUnitIdsList.map { compilationUnitId ->
            request(
                KotlinImportModelIds.DEPENDENCIES,
                DependenciesModelKt.parameters {
                    this.compilationUnitId = compilationUnitId
                    scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
                }.toByteArray(),
            )
        }
        return KotlinImportModelsBuildActionResult(base, projectInformation, compilationUnits, compilerArguments, dependencies)
    }
}

private class KotlinImportSourceArtifactsBuildAction(
    private val coordinate: String,
) : org.gradle.tooling.BuildAction<ByteArray> {
    override fun execute(controller: BuildController): ByteArray {
        fun request(modelId: String, parameters: ByteArray? = null): ByteArray = controller.getModel(
            KotlinGradleModel::class.java,
            ModelRequest::class.java,
        ) { request ->
            request.kotlinModelId = modelId
            request.kotlinModelParameters = parameters
        }.kotlinModelResult

        val project = Result.parseFrom(request(KotlinImportModelIds.PROJECT_INFORMATION)).model.unpack(ProjectModel::class.java)
        val mainCompilationUnitId = project.compilationUnitIdsList.first()
        val dependencies = Result.parseFrom(
            request(
                KotlinImportModelIds.DEPENDENCIES,
                DependenciesModelKt.parameters {
                    compilationUnitId = mainCompilationUnitId
                    scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
                }.toByteArray(),
            )
        ).model.unpack(DependenciesModel::class.java)
        val selectedBinary = dependencies.binaryDependenciesList.singleOrNull { binary ->
            binary.coordinates.run { "$group:$module:$version" == coordinate }
        } ?: error("Published dependency '$coordinate' was not resolved: ${dependencies.unresolvedDependenciesList.joinToString { it.failureMessage }}")
        val parameters = SourceArtifactsModelKt.parameters {
            compilationUnitId = mainCompilationUnitId
            binaryDependencies += selectedBinary
        }
        return request(KotlinImportModelIds.SOURCE_ARTIFACTS, parameters.toByteArray())
    }
}

private data class KotlinImportModelsBuildActionResult(
    val base: ByteArray,
    val project: ByteArray,
    val compilationUnits: List<ByteArray>,
    val compilerArguments: List<ByteArray>,
    val dependencies: List<ByteArray>,
) : Serializable

private data class KotlinImportModelsModels(
    val base: Result,
    val project: Result,
    val compilationUnits: List<Result>,
    val compilerArguments: List<Result>,
    val dependencies: List<Result>,
)

private fun KotlinImportModelsBuildActionResult.toModels(): KotlinImportModelsModels = KotlinImportModelsModels(
    base = Result.parseFrom(base),
    project = Result.parseFrom(project),
    compilationUnits = compilationUnits.map(Result::parseFrom),
    compilerArguments = compilerArguments.map(Result::parseFrom),
    dependencies = dependencies.map(Result::parseFrom),
)
