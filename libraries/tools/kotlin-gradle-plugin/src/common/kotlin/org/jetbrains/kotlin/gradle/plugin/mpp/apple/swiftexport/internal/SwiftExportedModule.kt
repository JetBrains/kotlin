/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.internal

import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity.FATAL
import org.jetbrains.kotlin.gradle.plugin.internal.KotlinProjectSharedDataProvider
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SWIFT_EXPORT_METADATA_SCHEMA_VERSION
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportDeclaredModuleOptions
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportDependencySelector
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.SwiftExportMetadata
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.applySwiftExportConsumerOverrides
import org.jetbrains.kotlin.gradle.plugin.mpp.export.internal.deserializeSwiftExportMetadata
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.GenerateSyntheticLinkageImportProject
import org.jetbrains.kotlin.gradle.utils.LazyResolvedConfigurationWithArtifacts
import org.jetbrains.kotlin.gradle.utils.lowerCamelCaseName
import java.io.File
import java.io.Serializable

/**
 * KGP-side copy of `SwiftModuleExportMode`. The standalone type can't be used here: `swift-export-standalone` is
 * `compileOnly` in KGP and this value is serialized into worker parameters. [SwiftExportAction] maps between the two.
 */
internal enum class SwiftExportedModuleMode {
    /** The whole public API is translated. */
    FULL,

    /** Only what fully exported modules refer to is translated. */
    TRANSITIVE,

    /**
     * Only the types other modules refer to are emitted, as empty stubs. The klib stays on the analysis path,
     * so declarations in other modules that mention its types are still exported.
     */
    HIDDEN,
}

/**
 * Represents a module that will be exported to Swift.
 *
 * @property moduleName The name of the module in Swift
 * @property rootPackage Optional root package configuration, used for package flattening only with [SwiftExportedModuleMode.FULL]
 * @property artifact The artifact file containing the module
 * @property exportMode How Swift Export translates this module
 */
internal interface SwiftExportedModule : Serializable {
    val moduleName: String
    val rootPackage: String?
    val artifact: File
    val exportMode: SwiftExportedModuleMode
}

internal fun createFullyExportedSwiftExportedModule(
    moduleName: String,
    rootPackage: String?,
    artifact: File,
): SwiftExportedModule {
    return SwiftExportedModuleImp(
        moduleName,
        rootPackage,
        artifact,
        SwiftExportedModuleMode.FULL
    )
}

internal fun createTransitiveSwiftExportedModule(
    moduleName: String,
    artifact: File,
): SwiftExportedModule {
    return SwiftExportedModuleImp(
        moduleName,
        null,
        artifact,
        SwiftExportedModuleMode.TRANSITIVE
    )
}

internal fun createHiddenSwiftExportedModule(
    moduleName: String,
    artifact: File,
): SwiftExportedModule {
    return SwiftExportedModuleImp(
        moduleName,
        null,
        artifact,
        SwiftExportedModuleMode.HIDDEN
    )
}

internal fun collectModules(
    exportConfiguration: LazyResolvedConfigurationWithArtifacts,
    apiConfiguration: LazyResolvedConfigurationWithArtifacts?,
    metadataConfiguration: LazyResolvedConfigurationWithArtifacts?,
    sharedMetadata: KotlinProjectSharedDataProvider<SwiftExportMetadata>?,
    exportedModules: Set<SwiftExportedDependency>,
    dependencyOptionsOverrides: Map<SwiftExportDependencySelector, SwiftExportDeclaredModuleOptions>,
    rootModuleName: String,
    integrationDsl: String,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
): List<SwiftExportedModule> {
    val modules = applySwiftExportConsumerOverrides(
        modules = swiftExportedModules(
            exportConfiguration = exportConfiguration,
            apiConfiguration = apiConfiguration,
            exportedModules = exportedModules,
            reportDiagnostic = reportDiagnostic,
        ),
        overrides = dependencyOptionsOverrides,
        metadataByComponent = buildMap {
            if (metadataConfiguration != null) {
                putAll(metadataConfiguration.metadataByComponent(reportDiagnostic))
            }
            if (sharedMetadata != null) {
                putAll(sharedMetadata.metadataByComponent(reportDiagnostic))
            }
        },
        exportConfiguration = exportConfiguration,
        apiConfiguration = apiConfiguration,
        rootModuleName = rootModuleName,
        integrationDsl = integrationDsl,
        reportDiagnostic = reportDiagnostic,
    )
    val allModules = modules + swiftPMImportCinteropModules(exportConfiguration)
    validateSwiftExportModuleName(
        moduleName = rootModuleName,
        module = "the module being exported",
        integrationDsl = integrationDsl,
        reportDiagnostic = reportDiagnostic,
    )
    allModules.forEach { module ->
        validateSwiftExportModuleName(
            moduleName = module.moduleName,
            module = module.artifact.name,
            integrationDsl = integrationDsl,
            reportDiagnostic = reportDiagnostic,
        )
    }
    return allModules
}

