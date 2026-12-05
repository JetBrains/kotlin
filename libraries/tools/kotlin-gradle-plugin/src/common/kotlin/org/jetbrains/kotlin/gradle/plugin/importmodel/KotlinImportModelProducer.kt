/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinExtensionOrNull
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization.errorResult
// The embeddable kotlin-import-models jar bundles the Protobuf runtime relocated under this package
import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.InvalidProtocolBufferException
import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.Message
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.Error

/**
 * Producer of the import models of one Gradle project, independent of any transport:
 * [enumerateRequests] lists the requests the project serves, and [serveRequest] answers one request,
 * taking the model id and optional parameter bytes and returning the serialized `Result` bytes.
 * A request the project cannot answer becomes an error `Result`, never a thrown exception.
 */
internal class KotlinImportModelProducer(private val project: Project) {

    /**
     * Lists the requests this project serves; the set varies by project.
     * Consumers could take the list instead of hardcoding the model catalog,
     * as the dump does, so later models need no consumer change.
     * A parameterized model contributes one request per servable parameter tuple,
     * so the per-unit requests enumerate the same unit set [projectImportModel] lists.
     */
    fun enumerateRequests(): List<Request> = buildList {
        add(Request(KotlinImportModelIds.BASE))
        if (servesJvmImportModels()) {
            add(Request(KotlinImportModelIds.PROJECT_INFORMATION))
            project.importModelUnits().forEach { unit ->
                add(Request(KotlinImportModelIds.COMPILATION_UNIT, compilationUnitRequestParameters(unit)))
            }
        }
    }

    /**
     * Answers one request with the serialized `Result` bytes: [modelId] selects the model, and
     * [parameters] carries the request's serialized parameters, null when the model takes none.
     * Empty parameter bytes count as absent.
     * A null or unknown [modelId] answers [Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID].
     * A known id this project does not serve answers [Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_ID].
     * Parameters for a parameterless model answer [Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS].
     * Absent or malformed parameters of a parameterized model answer
     * [Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS];
     * well-formed parameters naming a unit this project does not serve answer
     * [Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS].
     * A failure inside production answers [Error.Type.ERROR_TYPE_INTERNAL_ERROR] with the failure's message.
     * Errors, such as OOM, propagate by design.
     */
    fun serveRequest(modelId: String?, parameters: ByteArray?): ByteArray = try {
        // Zero-length parameter bytes count as absent, so the parameterless models serve them too
        val requestParameters = parameters?.takeIf { it.isNotEmpty() }
        when (modelId) {
            null -> errorResult(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, "Kotlin import model ID is required")
            KotlinImportModelIds.BASE -> serializedResult {
                parameterlessRequest(modelId, requestParameters).map { project.baseImportModel() }
            }
            KotlinImportModelIds.PROJECT_INFORMATION -> serializedResult {
                parameterlessJvmRequest(modelId, requestParameters).map { project.projectImportModel() }
            }
            KotlinImportModelIds.COMPILATION_UNIT -> serializedResult {
                unitRequest(modelId, requestParameters).map { (parsed, unit) ->
                    project.compilationUnitImportModel(parsed, unit)
                }
            }
            else -> errorResult(
                Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
                "Kotlin import model '$modelId' is not known to the producer",
            )
        }
    } catch (failure: Exception) { // Errors (OOM, StackOverflowError) propagate by design
        errorResult(
            Error.Type.ERROR_TYPE_INTERNAL_ERROR,
            "Failed to produce Kotlin import model '$modelId': ${failure.message ?: failure.toString()}",
        )
    }

    /**
     * Answers one model production with the serialized `Result` bytes: a served model packs
     * into the response, and a request the production cannot answer becomes its typed error.
     */
    private fun serializedResult(production: () -> kotlin.Result<Message>): ByteArray = production().fold(
        onSuccess = { KotlinImportModelSerialization.modelResult(it) },
        onFailure = { failure ->
            errorResult(
                (failure as UnservableImportModelRequest).errorType,
                failure.message ?: failure.toString(),
            )
        },
    )

    private fun parameterlessRequest(modelId: String, parameters: ByteArray?): kotlin.Result<Unit> =
        if (parameters == null) kotlin.Result.success(Unit) else unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not accept parameters",
        )

    private fun parameterlessJvmRequest(modelId: String, parameters: ByteArray?): kotlin.Result<Unit> =
        if (servesJvmImportModels()) parameterlessRequest(modelId, parameters) else unsupportedModelId(modelId)

    /**
     * Decodes the parameters of one per-unit request and resolves the unit they name.
     * Absent or malformed parameters, and a unit this project does not serve,
     * answer their typed errors.
     */
    private fun unitRequest(
        modelId: String,
        parameters: ByteArray?,
    ): kotlin.Result<Pair<CompilationUnitModel.Parameters, ImportModelUnit>> {
        if (!servesJvmImportModels()) return unsupportedModelId(modelId)
        if (parameters == null) return unservableRequest(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            "Kotlin import model '$modelId' requires parameters",
        )
        val parsed = try {
            CompilationUnitModel.Parameters.parseFrom(parameters)
        } catch (_: InvalidProtocolBufferException) {
            return unservableRequest(
                Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
                "Kotlin import model '$modelId' parameters cannot be deserialized",
            )
        }
        val unitId = parsed.compilationUnitId.takeIf { unitId -> unitId.value.isNotEmpty() } ?: return unservableRequest(
            Error.Type.ERROR_TYPE_UNKNOWN_MODEL_PARAMS,
            "Kotlin import model '$modelId' parameters carry no compilation unit id",
        )
        val unit = project.resolveImportModelUnit(unitId) ?: return unservableRequest(
            Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS,
            "Kotlin import model '$modelId' does not serve compilation unit '${unitId.value}'",
        )
        return kotlin.Result.success(parsed to unit)
    }

    private fun servesJvmImportModels(): Boolean = project.kotlinExtensionOrNull is KotlinJvmProjectExtension

    /**
     * One request the producer serves: the model id and, for parameterized models, its serialized parameters.
     */
    class Request(val modelId: String, val parameters: ByteArray? = null)
}

private fun unservableRequest(errorType: Error.Type, message: String): kotlin.Result<Nothing> =
    kotlin.Result.failure(UnservableImportModelRequest(errorType, message))

private fun unsupportedModelId(modelId: String): kotlin.Result<Nothing> = unservableRequest(
    Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_ID,
    "Kotlin import model '$modelId' is not supported by this project",
)

/**
 * A request the production cannot answer, carrying the protocol error type it answers with;
 * [KotlinImportModelProducer.serveRequest] turns it into the typed error `Result`.
 */
internal class UnservableImportModelRequest(
    val errorType: Error.Type,
    message: String,
) : RuntimeException(message)
