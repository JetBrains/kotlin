/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.driver.phases

import org.jetbrains.kotlin.backend.common.phaser.createSimpleNamedCompilerPhase
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.LinkKlibsContext
import org.jetbrains.kotlin.backend.konan.LinkKlibsOutput
import org.jetbrains.kotlin.backend.konan.NativeSecondStageCompilationConfig
import org.jetbrains.kotlin.backend.konan.cexport.*
import org.jetbrains.kotlin.backend.konan.driver.NativeBackendPhaseContext
import java.nio.file.Path

internal val BuildCExports = createSimpleNamedCompilerPhase<LinkKlibsContext, K1FrontendPhaseOutput, CAdapterExportedElements>(
        "BuildCExports",
        outputIfNotEnabled = { _, _, _, _ -> error("") }
) { context, input ->
    val prefix = context.config.cExportPrefix

    val typeTranslator = CAdapterTypeTranslator(prefix)
    CAdapterGenerator(context, typeTranslator).buildExports(input.moduleDescriptor, input.klibModuleDescriptors)
}

/**
 * IR variant of [BuildCExports]: builds the C export model (phase 1) from the linked IR of the exported modules,
 * without touching K1 descriptors. Runs post-linkage (unlike [BuildCExports]), where the IR symbols are bound.
 */
internal val BuildCExportsFromIr = createSimpleNamedCompilerPhase<NativeBackendPhaseContext, LinkKlibsOutput, CAdapterExportedElements>(
        "BuildCExportsFromIr",
        outputIfNotEnabled = { _, _, _, _ -> error("") }
) { context, input ->
    val config = context.config
    val prefix = config.cExportPrefix
    val exportedLibraries = (config.loadedKlibs.included + config.loadedKlibs.exported).toSet()
    // Emit the exported modules in the same stable reverse-topological order as the K1 path
    val fragmentByLibrary = input.irModules.associateBy { it.kotlinLibrary }
    val orderedFragments = config.cacheSupport.klibDag.librariesReverseTopoSorted
            .filter { it in exportedLibraries }
            .mapNotNull { fragmentByLibrary[it] }
    CAdapterIrGenerator(prefix, input.irBuiltIns).buildExports(orderedFragments)
}

private val NativeSecondStageCompilationConfig.cExportPrefix: String
    get() = fullExportedNamePrefix.replace("-|\\.".toRegex(), "_")

internal data class CExportGenerateApiInput(
        val elements: CAdapterExportedElements,
        val headerPath: Path,
        val defPath: Path?,
        val cppAdapterPath: Path,
)

internal val CExportGenerateApiPhase = createSimpleNamedCompilerPhase<NativeBackendPhaseContext, CExportGenerateApiInput>(
        name = "CExportGenerateApi",
) { context, input ->
    CAdapterApiExporter(
            elements = input.elements,
            headerPath = input.headerPath,
            defPath = input.defPath,
            cppAdapterPath = input.cppAdapterPath,
            target = context.config.target,
    ).makeGlobalStruct()
}

internal class CExportCompileAdapterInput(
        val cppAdapterPath: Path,
        val bitcodeAdapterPath: Path,
)

internal val CExportCompileAdapterPhase = createSimpleNamedCompilerPhase<NativeBackendPhaseContext, CExportCompileAdapterInput>(
        name = "CExportCompileAdapter",
) { context, input ->
    produceCAdapterBitcode(context.config.clang, input.cppAdapterPath, input.bitcodeAdapterPath)
}