private fun swiftPMImportCinteropModules(
    exportConfiguration: LazyResolvedConfigurationWithArtifacts,
): List<SwiftExportedModule> {
    val modules = LinkedHashMap<File, SwiftExportedModule>()
    for (dependency in exportConfiguration.allResolvedDependencies) {
        val moduleVersion = dependency.selected.moduleVersion ?: continue
        for (artifact in exportConfiguration.getArtifacts(dependency.selected)) {
            if (!artifact.file.isSwiftPMImportCinteropKlib || artifact.file in modules) continue
            modules[artifact.file] = createTransitiveSwiftExportedModule(
                moduleName = "${moduleVersion.inheritedName}_${GenerateSyntheticLinkageImportProject.SWIFT_PM_IMPORT_CINTEROP_NAME}"
                    .normalizedSwiftExportModuleName,
                artifact = artifact.file,
            )
        }
    }
    return modules.values.toList()
}

private class ResolvedArtifactWithVersionIdentifier(
    val moduleVersion: ModuleVersionIdentifier,
    val artifact: ResolvedArtifactResult,
) : Serializable {
    private val artifactFilePath: String get() = artifact.file.absolutePath

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as ResolvedArtifactWithVersionIdentifier

        return artifactFilePath == other.artifactFilePath
    }

    override fun hashCode(): Int {
        return 31 * artifactFilePath.hashCode()
    }

    fun defaultExportedModuleName(): String {
        val componentId = artifact.id.componentIdentifier
        return defaultSwiftExportModuleName(componentId, moduleVersion)
            ?: error("Unexpected component identifier type: ${componentId::class}")
    }
}

/**
 * Default name of a fully exported module, before normalization: the project path for a project, the coordinates
 * for an external module, `null` for anything else. Also used by the consumer overrides, so a promoted dependency
 * is named like an `api` one.
 */
internal fun defaultSwiftExportModuleName(id: ComponentIdentifier, moduleVersion: ModuleVersionIdentifier?): String? =
    when (id) {
        is ProjectComponentIdentifier -> id.projectPath
        is ModuleComponentIdentifier -> moduleVersion?.inheritedName
        else -> null
    }

internal fun swiftExportedModules(
    exportConfiguration: LazyResolvedConfigurationWithArtifacts,
    apiConfiguration: LazyResolvedConfigurationWithArtifacts?,
    exportedModules: Set<SwiftExportedDependency>,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
) = findAndCreateSwiftExportedModules(
    exportedModules = exportedModules,
    resolvedExportArtifacts = exportConfiguration.filteredArtifacts { allResolvedDependencies },
    resolvedDirectApiArtifacts = apiConfiguration
        ?.filteredArtifacts {
            root.dependencies
                .filterIsInstance<ResolvedDependencyResult>()
                .filterNot { it.isConstraint }
        }
        ?: emptySet(),
    reportDiagnostic = reportDiagnostic,
)

/**
 * Reads the Swift Export metadata published by each resolved dependency, keyed by the owning component so it can be
 * correlated with the klib artifacts collected from the same dependency graph.
 *
 * The receiver is expected to be resolved requesting the `swiftExportMetadata` variant, so [resolvedArtifacts] contains
 * only the metadata JSONs. Dependencies without such a variant are simply absent (lenient artifact view). Artifacts that
 * are missing on disk are silently skipped. Metadata carrying an unsupported [SwiftExportMetadata.schemaVersion] is
 * skipped with a warning ([KotlinToolingDiagnostics.SwiftExportUnsupportedMetadataSchemaVersion]), as well as metadata that
 * fails to decode - ([KotlinToolingDiagnostics.SwiftExportMalformedMetadata]).
 */
