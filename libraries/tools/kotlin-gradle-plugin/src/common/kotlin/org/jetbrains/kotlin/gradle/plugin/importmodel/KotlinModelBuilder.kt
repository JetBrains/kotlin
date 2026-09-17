/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.tooling.provider.model.ParameterizedToolingModelBuilder
import org.gradle.tooling.provider.model.ToolingModelBuilderRegistry
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.importmodels.KotlinGradleModel
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.ModelRequest
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitId
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.Error
import java.nio.file.Path
import javax.inject.Inject
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes

internal val KotlinModelBuilderSetupAction = KotlinProjectSetupAction {
    objects.newInstance<KotlinModelBuilderRegistrar>().register()
}

internal abstract class KotlinModelBuilderRegistrar @Inject constructor(
    private val toolingModelBuilderRegistry: ToolingModelBuilderRegistry,
) {
    fun register() {
        toolingModelBuilderRegistry.register(KotlinModelBuilder())
    }
}

internal class KotlinModelBuilder : ParameterizedToolingModelBuilder<ModelRequest> {
    override fun canBuild(modelName: String): Boolean = modelName == KotlinGradleModel::class.java.name

    override fun getParameterType(): Class<ModelRequest> = ModelRequest::class.java

    override fun buildAll(modelName: String, project: Project): KotlinGradleModel =
        result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS, "Kotlin import model parameters are required")

    override fun buildAll(modelName: String, parameter: ModelRequest, project: Project): KotlinGradleModel = try {
        if (project.kotlinPropertiesProvider.importModelsTaskBacked) {
            taskBackedModel(parameter, project)
        } else {
            computedModel(parameter, project)
        }
    } catch (failure: Exception) {
        result(Error.Type.ERROR_TYPE_INTERNAL_ERROR, "Failed to produce Kotlin import model: ${failure.message}")
    }

    private fun computedModel(parameter: ModelRequest, project: Project): KotlinGradleModel {
        val provider = KotlinImportModelProvider(project)
        return when (parameter.kotlinModelId) {
            KotlinImportModelIds.BASE -> parameterlessModel(parameter.kotlinModelParameters) {
                KotlinImportModelSerialization.modelResult(provider.baseInformation())
            }
            KotlinImportModelIds.PROJECT_INFORMATION -> parameterlessModel(parameter.kotlinModelParameters) {
                KotlinImportModelSerialization.modelResult(provider.projectInformation())
            }
            KotlinImportModelIds.COMPILATION_UNIT -> compilationUnitModel(parameter.kotlinModelParameters ?: byteArrayOf(), provider)
            KotlinImportModelIds.COMPILER_ARGUMENTS -> compilerArgumentsModel(parameter.kotlinModelParameters ?: byteArrayOf(), provider)
            KotlinImportModelIds.EXECUTIONS -> executionsModel(parameter.kotlinModelParameters ?: byteArrayOf(), provider)
            KotlinImportModelIds.DEPENDENCIES -> dependenciesModel(parameter.kotlinModelParameters ?: byteArrayOf(), provider)
            else -> result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, "Unknown Kotlin import model '${parameter.kotlinModelId}'")
        }
    }

    /**
     * POC: hands out the `Result` files written by the `generateKotlinImportModels` tasks without computing anything.
     * The tasks are expected to be executed in the same invocation (`BuildActionExecuter.forTasks`) or earlier.
     */
    private fun taskBackedModel(parameter: ModelRequest, project: Project): KotlinGradleModel {
        val parameters = parameter.kotlinModelParameters
        fun projectFile(fileName: String): KotlinGradleModel =
            if (parameters == null) taskOutput(KotlinImportModelFiles.projectDirectory(project).resolve(fileName))
            else result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Kotlin import model does not accept parameters")

        fun compilationUnitFile(fileName: String, parseCompilationUnitId: (ByteArray) -> CompilationUnitId?): KotlinGradleModel {
            val compilationUnitId = parseCompilationUnitId(parameters ?: byteArrayOf())
                ?: return result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS, "Compilation unit ID is required")
            return taskOutput(KotlinImportModelFiles.compilationUnitDirectory(project, compilationUnitId).resolve(fileName))
        }

        return when (parameter.kotlinModelId) {
            KotlinImportModelIds.BASE -> projectFile(KotlinImportModelFiles.BASE)
            KotlinImportModelIds.PROJECT_INFORMATION -> projectFile(KotlinImportModelFiles.PROJECT_INFORMATION)
            KotlinImportModelIds.COMPILATION_UNIT ->
                compilationUnitFile(KotlinImportModelFiles.COMPILATION_UNIT, KotlinImportModelSerialization::parseCompilationUnitId)
            KotlinImportModelIds.COMPILER_ARGUMENTS -> compilationUnitFile(
                KotlinImportModelFiles.COMPILER_ARGUMENTS,
                KotlinImportModelSerialization::parseCompilerArgumentsCompilationUnitId,
            )
            KotlinImportModelIds.EXECUTIONS ->
                compilationUnitFile(KotlinImportModelFiles.EXECUTIONS, KotlinImportModelSerialization::parseExecutionsCompilationUnitId)
            KotlinImportModelIds.DEPENDENCIES -> {
                val request = KotlinImportModelSerialization.parseDependenciesParameters(parameters ?: byteArrayOf())
                    ?: return result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS, "Dependencies model parameters are required")
                val fileName = KotlinImportModelFiles.dependenciesFileName(request.scope)
                    ?: return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported dependency scope")
                if (request.coverage != DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL) {
                    return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported dependency coverage")
                }
                taskOutput(KotlinImportModelFiles.compilationUnitDirectory(project, request.compilationUnitId).resolve(fileName))
            }
            else -> result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, "Unknown Kotlin import model '${parameter.kotlinModelId}'")
        }
    }

    private fun taskOutput(file: Path): KotlinGradleModel =
        if (file.isRegularFile()) KotlinGradleModelResult(file.readBytes())
        else result(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '${file.fileName}' was not generated; run the '$GENERATE_KOTLIN_IMPORT_MODELS_TASK_NAME' task first",
        )

    private fun parameterlessModel(parameters: ByteArray?, producer: () -> ByteArray): KotlinGradleModel =
        if (parameters == null) KotlinGradleModelResult(producer())
        else result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Kotlin import model does not accept parameters")

    private fun compilationUnitModel(parameters: ByteArray, provider: KotlinImportModelProvider): KotlinGradleModel =
        compilationScopedModel(parameters, provider, KotlinImportModelSerialization::parseCompilationUnitId) { compilationUnitId ->
            KotlinImportModelSerialization.modelResult(provider.compilationUnit(compilationUnitId))
        }

    private fun compilerArgumentsModel(parameters: ByteArray, provider: KotlinImportModelProvider): KotlinGradleModel =
        compilationScopedModel(
            parameters,
            provider,
            KotlinImportModelSerialization::parseCompilerArgumentsCompilationUnitId,
        ) { compilationUnitId -> KotlinImportModelSerialization.modelResult(provider.compilerArguments(compilationUnitId)) }

    private fun executionsModel(parameters: ByteArray, provider: KotlinImportModelProvider): KotlinGradleModel =
        compilationScopedModel(
            parameters,
            provider,
            KotlinImportModelSerialization::parseExecutionsCompilationUnitId,
        ) { compilationUnitId -> KotlinImportModelSerialization.modelResult(provider.executions(compilationUnitId)) }

    private fun dependenciesModel(parameters: ByteArray, provider: KotlinImportModelProvider): KotlinGradleModel {
        val request = KotlinImportModelSerialization.parseDependenciesParameters(parameters)
            ?: return result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS, "Dependencies model parameters are required")
        if (request.compilationUnitId !in provider.projectInformation().compilationUnitIdsList) {
            return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported compilation unit ID")
        }
        if (
            request.scope !in setOf(
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE,
                DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME,
                DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN,
            )
        ) {
            return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported dependency scope")
        }
        if (request.coverage != DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL) {
            // TODO: Support LOCAL dependency coverage without triggering Gradle resolution
            return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported dependency coverage")
        }
        if (
            request.scope == DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME &&
            provider.compilationUnit(request.compilationUnitId).platform != CompilationUnitModel.Platform.PLATFORM_JVM
        ) {
            return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported dependency scope")
        }
        return KotlinGradleModelResult(KotlinImportModelSerialization.modelResult(provider.dependencies(request)))
    }

    private fun compilationScopedModel(
        parameters: ByteArray,
        provider: KotlinImportModelProvider,
        parseCompilationUnitId: (ByteArray) -> CompilationUnitId?,
        produce: (CompilationUnitId) -> ByteArray,
    ): KotlinGradleModel {
        val compilationUnitId = parseCompilationUnitId(parameters)
            ?: return result(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS, "Compilation unit ID is required")
        if (compilationUnitId !in provider.projectInformation().compilationUnitIdsList) {
            return result(Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS, "Unsupported compilation unit ID")
        }
        return KotlinGradleModelResult(produce(compilationUnitId))
    }

    private fun result(type: Error.Type, message: String): KotlinGradleModel = KotlinGradleModelResult(
        KotlinImportModelSerialization.errorResult(type, message)
    )
}

private class KotlinGradleModelResult(
    override val kotlinModelResult: ByteArray,
) : KotlinGradleModel
