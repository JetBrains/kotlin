/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.GradleException
import org.gradle.kotlin.dsl.kotlin
import org.gradle.tooling.BuildAction
import org.gradle.tooling.BuildController
import org.gradle.tooling.UnknownModelException
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.importmodel.importModelRequestFileKey
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.ModelRequest
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitId
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.parameters as dependenciesParameters
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.DisplayName
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val MAIN_UNIT_ID = ":|jvm|main"

@MustRunOnChangesInGradle
class KotlinImportModelsToolingApiIT : KGPBaseTest() {
    @GradleTest
    @JvmGradlePluginTests
    fun `serves the enumerated requests over the Tooling API`(gradleVersion: GradleVersion) {
        // The CRI flag defaults to !isCiBuild(), so the walk pins it to keep the goldens stable
        modelRetrievalBuildOptions().map { it.copy(generateCompilerRefIndex = false) }.forEach { buildOptions ->
            project(
                projectName = "simpleProject",
                gradleVersion = gradleVersion,
                buildOptions = buildOptions,
            ) {
                exposeKotlinImportModelRequests()
                failWhenRealizedUnrelatedTask()

                // A probe with an unknown field in the parameters rides the tolerated field,
                // so the last probe answers a model, not an error
                val toleratedParameters = parameters {
                    compilationUnitId = compilationUnitId { value = MAIN_UNIT_ID }
                }.toByteArray() + byteArrayOf(0xf8.toByte(), 0x07, 0x01)
                val action = KotlinImportModelsBuildAction(
                    probeRequests = listOf(
                        KotlinImportModelRequestImpl("unknownModel", null),
                        KotlinImportModelRequestImpl(null, null),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.BASE, byteArrayOf(0)),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.BASE, ByteArray(0)),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, null),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, byteArrayOf(-1, -1, -1)),
                        // Zero-length parameters on the compilation unit carry nothing, so it answers like absent ones
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, ByteArray(0)),
                        KotlinImportModelRequestImpl(
                            KotlinImportModelIds.COMPILATION_UNIT,
                            parameters {
                                compilationUnitId = compilationUnitId { value = ":|jvm|foreignUnit" }
                            }.toByteArray(),
                        ),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, toleratedParameters),
                    )
                )
                val first = runBuildAction(action)
                val second = runBuildAction(action)

                val servedIds = first.enumeratedResponses.map { it.request.modelId }
                assertTrue(KotlinImportModelIds.BASE in servedIds)
                assertTrue(KotlinImportModelIds.PROJECT_INFORMATION in servedIds)
                assertTrue(KotlinImportModelIds.COMPILATION_UNIT in servedIds)

                first.enumeratedResponses.forEach { response ->
                    assertServesItsGolden(response, projectPath, "simpleProject")
                }
                assertServesEveryGoldenOnce(first, "simpleProject")

                // Bad requests answer their error types; the call itself never fails
                assertEquals(
                    listOf(
                        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
                        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
                        Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
                        // Zero-length bytes count as parameters, so a parameterless model rejects them too
                        Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
                        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
                        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
                        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
                        Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
                    ),
                    first.probeResponses.dropLast(1).map { it.errorType() },
                )
                // An unknown field in the parameters is tolerated: the model still serves,
                // and the echoed parameters keep the tolerated field
                val toleratedResponse = first.probeResponses.last()
                assertEquals(Result.ResultCase.MODEL, Result.parseFrom(toleratedResponse.resultBytes).resultCase)
                assertImportModelParametersEchoed(toleratedResponse)
                assertEquals(
                    Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
                    Result.parseFrom(first.resultWithoutRequest).error.errorType,
                )

                // The served bytes are identical across walks; with the configuration cache
                // plus Isolated Projects the second walk can come from the cache
                assertEquals(
                    first.enumeratedResponses.map { it.request.modelId },
                    second.enumeratedResponses.map { it.request.modelId },
                )
                first.enumeratedResponses.zip(second.enumeratedResponses).forEach { (firstResponse, secondResponse) ->
                    assertContentEquals(firstResponse.request.parameters, secondResponse.request.parameters)
                    assertContentEquals(firstResponse.resultBytes, secondResponse.resultBytes)
                }
                assertContentEquals(first.resultWithoutRequest, second.resultWithoutRequest)
            }
        }
    }

    @GradleTest
    @JvmGradlePluginTests
    fun `serves the units of a project with generated sources and test fixtures`(gradleVersion: GradleVersion) {
        modelRetrievalBuildOptions().forEach { buildOptions ->
            project(projectName = "importModelsJvmProject", gradleVersion = gradleVersion, buildOptions = buildOptions) {
                addKotlinGeneratedSources()
                exposeKotlinImportModelRequests()
                failWhenRealizedUnrelatedTask()

                val first = runBuildAction(KotlinImportModelsBuildAction())

                // Every request of the richer shape serves its golden, parameters echoed
                first.enumeratedResponses.forEach { response ->
                    assertServesItsGolden(response, projectPath, "importModelsJvmProject")
                }
                assertServesEveryGoldenOnce(first, "importModelsJvmProject")
            }
        }
    }

    @GradleTest
    @JvmGradlePluginTests
    fun `a project without the Kotlin plugin serves no model`(gradleVersion: GradleVersion) {
        project(projectName = "empty", gradleVersion = gradleVersion) {
            // assertFailsWith would catch the Windows abort, so the skip must come before it
            assumeBuildActionsSupported()
            // The Tooling API fails the build action, with the request's UnknownModelException as the cause
            val failure = assertFailsWith<Throwable> { runBuildAction(KotlinGradleModelBuildAction()) }
            assertIs<UnknownModelException>(failure.cause)
        }
    }

    @GradleTest
    @JvmGradlePluginTests
    @DisplayName("serves a subproject's own unit ids and rejects a sibling project's")
    fun `a subproject serves its own units and rejects a sibling's`(gradleVersion: GradleVersion) {
        // CRI off, so the served models stay the same locally and on CI
        modelRetrievalBuildOptions().map { it.copy(generateCompilerRefIndex = false) }.forEach { buildOptions ->
            project(projectName = "importModelsJvmSubprojects", gradleVersion = gradleVersion, buildOptions = buildOptions) {
                subprojects("appA", "appB").forEach {
                    it.exposeKotlinImportModelRequests()
                    it.failWhenRealizedUnrelatedTask()
                }

                val appAMainId = mainCompilationIdOf("appA")
                val appBMainId = mainCompilationIdOf("appB")
                assertNotEquals(appAMainId, appBMainId)

                assertServesOwnUnitsAndRejectsSibling(
                    serveUnitsOf(subproject = "appA", ownId = appAMainId, foreignId = appBMainId),
                    ownRoot = "src/a/kotlin",
                    siblingRoot = "src/b/kotlin",
                    siblingRootRelativeToProject = "../appB/src/b/kotlin",
                )
                assertServesOwnUnitsAndRejectsSibling(
                    serveUnitsOf(subproject = "appB", ownId = appBMainId, foreignId = appAMainId),
                    ownRoot = "src/b/kotlin",
                    siblingRoot = "src/a/kotlin",
                    siblingRootRelativeToProject = "../appA/src/a/kotlin",
                )
            }
        }
    }

    @GradleTest
    @JvmGradlePluginTests
    @DisplayName("reports the compiler release the compilerVersion extension property selects")
    fun `a compilation unit reports the compiler release the extension selects`(gradleVersion: GradleVersion) {
        // CRI off: the selected release may not support it
        val selectedRelease = TestVersions.Kotlin.STABLE_RELEASE
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(generateCompilerRefIndex = false),
            compilerVersion = selectedRelease,
        ) {
            assertNotEquals(buildOptions.kotlinVersion, selectedRelease)
            exposeKotlinImportModelRequests()
            failWhenRealizedUnrelatedTask()

            val walk = runBuildAction(
                KotlinImportModelsBuildAction(
                    probeRequests = listOf(
                        KotlinImportModelRequestImpl(
                            KotlinImportModelIds.COMPILATION_UNIT,
                            parameters { compilationUnitId = compilationUnitId { value = MAIN_UNIT_ID } }.toByteArray(),
                        ),
                    ),
                ),
            )

            val compilerVersion = Result.parseFrom(walk.probeResponses.single().resultBytes)
                .model.unpack(CompilationUnitModel::class.java).compilerVersion
            val expected = KotlinToolingVersion(selectedRelease)
            assertEquals(expected.major, compilerVersion.major)
            assertEquals(expected.minor, compilerVersion.minor)
            assertEquals(expected.patch, compilerVersion.patch)
            // A stable release carries no classifier
            assertFalse(compilerVersion.hasClassifier())
        }
    }

    @GradleTest
    @JvmGradlePluginTests
    fun `an included build's project entry identifies the producing build and project`(gradleVersion: GradleVersion) {
        modelRetrievalBuildOptions().forEach { buildOptions ->
            project(projectName = "importModelsJvmIncludedBuild", gradleVersion = gradleVersion, buildOptions = buildOptions) {
                exposeKotlinImportModelRequests()
                failWhenRealizedUnrelatedTask()

                // Gradle substitutes the module with the included build's `:library` project, so
                // the entry's own paths identify the producer across the build boundary
                val projectEntry = serveMainDependencies().classpathEntriesList.single { it.hasProject() }.project
                assertEquals(":tools", projectEntry.buildPath)
                assertEquals(":library", projectEntry.projectPath)
                // Only resolution substitutes the module, so LOCAL leaves it out
                assertEquals(
                    emptyList<DependenciesModel.ClasspathEntry>(),
                    serveMainDependencies(DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL).classpathEntriesList,
                )

                // The test fixtures plugin declares the project itself as the fixtures' dependency
                val fixturesParameters = dependenciesParameters {
                    compilationUnitId = compilationUnitId { value = ":tools|:library|jvm|testFixtures" }
                    scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL
                }.toByteArray()
                val localEntry = Result.parseFrom(runBuildAction(IncludedLibraryDependenciesBuildAction(fixturesParameters)))
                    .model.unpack(DependenciesModel::class.java).classpathEntriesList.single().project
                assertEquals(":tools", localEntry.buildPath)
                assertEquals(":library", localEntry.projectPath)
            }
        }
    }

    @GradleTest
    @GradleTestVersions(additionalVersions = [TestVersions.Gradle.G_9_2])
    @JvmGradlePluginTests
    fun `keeps the classpath beside a resolution failure whose message getter throws`(gradleVersion: GradleVersion) {
        // The wrapper's failed selection carries the failure whose message getter throws an NPE
        // before Gradle 9.6: https://github.com/gradle/gradle/issues/36284
        // 9.2.1 is additionally pinned as a confirmed-affected version
        modelRetrievalBuildOptions().forEach { buildOptions ->
            project(projectName = "empty", gradleVersion = gradleVersion, buildOptions = buildOptions) {
                plugins { kotlin("jvm") }
                exposeKotlinImportModelRequests()
                failWhenRealizedUnrelatedTask()
                buildScriptInjection {
                    project.dependencies.add("implementation", "androidx.room:room-sqlite-wrapper:2.8.3")
                    project.dependencies.add("implementation", "androidx.room:room-runtime:2.8.3")
                }

                val model = serveMainDependencies()
                // room-runtime resolves as its JVM variant, `room-runtime-jvm`
                assertContains(
                    model.classpathEntriesList
                        .filter { it.hasBinary() && it.binary.hasCoordinates() }
                        .map { it.binary.coordinates.module },
                    "room-runtime-jvm",
                )
                val unresolved = model.unresolvedDependenciesList.single()
                assertEquals("androidx.room", unresolved.coordinates.group)
                assertEquals("room-sqlite-wrapper", unresolved.coordinates.module)
                assertTrue(unresolved.failureMessage.isNotEmpty())
            }
        }
    }
}

