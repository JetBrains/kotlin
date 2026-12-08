/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.importmodels.internal

import com.google.protobuf.InvalidProtocolBufferException
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.BaseModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.baseModel
import org.jetbrains.kotlin.importmodels.proto.version
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class KotlinImportModelSerializationTest {
    @Test
    fun `packs a model into a Result`() {
        val bytes = KotlinImportModelSerialization.modelResult(
            baseModel {
                id = KotlinImportModelIds.BASE
                pluginVersion = version {
                    major = 2
                    minor = 5
                    patch = 20
                    classifier = "dev"
                }
                capabilities += BaseModel.Capability.CAPABILITY_KOTLIN_JVM
            }
        )

        val unpacked = Result.parseFrom(bytes).model.unpack(BaseModel::class.java)
        assertEquals(KotlinImportModelIds.BASE, unpacked.id)
        assertEquals(2, unpacked.pluginVersion.major)
        assertEquals(5, unpacked.pluginVersion.minor)
        assertEquals(20, unpacked.pluginVersion.patch)
        assertEquals("dev", unpacked.pluginVersion.classifier)
        assertEquals(listOf(BaseModel.Capability.CAPABILITY_KOTLIN_JVM), unpacked.capabilitiesList)
    }

    @Test
    fun `packs an error into a Result`() {
        val bytes = KotlinImportModelSerialization.errorResult(
            type = Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID,
            message = "Kotlin import model 'unknown' is not known to the producer",
        )

        val error = Result.parseFrom(bytes).error
        assertEquals(Error.Type.ERROR_TYPE_UNKNOWN_MODEL_ID, error.errorType)
        assertEquals("Kotlin import model 'unknown' is not known to the producer", error.errorMessage)
    }

    @Test
    fun `reports a failed decode as a decoding exception`() {
        val failure = assertFailsWith<ModelParametersDecodingException> {
            KotlinImportModelSerialization.decodeModelParameters(byteArrayOf(-1, -1, -1)) { bytes ->
                CompilationUnitModel.Parameters.parseFrom(bytes)
            }
        }

        // The bundled runtime's own exception rides as the cause, not as the thrown type
        assertEquals("Kotlin import model parameters cannot be deserialized", failure.message)
        assertIs<InvalidProtocolBufferException>(failure.cause)
    }

    @Test
    fun `propagates a parser's own failure unchanged`() {
        // Only a decode failure raises the decoding exception, so a parser's validation
        // failures keep their type and reach the caller
        val failure = assertFailsWith<IllegalArgumentException> {
            KotlinImportModelSerialization.decodeModelParameters(ByteArray(0)) { _ ->
                throw IllegalArgumentException("the parser rejected the parameters")
            }
        }

        assertEquals("the parser rejected the parameters", failure.message)
    }
}
