/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.SerializationTools
import org.jetbrains.kotlin.gradle.report.WorkerBuildMetrics
import org.jetbrains.kotlin.gradle.report.withWorkerBuildMetrics
import org.jetbrains.kotlin.gradle.utils.getFile
import org.jetbrains.kotlin.konan.target.Distribution
import org.jetbrains.kotlin.swiftexport.standalone.*
import org.jetbrains.kotlin.swiftexport.standalone.config.SwiftExportConfig
import org.jetbrains.kotlin.swiftexport.standalone.config.SwiftModuleConfig
import org.jetbrains.kotlin.swiftexport.standalone.config.SwiftModuleExportMode
import java.util.logging.Level
import java.util.logging.Logger

internal abstract class SwiftExportAction : WorkAction<SwiftExportAction.SwiftExportWorkParameters> {
    internal interface SwiftExportWorkParameters : SwiftExportTaskParameters, WorkParameters {
        val konanDistribution: Property<Distribution>
        val swiftModules: ListProperty<SwiftExportedModule>

        /** Where to write the [WorkerBuildMetrics]. Set only when a build report is requested. */
        val metricsFile: RegularFileProperty
    }

    private val swiftExportLogger = object : SwiftExportLogger {
        private val logger = Logger.getLogger(this::class.java.name)

        override fun report(severity: SwiftExportLogger.Severity, message: String) {
            logger.log(severity.logType(), message)
        }

        private fun SwiftExportLogger.Severity.logType(): Level = when (this) {
            SwiftExportLogger.Severity.Info -> Level.INFO
            SwiftExportLogger.Severity.Warning -> Level.WARNING
            SwiftExportLogger.Severity.Error -> Level.SEVERE
        }
    }

    override fun execute() {
        withWorkerBuildMetrics(parameters.metricsFile.orNull?.asFile) { metrics -> translate(metrics) }
    }

    private fun translate(metrics: WorkerBuildMetrics) {
        val exportSettings = parameters.swiftExportSettings
        val exportModules = parameters.swiftModules.zip(exportSettings) { modules, settings ->
            modules.map { module ->
                module.toInputModule(
                    createModuleConfig(
                        module.rootPackage,
                        module.exportMode,
                        settings
                    )
                )
            }.toSet()
        }.get()
        metrics.add(INPUT_MODULES_COUNT, exportModules.size.toLong())

        val swiftExportResult = metrics.measure(TRANSLATION_TIME) {
            runSwiftExport(exportModules, createSwiftExportConfig()).getOrThrow()
        }

        val modules = GradleSwiftExportModules(swiftExportResult.toPlainList())

        val modulesFile = parameters.swiftModulesFile.getFile()
        modulesFile.parentFile.mkdirs()
        modulesFile.writeText(SerializationTools.writeToJson(modules, baseDirectory = modulesFile.parentFile))

        metrics.add(OUTPUT_MODULES_COUNT, modules.modules.size.toLong())
        if (parameters.metricsFile.isPresent) {
            val generatedSources = parameters.outputPath.getFile().walkTopDown().filter { it.isFile }
            metrics.add(GENERATED_SOURCES_SIZE, generatedSources.sumOf { it.length() })
        }
    }

    private fun createModuleConfig(
        flattenPackage: String?,
        exportMode: SwiftExportedModuleMode,
        settings: Map<String, String>,
    ): SwiftModuleConfig {
        return SwiftModuleConfig(
            bridgeModuleName = parameters.bridgeModuleName.getOrElse(SwiftModuleConfig.DEFAULT_BRIDGE_MODULE_NAME),
            rootPackage = flattenPackage,
            experimentalFeatures = settings,
            exportMode = when (exportMode) {
                SwiftExportedModuleMode.FULL -> SwiftModuleExportMode.Full
                SwiftExportedModuleMode.TRANSITIVE -> SwiftModuleExportMode.Transitive
                SwiftExportedModuleMode.HIDDEN -> SwiftModuleExportMode.Excluded
            },
        )
    }

    private fun createSwiftExportConfig(): SwiftExportConfig {
        return SwiftExportConfig(
            outputPath = parameters.outputPath.getFile().toPath(),
            stableDeclarationsOrder = parameters.stableDeclarationsOrder.getOrElse(true),
            distribution = parameters.konanDistribution.get(),
            logger = swiftExportLogger,
            konanTarget = parameters.konanTarget.get(),
        )
    }
}

internal fun Set<SwiftExportModule>.toPlainList(): List<GradleSwiftExportModule> {
    val modules = mutableSetOf<GradleSwiftExportModule>()

    for (module in this) {
        val kgpModule = module.toKGPModule()
        if (kgpModule !in modules) {
            modules.add(kgpModule)
        }
    }

    return modules.toList()
}

private fun SwiftExportedModule.toInputModule(config: SwiftModuleConfig): InputModule {
    return InputModule(
        name = moduleName,
        path = artifact.toPath(),
        config = config
    )
}

private fun SwiftExportModule.toKGPModule(): GradleSwiftExportModule {
    return when (this) {
        is SwiftExportModule.BridgesToKotlin ->
            GradleSwiftExportModule.BridgesToKotlin(files.toKGPFiles(), bridgeName, name, dependencies.map { it.name })
        is SwiftExportModule.SwiftOnly ->
            GradleSwiftExportModule.SwiftOnly(swiftApi.toFile(), name, dependencies.map { it.name })
    }
}

private fun SwiftExportFiles.toKGPFiles(): GradleSwiftExportFiles {
    return GradleSwiftExportFiles(swiftApi.toFile(), kotlinBridges.toFile(), cHeaderBridges.toFile())
}
