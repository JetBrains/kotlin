/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.api.Project
import org.gradle.kotlin.dsl.support.serviceOf
import org.gradle.tooling.BuildAction
import org.gradle.tooling.BuildController
import org.gradle.tooling.provider.model.ToolingModelBuilderRegistry
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.importmodel.KotlinImportModelProducer
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.ModelRequest
import java.io.Serializable

interface KotlinImportModelRequest : Serializable {
    val modelId: String?
    val parameters: ByteArray?
}

class KotlinImportModelRequestImpl(
    override val modelId: String?,
    override val parameters: ByteArray?,
) : KotlinImportModelRequest

interface KotlinImportModelRequests : Serializable {
    val requests: List<KotlinImportModelRequest>
}

class KotlinImportModelRequestsImpl(override val requests: List<KotlinImportModelRequest>) : KotlinImportModelRequests

class KotlinImportModelResponse(
    val request: KotlinImportModelRequest,
    val resultBytes: ByteArray,
) : Serializable

class KotlinImportModelsBuildActionResult(
    val enumeratedResponses: List<KotlinImportModelResponse>,
    val probeResponses: List<KotlinImportModelResponse>,
    val resultWithoutRequest: ByteArray,
) : Serializable

/**
 * Gradle infers the payload's classpath by walking the classes the action references, and
 * the test classpath is a partial view of the build's, so the action stays at JDK and
 * Tooling API types; its serve helper is a member for this reason.
 */
class KotlinImportModelsBuildAction(
    private val probeRequests: List<KotlinImportModelRequest> = emptyList(),
) : BuildAction<KotlinImportModelsBuildActionResult> {
    override fun execute(controller: BuildController): KotlinImportModelsBuildActionResult {
        val enumeratedRequests = controller.getModel(KotlinImportModelRequests::class.java).requests
        return KotlinImportModelsBuildActionResult(
            enumeratedResponses = enumeratedRequests.map { request ->
                KotlinImportModelResponse(request, controller.serve(request.modelId, request.parameters))
            },
            probeResponses = probeRequests.map { request ->
                KotlinImportModelResponse(request, controller.serve(request.modelId, request.parameters))
            },
            resultWithoutRequest = controller.getModel(KotlinGradleModel::class.java).kotlinModelResult,
        )
    }

    // The initializer serializes with the action, so its captures' classes must resolve on the build side
    private fun BuildController.serve(modelId: String?, parameters: ByteArray?): ByteArray = getModel(
        KotlinGradleModel::class.java,
        ModelRequest::class.java,
    ) { parameter ->
        parameter.kotlinModelId = modelId
        parameter.kotlinModelParameters = parameters
    }.kotlinModelResult
}

fun GradleProject.exposeKotlinImportModelRequests() = buildScriptInjection {
    project.serviceOf<ToolingModelBuilderRegistry>().register(
        KotlinTestModelBuilder(KotlinImportModelRequests::class.java.name) { project: Project ->
            KotlinImportModelRequestsImpl(
                KotlinImportModelProducer(project).enumerateRequests().map { request ->
                    KotlinImportModelRequestImpl(request.modelId, request.parameters)
                }
            )
        }
    )
}

@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun GradleProject.addKotlinGeneratedSources() = buildScriptInjection {
    val generatorTask = project.tasks.register("generateKotlin") { task ->
        val outputDirectory = task.project.layout.buildDirectory.dir("generated/kotlin")
        task.outputs.dir(outputDirectory)
        task.doLast {
            val generatedPackage = outputDirectory.get().asFile.resolve("importModelsJvmProject")
            generatedPackage.mkdirs()
            generatedPackage.resolve("Generated.kt").writeText(
                //language=kotlin
                """
                package importModelsJvmProject

                class Generated
                """.trimIndent()
            )
        }
    }
    kotlinJvm.sourceSets.getByName("main").generatedKotlin.srcDir(generatorTask)
}

/**
 * The build-option sets model retrieval is contract-tested under: plain, and with the
 * configuration cache plus Isolated Projects, the mode IDEA imports in; with both enabled,
 * Gradle can cache the built models and serve a later request from the cache.
 */
fun KGPBaseTest.modelRetrievalBuildOptions(): List<BuildOptions> = listOf(
    defaultBuildOptions.copy(
        configurationCache = BuildOptions.ConfigurationCacheValue.DISABLED,
        isolatedProjects = BuildOptions.IsolatedProjectsMode.DISABLED,
    ),
    defaultBuildOptions.copy(
        configurationCache = BuildOptions.ConfigurationCacheValue.ENABLED,
        isolatedProjects = BuildOptions.IsolatedProjectsMode.ENABLED,
    ),
)
