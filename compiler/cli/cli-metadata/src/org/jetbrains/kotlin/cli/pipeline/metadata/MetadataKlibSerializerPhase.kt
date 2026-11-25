/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline.metadata

import org.jetbrains.kotlin.cli.common.metadataDestinationDirectory
import org.jetbrains.kotlin.cli.metadata.buildKotlinMetadataLibrary
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.PerformanceNotifications
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.config.perfManager
import org.jetbrains.kotlin.fir.pipeline.buildKlibMetadata
import org.jetbrains.kotlin.library.*
import kotlin.io.path.absolute

object MetadataKlibInMemorySerializerPhase : PipelinePhase<MetadataFrontendPipelineArtifact, MetadataInMemorySerializationArtifact>(
    name = "MetadataKlibInMemorySerializerPhase",
    preActions = setOf(PerformanceNotifications.KlibMetadataWritingStarted),
    postActions = setOf(CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: MetadataFrontendPipelineArtifact): MetadataInMemorySerializationArtifact {
        (val firResult = frontendOutput, val configuration, val _ = sourceFiles) = input
        val serializedMetadata = buildKlibMetadata(configuration, firResult)
        return MetadataInMemorySerializationArtifact(serializedMetadata, configuration)
    }
}

object MetadataKlibFileWriterPhase : PipelinePhase<MetadataInMemorySerializationArtifact, MetadataSerializationArtifact>(
    name = "MetadataKlibFileWriterPhase",
    preActions = setOf(),
    postActions = setOf(PerformanceNotifications.KlibMetadataWritingFinished, CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: MetadataInMemorySerializationArtifact): MetadataSerializationArtifact {
        val destDir = input.configuration.metadataDestinationDirectory!!
        writeToDisc(input, destDir)

        return MetadataSerializationArtifact(
            outputInfo = null,
            input.configuration,
            destDir.canonicalPath,
        )
    }

    fun writeToDisc(input: MetadataInMemorySerializationArtifact, destDir: java.io.File) {
        buildKotlinMetadataLibrary(input.configuration, input.metadata, destDir)

        loadSizeInfo(destDir.toPath().absolute())?.flatten()?.let { stats ->
            input.configuration.perfManager?.registerKlibElementStats(stats)
        }
    }
}
