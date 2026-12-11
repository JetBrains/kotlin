/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.importmodels.internal

import com.google.protobuf.Any
import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.Message
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.error as importModelError
import org.jetbrains.kotlin.importmodels.proto.result as resultModel

/**
 * Serialization for the import models: packing a model or an error into [Result] response
 * bytes, and decoding a request's parameter bytes with the bundled runtime's exception types
 * kept inside.
 */
object KotlinImportModelSerialization {
    fun modelResult(model: Message): ByteArray = resultModel {
        this.model = Any.pack(model)
    }.toByteArray()

    fun errorResult(type: Error.Type, message: String): ByteArray = resultModel {
        error = importModelError {
            errorType = type
            errorMessage = message
        }
    }.toByteArray()

    /**
     * Decodes one model's parameters through [parse], reporting a failed decode as
     * [ModelParametersDecodingException] so the bundled runtime's exception types stay
     * inside this artifact and its consumers never import them. A parser's own failures
     * are not decode failures and propagate unchanged.
     */
    fun <T> decodeModelParameters(bytes: ByteArray, parse: (ByteArray) -> T): T = try {
        parse(bytes)
    } catch (failure: InvalidProtocolBufferException) {
        throw ModelParametersDecodingException("Kotlin import model parameters cannot be deserialized", failure)
    }
}

/**
 * One model's parameters failed to decode; only a decode failure raises it, so a parser's
 * own validation failures keep propagating.
 */
class ModelParametersDecodingException(message: String, cause: Throwable) : RuntimeException(message, cause)
