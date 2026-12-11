/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.tasks.locateOrRegisterTask
import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.TextFormat
import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.TypeRegistry
import org.jetbrains.kotlin.importmodels.proto.KotlinImportModels
import org.jetbrains.kotlin.importmodels.proto.Result
import java.nio.file.Path
import java.security.MessageDigest
import javax.inject.Inject
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

private const val DUMP_KOTLIN_IMPORT_MODELS_TASK_NAME = "dumpKotlinImportModels"

// The registry lets TextFormat expand the google.protobuf.Any payload of a Result into readable fields
private val textFormatRegistry: TypeRegistry by lazy {
    TypeRegistry.newBuilder()
        .add(KotlinImportModels.getDescriptor().messageTypes)
        .build()
}

internal val KotlinImportModelsDumpTaskSetupAction = KotlinProjectSetupAction {
    if (kotlinPropertiesProvider.dumpKotlinImportModels) {
        locateOrRegisterTask<KotlinImportModelsDumpTask>(DUMP_KOTLIN_IMPORT_MODELS_TASK_NAME) { task ->
            task.group = "ide"
            task.description =
                "Dumps the served Kotlin import models as serialized Result bytes and a readable text form"
            task.notCompatibleWithConfigurationCache(
                "Kotlin import model dump is a diagnostic reading live project state"
            )
        }
    }
}

@DisableCachingByDefault(because = "The dump is a diagnostic of the current configuration and is never reused")
internal abstract class KotlinImportModelsDumpTask : DefaultTask() {
    @get:Inject
    abstract val fileSystem: FileSystemOperations

    private val outputDirectory = project.layout.buildDirectory.dir("kotlin/import-models")
    private val producer = KotlinImportModelProducer(project)

    @TaskAction
    fun dumpModels() {
        val outputRoot = outputDirectory.get().asFile.toPath()
        if (outputRoot.exists()) fileSystem.delete { it.delete(outputRoot) }

        producer.enumerateRequests().forEach { request ->
            val resultBytes = producer.serveRequest(request.modelId, request.parameters)
            val resultText = TextFormat.printer().usingTypeRegistry(textFormatRegistry)
                .printToString(Result.parseFrom(resultBytes))
            val fileKey = importModelRequestFileKey(request.modelId, request.parameters)
            write(outputRoot.resolve("$fileKey.bin")) { it.writeBytes(resultBytes) }
            write(outputRoot.resolve("$fileKey.txt")) { it.writeText(resultText) }
        }
    }

    internal fun write(file: Path, writeBody: (Path) -> Unit) = try {
        file.parent.createDirectories()
        writeBody(file)
    } catch (e: Exception) {
        throw GradleException("Failed to write the Kotlin import model dump '${file.fileName}'", e)
    }
}

@OptIn(ExperimentalStdlibApi::class)
internal fun importModelRequestFileKey(modelId: String, parameters: ByteArray?): String {
    if (parameters == null) return modelId
    val hex = parameters.toHexString()
    return if (hex.length <= KEY_MAX_HEX_LENGTH) "$modelId-$hex"
    else "$modelId-${MessageDigest.getInstance("SHA-256").digest(parameters).toHexString().take(DIGEST_LENGTH)}"
}

// File names stay under the common 255-byte component limit even with a long model id
private const val KEY_MAX_HEX_LENGTH = 180
private const val DIGEST_LENGTH = 32