internal fun LazyResolvedConfigurationWithArtifacts.metadataByComponent(
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
): Map<ComponentIdentifier, SwiftExportMetadata> {
    return resolvedArtifacts.mapNotNull { artifact ->
        if (!artifact.file.exists()) return@mapNotNull null
        val metadata = try {
            artifact.file.inputStream().use(::deserializeSwiftExportMetadata)
        } catch (e: Exception) {
            reportDiagnostic(
                KotlinToolingDiagnostics.SwiftExportMalformedMetadata(
                    artifact.id.componentIdentifier.displayName,
                    e.message,
                )
            )
            return@mapNotNull null
        }
        if (metadata.schemaVersion != SWIFT_EXPORT_METADATA_SCHEMA_VERSION) {
            reportDiagnostic(
                KotlinToolingDiagnostics.SwiftExportUnsupportedMetadataSchemaVersion(
                    artifact.id.componentIdentifier.displayName,
                    metadata.schemaVersion,
                    SWIFT_EXPORT_METADATA_SCHEMA_VERSION,
                )
            )
            return@mapNotNull null
        }
        artifact.id.componentIdentifier to metadata
    }.toMap()
}

/**
 * Reads the Swift Export metadata shared by same-build subproject dependencies as a secondary variant, keyed by the
 * owning [ProjectComponentIdentifier] so it can be correlated with the klib artifacts the same way the published
 * metadata is (both use [ResolvedArtifactWithVersionIdentifier.rootComponentId], i.e. `resolvedVariant.owner`).
 * Malformed entries and entries with an incompatible [SwiftExportMetadata.schemaVersion] are skipped.
 */
internal fun KotlinProjectSharedDataProvider<SwiftExportMetadata>.metadataByComponent(
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
): Map<ComponentIdentifier, SwiftExportMetadata> {
    return buildMap {
        for (dependency in allResolvedDependencies) {
            val componentOwnerId = dependency.resolvedVariant.owner
            // getProjectDataFromDependencyOrNull swallows deserialization exceptions and returns null, so no need
            // to catch errors here.
            val metadata = getProjectDataFromDependencyOrNull(dependency) ?: continue
            if (metadata.schemaVersion != SWIFT_EXPORT_METADATA_SCHEMA_VERSION) {
                reportDiagnostic(
                    KotlinToolingDiagnostics.SwiftExportUnsupportedMetadataSchemaVersion(
                        componentOwnerId.displayName,
                        metadata.schemaVersion,
                        SWIFT_EXPORT_METADATA_SCHEMA_VERSION,
                    )
                )
                continue
            }
            put(componentOwnerId, metadata)
        }
    }
}

private fun LazyResolvedConfigurationWithArtifacts.filteredArtifacts(
    dependenciesSelector: LazyResolvedConfigurationWithArtifacts.() -> Iterable<ResolvedDependencyResult>
): Set<ResolvedArtifactWithVersionIdentifier> {
    return dependenciesSelector().mapNotNullTo(mutableSetOf()) { dependency ->
        val artifacts = getArtifacts(dependency.selected).filterNot {
            it.file.isCinteropKlib || it.file.isJavaJar
        }

        val moduleVersion = dependency.selected.moduleVersion

        if (artifacts.isNotEmpty() && moduleVersion != null) {
            ResolvedArtifactWithVersionIdentifier(moduleVersion, artifacts.single())
        } else {
            null
        }
    }
}

internal val File.isCinteropKlib get() = name.contains("-cinterop-") || name.contains("Cinterop-")

/**
 * Not every cinterop KLIB, because for swift export we are allowing only cinterop klibs that were smpImported.
 *
 * The reason for that:
 * Swift Export would produce a Swift source file, defining the exported API. If that API uses a type that came from cinterop,
 * we would have to write an import of a module, from which that type came. And we would have to write a way for SPM to find
 * the original clang module with that type and to link with that.
 *
 * But for generic cinterop KLIB we cannot do that.
 *
 * For Objective-C export it was achievable through forward declarations. But for Swift there is no analog of forward declarations.
 *
 */
internal val File.isSwiftPMImportCinteropKlib: Boolean
    get() = name.contains("-cinterop-${GenerateSyntheticLinkageImportProject.SWIFT_PM_IMPORT_CINTEROP_NAME}") ||
            name.contains("$publishedSwiftPMImportCinteropKlibInfix-") ||
            name.endsWith("$publishedSwiftPMImportCinteropKlibInfix.klib")

