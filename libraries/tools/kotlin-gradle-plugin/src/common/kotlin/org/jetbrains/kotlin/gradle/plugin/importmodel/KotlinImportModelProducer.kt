/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization.errorResult
import org.jetbrains.kotlin.importmodels.internal.ModelParametersDecodingException
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.Error

/**
 * Serves the import models of one Gradle project, with no transport of its own:
 * [enumerateRequests] lists the requests this project serves and [serveRequest] answers one,
 * the model id and parameter bytes in, the serialized `Result` out.
 * An unanswerable request becomes an error `Result`, never a thrown exception;
 * the JVM's Errors, such as OOM, propagate by design.
 */
internal class KotlinImportModelProducer(private val project: Project) {

    /**
     * The requests this project serves. A parameterized model contributes one request per
     * servable parameter tuple; the per-unit requests cover the same unit ids
     * [projectImportModel] lists, so a consumer walks the list without per-model knowledge.
     */
    fun enumerateRequests(): List<Request> = buildList {
        add(Request(KotlinImportModelIds.BASE))
        add(Request(KotlinImportModelIds.PROJECT_INFORMATION))
        project.importModelUnits().forEach { unit ->
            add(Request(KotlinImportModelIds.COMPILATION_UNIT, compilationUnitRequestParameters(unit)))
            // TODO KT-90767 Enumerate the runtime and compiler-plugin scopes
            add(Request(KotlinImportModelIds.DEPENDENCIES, dependenciesRequestParameters(unit)))
        }
    }

    /**
     * Answers one request with the serialized `Result` bytes: [modelId] selects the model and
     * [parameters] carries the request's parameter bytes, null when the request has none;
     * zero-length bytes count as parameters.
     * Every unanswerable request answers its typed `Error`, as `Error.Type`'s schema comments
     * define it; a failure inside production answers INTERNAL_ERROR with its message.
     */
    fun serveRequest(modelId: String?, parameters: ByteArray?): ByteArray = try {
        KotlinImportModelSerialization.modelResult(
            when (modelId) {
                null -> unservableRequest(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, "Kotlin import model ID is required")
                KotlinImportModelIds.BASE -> {
                    requireNoParameters(modelId, parameters)
                    project.baseImportModel()
                }
                KotlinImportModelIds.PROJECT_INFORMATION -> {
                    requireNoParameters(modelId, parameters)
                    project.projectImportModel()
                }
                KotlinImportModelIds.COMPILATION_UNIT -> {
                    val (parsed, unit) = compilationUnitRequest(modelId, parameters)
                    project.compilationUnitImportModel(parsed, unit)
                }
                KotlinImportModelIds.DEPENDENCIES -> {
                    val (parsed, unit) = dependenciesRequest(modelId, parameters)
                    project.dependenciesImportModel(parsed, unit)
                }
                else -> unservableRequest(
                    Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
                    "Kotlin import model '$modelId' is not known to the producer",
                )
            }
        )
    } catch (failure: UnservableImportModelRequest) {
        errorResult(failure.errorType, failure.message ?: failure.toString())
    } catch (failure: Exception) { // Errors (OOM, StackOverflowError) propagate by design
        errorResult(
            Error.Type.ERROR_TYPE_INTERNAL_ERROR,
            "Failed to produce Kotlin import model '$modelId': ${failure.message ?: failure.toString()}",
        )
    }

    // Answers UNSUPPORTED_MODEL_PARAMS when a parameterless model receives any parameters
    private fun requireNoParameters(modelId: String, parameters: ByteArray?) {
        if (parameters != null) unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not accept parameters",
        )
    }

    /**
     * Decodes the parameters of one per-unit request and resolves the unit they name.
     */
    private fun compilationUnitRequest(
        modelId: String,
        parameters: ByteArray?,
    ): Pair<CompilationUnitModel.Parameters, ImportModelUnit> {
        val parsed = parseModelParameters(modelId, parameters) { bytes ->
            CompilationUnitModel.Parameters.parseFrom(bytes)
        }
        val unitId = requiredModelParam(modelId, "compilation unit id", parsed.compilationUnitId.value)
        val unit = project.resolveImportModelUnit(parsed.compilationUnitId) ?: unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not serve compilation unit '$unitId'",
        )
        return parsed to unit
    }

    private fun dependenciesRequest(
        modelId: String,
        parameters: ByteArray?,
    ): Pair<DependenciesModel.Parameters, ImportModelUnit> {
        val parsed = parseModelParameters(modelId, parameters) { bytes ->
            DependenciesModel.Parameters.parseFrom(bytes)
        }
        val unitId = requiredModelParam(modelId, "compilation unit id", parsed.compilationUnitId.value)
        val unit = project.resolveImportModelUnit(parsed.compilationUnitId) ?: unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not serve compilation unit '$unitId'",
        )
        if (parsed.scope != DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE) unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not serve scope '${parsed.scopeValue}'",
        )
        if (parsed.coverage != DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL) unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not serve coverage '${parsed.coverageValue}'",
        )
        return parsed to unit
    }

    /**
     * One request the producer serves: the model id and, for parameterized models, its serialized parameters.
     */
    class Request(val modelId: String, val parameters: ByteArray? = null)
}

// The parameters of one request, or the typed failure: absent, empty or undecodable bytes answer UNKNOWN_MODEL_PARAMS.
// The serialization decodes, so the bundled runtime's exception types stay out of this module
internal fun <T> parseModelParameters(modelId: String, parameters: ByteArray?, parse: (ByteArray) -> T): T {
    if (parameters == null || parameters.isEmpty()) unservableRequest(
        Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
        "Kotlin import model '$modelId' requires parameters",
    )
    return try {
        KotlinImportModelSerialization.decodeModelParameters(parameters, parse)
    } catch (_: ModelParametersDecodingException) {
        unservableRequest(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            "Kotlin import model '$modelId' parameters cannot be deserialized",
        )
    }
}

// A required value of valid parameters, or the typed failure: a missing value answers WRONG_MODEL_PARAMS
internal fun requiredModelParam(modelId: String, name: String, value: String?): String {
    if (value.isNullOrEmpty()) unservableRequest(
        Error.Type.ERROR_TYPE_WRONG_MODEL_PARAMS,
        "Kotlin import model '$modelId' parameters carry no $name",
    )
    return value
}

// Throws the typed failure one request answers with; serveRequest's catch turns it into the error Result
private fun unservableRequest(errorType: Error.Type, message: String): Nothing =
    throw UnservableImportModelRequest(errorType, message)

/**
 * One typed request failure, carrying the error type it answers with; serveRequest turns it
 * into the error `Result` instead of INTERNAL_ERROR.
 */
internal class UnservableImportModelRequest(
    val errorType: Error.Type,
    message: String,
) : RuntimeException(message)
