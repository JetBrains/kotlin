/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.kotlin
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
    fun `returns executions for the requested compilation`() {
        val project = projectWithJvm()
        val compilationId = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList.first()
        val parameters = ExecutionsModelKt.parameters { compilationUnitId = compilationId }

        val result = builder.buildResult(KotlinImportModelIds.EXECUTIONS, project, parameters.toByteArray())
        val model = result.model.unpack(ExecutionsModel::class.java)

        assertEquals(KotlinImportModelIds.EXECUTIONS, model.id)
        assertEquals(compilationId, model.parameters.compilationUnitId)
    }

    @Test
    fun `serializes direct friend compilation relations for the requested compilation`() {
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
                DependenciesModelKt.compilationRelation {
                    kind = DependenciesModel.CompilationRelation.Kind.COMPILATION_RELATION_KIND_FRIEND
                    targetCompilationUnitId = mainId
                }
            ),
            model.compilationRelationsList,
        )
        assertEquals(emptyList(), model.classpathEntriesList)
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
        assertEquals(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            builder.buildResult(KotlinImportModelIds.EXECUTIONS, project, byteArrayOf(1)).error.errorType,
        )
        assertEquals(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            builder.buildResult(
                KotlinImportModelIds.EXECUTIONS,
                project,
                ExecutionsModelKt.parameters { compilationUnitId = compilationUnitId { value = "unknown" } }.toByteArray(),
            ).error.errorType,
        )
    }

    @Test
    fun `rejects unsupported dependency parameters before resolution`() {
        val project = projectWithJvm()
        val compilation = project.kotlinJvmExtension.target.compilations
            .getByName(KotlinCompilation.MAIN_COMPILATION_NAME)
        listOf(
            compilation.internal.configurations.compileDependencyConfiguration,
            compilation.internal.configurations.pluginConfiguration,
        ).forEach { configuration ->
            configuration.incoming.beforeResolve {
                error("Dependency resolution must not run for unsupported parameters")
            }
        }
        val compilationUnitId = KotlinImportModelProvider(project).projectInformation().compilationUnitIdsList.first()

        val compilerPluginResult = builder.buildResult(
            KotlinImportModelIds.DEPENDENCIES,
            project,
            DependenciesModelKt.parameters {
                this.compilationUnitId = compilationUnitId
                scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN
                coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL
            }.toByteArray(),
        )

        assertEquals(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, compilerPluginResult.error.errorType)
        assertEquals("Unsupported dependency coverage", compilerPluginResult.error.errorMessage)
    }

    @Test
    fun `returns JVM runtime dependencies and rejects local coverage before resolution`() {
        val supportedProject = projectWithJvm()
        val supportedCompilationUnitId = KotlinImportModelProvider(supportedProject).projectInformation().compilationUnitIdsList.first()
        val supported = builder.buildResult(
            KotlinImportModelIds.DEPENDENCIES,
            supportedProject,
            DependenciesModelKt.parameters {
                compilationUnitId = supportedCompilationUnitId
                scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME
                coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
            }.toByteArray(),
        ).model.unpack(DependenciesModel::class.java)

        val rejectedProject = projectWithJvm()
        val compilation = rejectedProject.kotlinJvmExtension.target.compilations
            .getByName(KotlinCompilation.MAIN_COMPILATION_NAME)
        compilation.internal.configurations.runtimeDependencyConfiguration!!.incoming.beforeResolve {
            error("Runtime dependency resolution must not run for unsupported parameters")
        }
        val rejectedCompilationUnitId = KotlinImportModelProvider(rejectedProject).projectInformation().compilationUnitIdsList.first()
        val unsupported = builder.buildResult(
            KotlinImportModelIds.DEPENDENCIES,
            rejectedProject,
            DependenciesModelKt.parameters {
                this.compilationUnitId = rejectedCompilationUnitId
                scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME
                coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_LOCAL
            }.toByteArray(),
        )

        assertEquals(KotlinImportModelIds.DEPENDENCIES, supported.id)
        assertEquals(DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME, supported.parameters.scope)
        assertEquals(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, unsupported.error.errorType)
        assertEquals("Unsupported dependency coverage", unsupported.error.errorMessage)
    }

    @Test
    fun `returns runtime dependencies for KMP JVM leaf and rejects non-JVM compilation`() {
        val project = projectWithKmpJvmAndNative()
        val provider = KotlinImportModelProvider(project)
        val compilationUnitIds = provider.projectInformation().compilationUnitIdsList
        val jvmId = compilationUnitIds.first {
            provider.compilationUnit(it).platform == CompilationUnitModel.Platform.PLATFORM_JVM
        }
        val metadataId = compilationUnitIds.single {
            provider.compilationUnit(it).platform == CompilationUnitModel.Platform.PLATFORM_METADATA
        }

        fun runtimeParameters(compilationUnitId: CompilationUnitId) =
            DependenciesModelKt.parameters {
                this.compilationUnitId = compilationUnitId
                scope = DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME
                coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
            }

        val jvmResult = builder.buildResult(KotlinImportModelIds.DEPENDENCIES, project, runtimeParameters(jvmId).toByteArray())
        val metadataResult = builder.buildResult(KotlinImportModelIds.DEPENDENCIES, project, runtimeParameters(metadataId).toByteArray())

        assertEquals(jvmId, jvmResult.model.unpack(DependenciesModel::class.java).parameters.compilationUnitId)
        assertEquals(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, metadataResult.error.errorType)
    }

    private fun KotlinModelBuilder.buildResult(modelId: String, project: Project, parameters: ByteArray? = null): Result {
        val request = TestModelRequest(modelId, parameters)
        return Result.parseFrom((buildAll(KotlinGradleModel::class.java.name, request, project) as KotlinGradleModel).kotlinModelResult)
    }

    private fun projectWithJvm(): Project = buildProjectWithJvm { }.also { it.evaluate() }

    private fun projectWithKmpJvmAndNative(): Project = buildProjectWithMPP {
        kotlin {
            jvm()
            linuxX64()
        }
    }.also { it.evaluate() }
}

private class TestModelRequest(
    override var kotlinModelId: String?,
    override var kotlinModelParameters: ByteArray?,
) : ModelRequest
