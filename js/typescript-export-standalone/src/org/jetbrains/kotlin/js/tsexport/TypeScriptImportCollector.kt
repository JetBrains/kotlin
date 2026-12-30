/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.tsexport

import org.jetbrains.kotlin.analysis.api.klib.reader.KaModules
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.js.config.JsGenerationGranularity
import org.jetbrains.kotlin.js.config.ModuleKind
import org.jetbrains.kotlin.js.config.TsCompilationStrategy
import java.io.File
import java.nio.file.Paths

internal class TypeScriptImportCollector(
    private val config: TypeScriptExportConfig,
    private val modules: KaModules<TypeScriptModuleConfig>,
) {
    private var declarationLocation: DeclarationLocation? = null
    private val importsByArtifact = mutableMapOf<String, LinkedHashMap<String, LinkedHashSet<String>>>()

    fun <T> withDeclarationLocation(module: KaLibraryModule, fileKey: FileArtifactKey, block: () -> T): T {
        val previousLocation = declarationLocation
        declarationLocation = DeclarationLocation(module, fileKey)
        try {
            return block()
        } finally {
            declarationLocation = previousLocation
        }
    }

    fun addImport(name: String, module: KaLibraryModule, fileKey: FileArtifactKey): String? {
        val artifactConfiguration = config.artifactConfiguration
        if (artifactConfiguration.tsCompilationStrategy != TsCompilationStrategy.EACH_FILE ||
            artifactConfiguration.granularity == JsGenerationGranularity.WHOLE_PROGRAM ||
            artifactConfiguration.moduleKind == ModuleKind.PLAIN
        ) return null

        val currentLocation = declarationLocation ?: return null
        val sourceArtifact = artifactName(module, fileKey) ?: return null
        val currentArtifact = artifactName(currentLocation.module, currentLocation.fileKey) ?: return null
        if (currentArtifact == sourceArtifact) return null

        val imports = importsByArtifact.getOrPut(currentArtifact) { linkedMapOf() }
        if (imports.values.none { name in it }) {
            imports.getOrPut(sourceArtifact) { linkedSetOf() }.add(name)
        }
        return sourceArtifact
    }

    fun renderImports(externalModuleName: String): String {
        val imports = importsByArtifact[externalModuleName] ?: return ""
        val currentDirectory = Paths.get(externalModuleName).parent ?: Paths.get("")
        return buildString {
            for (entry in imports) {
                val sourceArtifact = entry.key
                val names = entry.value
                val relativePath = currentDirectory.relativize(Paths.get(sourceArtifact))
                    .toString()
                    .replace(File.separatorChar, '/')
                append("import { ")
                append(names.joinToString(", "))
                append(" } from \"")
                append(if (relativePath.startsWith('.')) relativePath else "./$relativePath")
                append(config.artifactConfiguration.moduleKind.jsExtension)
                append("\";\n")
            }
            append('\n')
        }
    }

    private fun artifactName(module: KaLibraryModule, fileKey: FileArtifactKey): String? {
        val jsOutputName = modules.jsOutputNameOf(module) ?: return null
        return when (config.artifactConfiguration.granularity) {
            JsGenerationGranularity.PER_FILE -> fileKey.externalModuleName(jsOutputName)
            JsGenerationGranularity.PER_MODULE -> jsOutputName
            JsGenerationGranularity.WHOLE_PROGRAM -> null
        }
    }
}

private data class DeclarationLocation(
    val module: KaLibraryModule,
    val fileKey: FileArtifactKey
)