// Retrieval realizes no task beyond the models' needs: an unrelated task whose
// configuration fails breaks the walk the moment anything realizes it
private fun GradleProject.failWhenRealizedUnrelatedTask() = buildScriptInjection {
    project.tasks.register("unrelatedFailsWhenRealized") {
        throw GradleException("the import model retrieval realized an unrelated task")
    }
}

private fun TestProject.probeSubprojectModels(
    subproject: String,
    probeRequests: List<KotlinImportModelRequest>,
): KotlinImportModelsBuildActionResult = runBuildAction(
    KotlinImportModelsBuildAction(probeRequests),
    targetProjectDir = projectPath.resolve(subproject).toFile(),
)

private fun TestProject.mainCompilationIdOf(subproject: String): CompilationUnitId =
    Result.parseFrom(
        probeSubprojectModels(subproject, listOf(KotlinImportModelRequestImpl(KotlinImportModelIds.PROJECT_INFORMATION, null)))
            .probeResponses.single().resultBytes,
    )
        .model.unpack(ProjectModel::class.java)
        .compilationUnitIdsList.single { it.value.endsWith("|main") }

private fun TestProject.serveUnitsOf(
    subproject: String,
    ownId: CompilationUnitId,
    foreignId: CompilationUnitId,
): KotlinImportModelsBuildActionResult = probeSubprojectModels(
    subproject,
    listOf(
        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, unitParametersOf(ownId)),
        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, unitParametersOf(foreignId)),
    ),
)

