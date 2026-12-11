/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.tsexport

import org.jetbrains.kotlin.analysis.api.klib.reader.KaModules
import org.jetbrains.kotlin.analysis.api.klib.reader.createKaModulesForStandaloneAnalysis
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.impl.deduplicating
import org.jetbrains.kotlin.ir.backend.js.tsexport.ExportedDeclaration
import org.jetbrains.kotlin.ir.backend.js.tsexport.toTypeScript
import org.jetbrains.kotlin.ir.backend.js.tsexport.toTypeScriptFragment
import org.jetbrains.kotlin.js.common.safeModuleName
import org.jetbrains.kotlin.js.config.JsGenerationGranularity
import org.jetbrains.kotlin.js.config.TsCompilationStrategy
import org.jetbrains.kotlin.js.config.WebArtifactConfiguration
import org.jetbrains.kotlin.library.jsOutputName
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.loader.KlibLoaderErrorReporterCallback
import org.jetbrains.kotlin.library.loader.reportLoadingProblemsIfAny
import org.jetbrains.kotlin.library.metadata.KlibInputModule
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.platform.TargetPlatform
import java.io.File
import java.nio.file.Path

public data class TypeScriptExportConfig(
    public val targetPlatform: TargetPlatform,
    public val artifactConfiguration: WebArtifactConfiguration,
    public val compileLongAsBigInt: Boolean,
    public val implementableInterfaces: Boolean,
    public val exportableSuspendLambdas: Boolean,
    public val compileSuspendAsJsGenerator: Boolean,
    public val dataClassCopyRespectsConstructorVisibility: Boolean,
    public val useUnknownInsteadAny: Boolean,
    public val additionalExportedDeclarationNames: Set<FqName> = emptySet(),
)

public typealias InputModule = KlibInputModule<TypeScriptModuleConfig>

/**
 * @property outputName The equivalent of passing the `-Xir-per-module-output-name` compiler flag or setting
 *   the `outputModuleName` Gradle option.
 */
public data class TypeScriptModuleConfig(
    public val outputName: String?,
)

public fun runTypeScriptExport(
    klibs: List<KlibInputModule<TypeScriptModuleConfig>>,
    config: TypeScriptExportConfig,
    diagnosticReporter: DiagnosticReporter,
): List<File> {
    if (config.artifactConfiguration.tsCompilationStrategy == TsCompilationStrategy.NONE) {
        return emptyList()
    }

    val kaModules = createKaModulesForStandaloneAnalysis(klibs, config.targetPlatform)
    val context = TypeScriptExportContext(config, diagnosticReporter.deduplicating(), kaModules)
    val exportModel = kaModules.use { kaModules ->
        val generator = ExportModelGenerator(context)
        analyze(kaModules.useSiteModule) {
            generator.generateExport(kaModules)
        }
    }

    if (exportModel.isEmpty() || diagnosticReporter.hasErrors) return emptyList()

    val artifacts = TsArtifactProducer.generateArtifacts(exportModel, config.artifactConfiguration.granularity)
    config.artifactConfiguration.outputDirectory.normalizedAbsoluteFile.mkdirs()
    return when (config.artifactConfiguration.tsCompilationStrategy) {
        TsCompilationStrategy.NONE -> emptyList()
        TsCompilationStrategy.MERGED -> {
            writeMergedTsFile(artifacts, config.artifactConfiguration, config.artifactConfiguration.moduleName)
        }
        TsCompilationStrategy.EACH_FILE -> {
            when (config.artifactConfiguration.granularity) {
                JsGenerationGranularity.WHOLE_PROGRAM -> {
                    val jsFileName = config.artifactConfiguration.outputJsFile().name
                    writeMergedTsFile(artifacts, config.artifactConfiguration, jsFileName)
                }
                JsGenerationGranularity.PER_FILE, JsGenerationGranularity.PER_MODULE, JsGenerationGranularity.PER_CLASS -> artifacts.map { artifact ->
                    val jsFileName = config.artifactConfiguration.outputJsFile(artifact.externalModuleName).name
                    val dtsFile = config.artifactConfiguration.outputDtsFile(artifact.externalModuleName).normalizedAbsoluteFile
                    dtsFile.parentFile?.mkdirs()
                    val tsDefinitions = buildString {
                        append(context.imports.renderImports(artifact.externalModuleName))
                        append(
                            listOf(artifact.exportModel.toTypeScriptFragment(config.artifactConfiguration.moduleKind))
                                .toTypeScript(jsFileName, config.artifactConfiguration.moduleKind)
                        )
                    }
                    dtsFile.writeText(tsDefinitions)
                    dtsFile
                }
            }
        }
    }
}

public fun createTypeScriptExportInputModule(
    klibPath: Path,
    errorReporter: KlibLoaderErrorReporterCallback,
): KlibInputModule<TypeScriptModuleConfig> {
    val result = KlibLoader { libraryPaths(klibPath.toString()) }.load()
    result.reportLoadingProblemsIfAny(errorReporter)
    val library = result.librariesStdlibFirst.single()
    return KlibInputModule(library.uniqueName, klibPath, TypeScriptModuleConfig(outputName = library.jsOutputName))
}

private fun writeMergedTsFile(
    artifacts: List<TypeScriptModuleArtifact>,
    config: WebArtifactConfiguration,
    moduleName: String,
): List<File> {
    val dtsFile = config.outputDtsFile().normalizedAbsoluteFile
    val mergedTsDefinitions = artifacts
        .map { it.exportModel.toTypeScriptFragment(config.moduleKind) }
        .toTypeScript(moduleName, config.moduleKind)
    dtsFile.writeText(mergedTsDefinitions)

    return listOf(dtsFile)
}

private val File.normalizedAbsoluteFile
    get() = absoluteFile.normalize()

internal data class ProcessedModule(
    val library: KaLibraryModule,
    val declarationsGroupedByFile: Map<FileArtifactKey, List<ExportedDeclaration>>,
    val jsOutputName: String,
)

/**
 * @property fileName If the source file was annotated with `@JsFileName`, the argument of the annotation, otherwise the name
 *   of the source file without extension.
 */
internal data class FileArtifactKey(
    val packageFqName: FqName,
    val fileName: String,
)

internal fun FileArtifactKey.externalModuleName(jsOutputName: String): String = buildString {
    append(jsOutputName)
    append("/")
    val prefix = packageFqName.asString().replace('.', '/')
    append(prefix)
    if (prefix.isNotEmpty()) {
        append("/")
    }
    append(fileName)
    append(".export")
}

internal fun KaModules<TypeScriptModuleConfig>.jsOutputNameOf(library: KaLibraryModule): String? {
    if (library !in mainModules) return null
    return configFor(library).outputName ?: library.libraryName.safeModuleName
}
