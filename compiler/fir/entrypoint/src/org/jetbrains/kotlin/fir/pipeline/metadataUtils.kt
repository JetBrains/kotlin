/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.pipeline

import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.serialization.FirKLibSerializerExtension
import org.jetbrains.kotlin.fir.serialization.serializeSingleFirFile
import org.jetbrains.kotlin.library.SerializedMetadata
import org.jetbrains.kotlin.library.metadata.KlibMetadataProtoBuf
import org.jetbrains.kotlin.library.metadata.addMetadataFlagsToHeader
import org.jetbrains.kotlin.util.metadataVersion

fun buildKlibMetadata(
    configuration: CompilerConfiguration,
    firResult: AllModulesFrontendOutput,
    produceHeaderKlib: Boolean = false,
): SerializedMetadata {
    val metadataVersion = configuration.metadataVersion()
    val fragments = mutableMapOf<String, MutableList<ByteArray>>()

    val analysisResult = firResult.outputs
    for (output in analysisResult) {
        val (session, scopeSession, fir) = output

        val languageVersionSettings = configuration.languageVersionSettings
        for (firFile in fir) {
            val packageFragment = serializeSingleFirFile(
                firFile,
                session,
                scopeSession,
                actualizedExpectDeclarations = null,
                FirKLibSerializerExtension(
                    session, scopeSession, session.firProvider, metadataVersion,
                    exportKDoc = languageVersionSettings.supportsFeature(ExportKDocDocumentationToKlib),
                    additionalMetadataProvider = null
                ),
                languageVersionSettings,
                produceHeaderKlib = produceHeaderKlib,
            )
            fragments.getOrPut(firFile.packageFqName.asString()) { mutableListOf() }
                .add(packageFragment.toByteArray())
        }
    }

    val header = KlibMetadataProtoBuf.Header.newBuilder()
    header.moduleName = analysisResult.last().session.moduleData.name.asString()

    addMetadataFlagsToHeader(header, configuration.languageVersionSettings)

    val fragmentNames = mutableListOf<String>()
    val fragmentParts = mutableListOf<List<ByteArray>>()

    for ([fqName, fragment] in fragments.entries.sortedBy { it.key }) {
        fragmentNames += fqName
        fragmentParts += fragment
        header.addPackageFragmentName(fqName)
    }

    val module = header.build().toByteArray()
    val serializedMetadata = SerializedMetadata(module, fragmentParts, fragmentNames, metadataVersion.toArray())
    return serializedMetadata
}