private fun unitParametersOf(unitId: CompilationUnitId): ByteArray = parameters { compilationUnitId = unitId }.toByteArray()

private fun TestProject.serveMainDependencies(
    coverage: DependenciesModel.Coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL,
): DependenciesModel {
    val walk = runBuildAction(
        KotlinImportModelsBuildAction(
            probeRequests = listOf(
                KotlinImportModelRequestImpl(
                    KotlinImportModelIds.DEPENDENCIES,
                    dependenciesParameters {
                        compilationUnitId = compilationUnitId { value = MAIN_UNIT_ID }
                        scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
                        this.coverage = coverage
                    }.toByteArray(),
                ),
            ),
        ),
    )
    return Result.parseFrom(walk.probeResponses.single().resultBytes).model.unpack(DependenciesModel::class.java)
}

// The first probe response serves the own unit, the last the foreign one
private fun assertServesOwnUnitsAndRejectsSibling(
    walk: KotlinImportModelsBuildActionResult,
    ownRoot: String,
    siblingRoot: String,
    siblingRootRelativeToProject: String,
) {
    val ownModel = Result.parseFrom(walk.probeResponses.first().resultBytes)
        .model.unpack(CompilationUnitModel::class.java)
    val roots = ownModel.sourceRootsList.map { it.path }
    assertContains(roots, ownRoot)
    assertFalse(roots.contains(siblingRoot), "sibling root leaked into the served roots: $roots")
    // A leaked sibling root serializes relative to the serving project
    assertFalse(
        roots.contains(siblingRootRelativeToProject),
        "sibling root leaked into the served roots: $roots",
    )
    assertEquals(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, walk.probeResponses.last().errorType())
}

