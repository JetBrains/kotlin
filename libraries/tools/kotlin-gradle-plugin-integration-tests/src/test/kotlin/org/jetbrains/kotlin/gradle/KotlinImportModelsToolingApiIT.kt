/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.GradleException
import org.gradle.tooling.BuildAction
import org.gradle.tooling.BuildController
import org.gradle.tooling.UnknownModelException
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.importmodel.importModelRequestFileKey
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.ModelRequest
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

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
                    compilationUnitId = compilationUnitId { value = ":|:|jvm|main" }
                }.toByteArray() + byteArrayOf(0xf8.toByte(), 0x07, 0x01)
                val action = KotlinImportModelsBuildAction(
                    probeRequests = listOf(
                        KotlinImportModelRequestImpl("unknownModel", null),
                        KotlinImportModelRequestImpl(null, null),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.BASE, byteArrayOf(0)),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, null),
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, byteArrayOf(-1, -1, -1)),
                        // Zero-length parameters are absent
                        KotlinImportModelRequestImpl(KotlinImportModelIds.COMPILATION_UNIT, ByteArray(0)),
                        KotlinImportModelRequestImpl(
                            KotlinImportModelIds.COMPILATION_UNIT,
                            parameters {
                                compilationUnitId = compilationUnitId { value = ":|:|jvm|foreignUnit" }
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
                generateImportModelsSources()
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
}

// Retrieval realizes no task beyond the models' needs: an unrelated task whose
// configuration fails breaks the walk the moment anything realizes it
private fun GradleProject.failWhenRealizedUnrelatedTask() = buildScriptInjection {
    project.tasks.register("unrelatedFailsWhenRealized") {
        throw GradleException("the import model retrieval realized an unrelated task")
    }
}

private class KotlinGradleModelBuildAction : BuildAction<ByteArray> {
    override fun execute(controller: BuildController): ByteArray =
        controller.getModel(KotlinGradleModel::class.java, ModelRequest::class.java) { }.kotlinModelResult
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