/**
 * A published dependency resolves to the file name from its Gradle module metadata, which is the packed klib
 * archive name `<project>-<target>Cinterop-<interop>Main[-<version>].klib` (see `maybeCreateKlibPackingTask`).
 * Only main compilation cinterops are published.
 */
private val publishedSwiftPMImportCinteropKlibInfix = lowerCamelCaseName(
    "Cinterop-${GenerateSyntheticLinkageImportProject.SWIFT_PM_IMPORT_CINTEROP_NAME}",
    KotlinCompilation.MAIN_COMPILATION_NAME,
)

private val File.isJavaJar get() = extension == "jar"

private fun findAndCreateSwiftExportedModules(
    exportedModules: Set<SwiftExportedDependency>,
    resolvedExportArtifacts: Set<ResolvedArtifactWithVersionIdentifier>,
    resolvedDirectApiArtifacts: Set<ResolvedArtifactWithVersionIdentifier>,
    reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
): List<SwiftExportedModule> {
    val result = mutableListOf<SwiftExportedModule>()
    val processedComponents = mutableSetOf<ResolvedArtifactWithVersionIdentifier>()
    val missingModules = mutableListOf<SwiftExportedDependency>()

    // Process all explicitly exported modules
    for (explicitModule in exportedModules) {
        val matchingArtifact = resolvedExportArtifacts.find { artifact ->
            val componentId = artifact.artifact.id.componentIdentifier

            when (explicitModule) {
                is SwiftExportedDependency.External -> {
                    // It's a regular external dependency. Match by group and name.
                    artifact.moduleVersion.group == explicitModule.coordinates.group &&
                            artifact.moduleVersion.name == explicitModule.coordinates.name
                }
                is SwiftExportedDependency.Project -> {
                    // For project dependencies, we match by project path.
                    if (componentId is ProjectComponentIdentifier) {
                        // Check if the artifact's project path matches the path stored in our module's name.
                        componentId.projectPath == explicitModule.projectPath
                    } else {
                        // This artifact is not from a project, so it cannot be a match.
                        false
                    }
                }
            }
        }

        if (matchingArtifact != null) {
            result.add(
                createFullyExportedSwiftExportedModule(
                    // Validate the derived name only if it is used, an unused invalid name must not fail the build.
                    explicitModule.moduleName.orNull
                        ?: normalizedAndValidatedModuleName(explicitModule, reportDiagnostic),
                    explicitModule.flattenPackage.orNull,
                    matchingArtifact.artifact.file
                )
            )

            // Track which components we've processed
            processedComponents.add(matchingArtifact)
        } else {
            missingModules.add(explicitModule)
        }
    }

    if (missingModules.isNotEmpty()) {
        // export() asks for these modules, so a build without them is broken.
        reportDiagnostic(
            KotlinToolingDiagnostics.SwiftExportModuleResolutionError(
                missingModules.map { it.name },
                severity = FATAL,
            )
        )
    }

    for (artifact in resolvedDirectApiArtifacts) {
        if (artifact in processedComponents) continue
        result.add(
            createFullyExportedSwiftExportedModule(
                moduleName = artifact.defaultExportedModuleName().normalizedSwiftExportModuleName,
                rootPackage = null,
                artifact = artifact.artifact.file,
            )
        )
        // Track which components we've processed
        processedComponents.add(artifact)
    }

    // Then process remaining components as transitive
    resolvedExportArtifacts
        .filterNot { artifact -> artifact in processedComponents }
        .forEach { artifact ->
            result.add(
                createTransitiveSwiftExportedModule(
                    moduleName = artifact.moduleVersion.inheritedName.normalizedSwiftExportModuleName,
                    artifact = artifact.artifact.file
                )
            )
        }

    return result
}

private data class SwiftExportedModuleImp(
    override val moduleName: String,
    override val rootPackage: String?,
    override val artifact: File,
    override val exportMode: SwiftExportedModuleMode,
) : SwiftExportedModule

private fun normalizedAndValidatedModuleName(module: SwiftExportedDependency, reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit) =
    module.inheritedName.normalizedSwiftExportModuleName.also {
        validateSwiftExportModuleIdentifier(
            it,
            module.name,
            "swiftExport { export(...) { moduleName = ... } }",
            reportDiagnostic,
        )
    }