private class KotlinGradleModelBuildAction : BuildAction<ByteArray> {
    override fun execute(controller: BuildController): ByteArray =
        controller.getModel(KotlinGradleModel::class.java, ModelRequest::class.java) { }.kotlinModelResult
}

private class IncludedLibraryDependenciesBuildAction(private val parameters: ByteArray) : BuildAction<ByteArray> {
    override fun execute(controller: BuildController): ByteArray {
        val library = controller.buildModel.includedBuilds.single().projects.single { it.path == ":library" }
        return controller.getModel(library, KotlinGradleModel::class.java, ModelRequest::class.java) { parameter ->
            parameter.kotlinModelId = KotlinImportModelIds.DEPENDENCIES
            parameter.kotlinModelParameters = parameters
        }.kotlinModelResult
    }
}

private fun assertServesItsGolden(response: KotlinImportModelResponse, projectPath: Path, projectName: String) {
    assertImportModelParametersEchoed(response)
    assertImportModelsGoldenResult(
        response.resultBytes,
        projectPath,
        projectName,
        "${importModelRequestFileKey(response.request.modelId!!, response.request.parameters)}.txt",
    )
}

private fun assertServesEveryGoldenOnce(result: KotlinImportModelsBuildActionResult, projectName: String) {
    val servedFileKeys = result.enumeratedResponses.map { response ->
        importModelRequestFileKey(response.request.modelId!!, response.request.parameters)
    }
    assertEquals(
        importModelGoldenFileKeys(GOLDEN_FILES_ROOT / projectName),
        servedFileKeys.sorted(),
        "The walk must serve every golden exactly once",
    )
}

private fun KotlinImportModelResponse.errorType(): Error.Type = Result.parseFrom(resultBytes).error.errorType
