/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.ModelRequest
import org.jetbrains.kotlin.importmodels.proto.*
import kotlin.test.Test
import kotlin.test.assertEquals

class KotlinModelBuilderTest {
    private val builder = KotlinModelBuilder()

    @Test
    fun `returns requested base project and compilation models`() {
        val project = projectWithJvm()
        val base = builder.buildResult(KotlinImportModelIds.BASE, project)
        val projectResult = builder.buildResult(KotlinImportModelIds.PROJECT_INFORMATION, project)
        val compilationId = projectResult.model.unpack(ProjectModel::class.java).compilationUnitIdsList.first()
        val compilation = builder.buildResult(
            KotlinImportModelIds.COMPILATION_UNIT,
            project,
            CompilationUnitModelKt.parameters { compilationUnitId = compilationId }.toByteArray(),
        )

        assertEquals(KotlinImportModelIds.BASE, base.model.unpack(BaseModel::class.java).id)
        assertEquals(KotlinImportModelIds.PROJECT_INFORMATION, projectResult.model.unpack(ProjectModel::class.java).id)
        assertEquals(compilationId, compilation.model.unpack(CompilationUnitModel::class.java).parameters.compilationUnitId)
    }

    @Test
    fun `returns compiler arguments for the requested compilation`() {
        val project = projectWithJvm()
        val compilationId = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList.first()
        val result = builder.buildResult(
            KotlinImportModelIds.COMPILER_ARGUMENTS,
            project,
            CompilerArgumentsModelKt.parameters { compilationUnitId = compilationId }.toByteArray(),
        )
        val model = result.model.unpack(CompilerArgumentsModel::class.java)

        assertEquals(KotlinImportModelIds.COMPILER_ARGUMENTS, model.id)
        assertEquals(compilationId, model.parameters.compilationUnitId)
    }

    @Test
    fun `serializes source dependencies for the requested compilation`() {
        val project = projectWithJvm()
        val (mainId, testId) = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList
        val parameters = DependenciesModelKt.parameters {
            compilationUnitId = testId
            scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE
            coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
        }

        val result = builder.buildResult(KotlinImportModelIds.DEPENDENCIES, project, parameters.toByteArray())
        val model = result.model.unpack(DependenciesModel::class.java)

        assertEquals(KotlinImportModelIds.DEPENDENCIES, model.id)
        assertEquals(parameters, model.parameters)
        assertEquals(
            listOf(
                DependenciesModelKt.sourceDependency {
                    kind = DependenciesModel.SourceDependencyKind.SOURCE_DEPENDENCY_KIND_FRIEND
                    targetCompilationUnitId = mainId
                }
            ),
            model.sourceDependenciesList,
        )
    }

    @Test
    fun `returns empty source artifacts for a requested compilation`() {
        val project = projectWithJvm()
        val compilationId = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList.first()
        val parameters = SourceArtifactsModelKt.parameters { compilationUnitId = compilationId }

        val result = builder.buildResult(KotlinImportModelIds.SOURCE_ARTIFACTS, project, parameters.toByteArray())
        val model = result.model.unpack(SourceArtifactsModel::class.java)

        assertEquals(KotlinImportModelIds.SOURCE_ARTIFACTS, model.id)
        assertEquals(parameters, model.parameters)
        assertEquals(emptyList(), model.entriesList)
    }

    @Test
    fun `reports invalid source artifact requests`() {
        val project = projectWithJvm()
        val knownCompilationId = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList.first()
        val unknownCompilationParameters = SourceArtifactsModelKt.parameters {
            compilationUnitId = compilationUnitId { value = "unknown" }
        }
        val staleBinaryParameters = SourceArtifactsModelKt.parameters {
            compilationUnitId = knownCompilationId
            binaryDependencies += binaryDependency { artifactPath = "/missing.jar" }
        }

        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.SOURCE_ARTIFACTS, project, byteArrayOf(1)).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.SOURCE_ARTIFACTS, project, unknownCompilationParameters.toByteArray()).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.SOURCE_ARTIFACTS, project, staleBinaryParameters.toByteArray()).error.errorType,
        )
    }

    @Test
    fun `reports invalid import model requests`() {
        val project = projectWithJvm()
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
            builder.buildResult("unknown", project).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.COMPILATION_UNIT, project).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.COMPILER_ARGUMENTS, project).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.DEPENDENCIES, project).error.errorType,
        )
    }

    private fun KotlinModelBuilder.buildResult(modelId: String, project: Project, parameters: ByteArray? = null): Result {
        val request = TestModelRequest(modelId, parameters)
        return Result.parseFrom((buildAll(KotlinGradleModel::class.java.name, request, project) as KotlinGradleModel).kotlinModelResult)
    }

    private fun projectWithJvm(): Project = buildProjectWithJvm { }.also { it.evaluate() }
}

private class TestModelRequest(
    override var kotlinModelId: String?,
    override var kotlinModelParameters: ByteArray?,
) : ModelRequest
