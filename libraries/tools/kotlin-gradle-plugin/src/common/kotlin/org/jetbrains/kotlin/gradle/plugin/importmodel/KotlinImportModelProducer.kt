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
import org.jetbrains.kotlin.importmodels.proto.Error

internal class KotlinImportModelProducer(private val project: Project) {

    fun enumerateRequests(): List<Request> = buildList {
        add(Request(KotlinImportModelIds.BASE))
        add(Request(KotlinImportModelIds.PROJECT_INFORMATION))
        project.importModelUnits().forEach { unit ->
            add(Request(KotlinImportModelIds.COMPILATION_UNIT, compilationUnitRequestParameters(unit)))
        }
    }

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
                else -> unservableRequest(
                    Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
                    "Kotlin import model '$modelId' is not known to the producer",
                )
            }
        )
    } catch (failure: UnservableImportModelRequest) {
        errorResult(failure.errorType, failure.message ?: failure.toString())
    } catch (failure: Exception) {
        errorResult(
            Error.Type.ERROR_TYPE_INTERNAL_ERROR,
            "Failed to produce Kotlin import model '$modelId': ${failure.message ?: failure.toString()}",
        )
    }

    private fun requireNoParameters(modelId: String, parameters: ByteArray?) {
        if (parameters != null) unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not accept parameters",
        )
    }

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

    class Request(val modelId: String, val parameters: ByteArray? = null)
}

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

internal fun requiredModelParam(modelId: String, name: String, value: String?): String {
    if (value.isNullOrEmpty()) unservableRequest(
        Error.Type.ERROR_TYPE_WRONG_MODEL_PARAMS,
        "Kotlin import model '$modelId' parameters carry no $name",
    )
    return value
}

private fun unservableRequest(errorType: Error.Type, message: String): Nothing =
    throw UnservableImportModelRequest(errorType, message)

internal class UnservableImportModelRequest(
    val errorType: Error.Type,
    message: String,
) : RuntimeException(message)
