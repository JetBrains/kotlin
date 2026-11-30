/*
 * Copyright 2010-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp

import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.metadata.getPublishedPlatformCompilations
import org.jetbrains.kotlin.gradle.targets.metadata.isNativeSourceSet
import org.jetbrains.kotlin.gradle.targets.native.internal.CInteropCommonizerCompositeMetadataJarBundling.cinteropMetadataDirectoryPath
import org.jetbrains.kotlin.gradle.utils.*
import java.io.Serializable

// FIXME support module classifiers for PM2.0 or drop this class in favor of KotlinModuleIdentifier
@kotlinx.serialization.Serializable
open class ModuleDependencyIdentifier(
    @get:Input
    open val groupId: String?,

    @get:Input
    open val moduleId: String,
) : Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ModuleDependencyIdentifier) return false

        if (groupId != other.groupId) return false
        if (moduleId != other.moduleId) return false

        return true
    }

    override fun hashCode(): Int {
        var result = groupId?.hashCode() ?: 0
        result = 31 * result + moduleId.hashCode()
        return result
    }

    operator fun component1(): String? = groupId
    operator fun component2(): String = moduleId

    override fun toString(): String {
        return "${groupId}-${moduleId}"
    }
}

sealed class SourceSetMetadataLayout(
    @get:Input
    val name: String,
    @get:Internal
    val archiveExtension: String,
) : Serializable {
    object METADATA : SourceSetMetadataLayout("metadata", "jar")
    object KLIB : SourceSetMetadataLayout("klib", "klib")

    override fun toString(): String = name

    companion object {
        private val values get() = listOf(METADATA, KLIB)

        fun byName(name: String): SourceSetMetadataLayout? = values.firstOrNull { it.name == name }

        fun chooseForProducingProject() =
            /** A producing project will now only generate Granular source sets metadata as a KLIB */
            KLIB
    }
}

/**
 * Represents the structure of "shared" source sets within a Kotlin Project.
 * Note: This entity is designed to only list "shared" source sets.
 * No "platform" source sets will be listed.
 */
data class KotlinProjectStructureMetadata(
    @Input
    val sourceSetNamesByVariantName: Map<String, Set<String>>,

    @Input
    val sourceSetsDependsOnRelation: Map<String, Set<String>>,

    @Nested
    val sourceSetBinaryLayout: Map<String, SourceSetMetadataLayout>,

    @Internal
    val sourceSetModuleDependencies: Map<String, Set<ModuleDependencyIdentifier>>,

    @Input
    val sourceSetCInteropMetadataDirectory: Map<String, String>,

    @Input
    val hostSpecificSourceSets: Set<String>,

    @get:Input
    val isPublishedAsRoot: Boolean,

    @get:Input
    val sourceSetNames: Set<String>,

    @Input
    val formatVersion: String = FORMAT_VERSION_0_3_3,
) : Serializable {
    @Suppress("UNUSED") // Gradle input
    @get:Input
    internal val sourceSetModuleDependenciesInput: Map<String, Set<Pair<String, String>>>
        get() = sourceSetModuleDependencies.mapValues { (_, ids) -> ids.map { (group, module) -> group.orEmpty() to module }.toSet() }

    companion object {
        internal const val FORMAT_VERSION_0_1 = "0.1"

        // + binaryFormat (klib, metadata/jar)
        internal const val FORMAT_VERSION_0_2 = "0.2"

        // + 'hostSpecific' flag for source sets
        internal const val FORMAT_VERSION_0_3 = "0.3"

        // + 'isPublishedInRootModule' top-level flag
        internal const val FORMAT_VERSION_0_3_1 = "0.3.1"

        // + 'sourceSetCInteropMetadataDirectory' map
        internal const val FORMAT_VERSION_0_3_2 = "0.3.2"

        // + 'sourceSetsNames'
        internal const val FORMAT_VERSION_0_3_3 = "0.3.3"
    }
}

internal val KotlinMultiplatformExtension.kotlinProjectStructureMetadata: KotlinProjectStructureMetadata by extrasStoredProperty {
    buildKotlinProjectStructureMetadata(this)
}

/**
 * Return the name of the variant, taking into account that external targets might pass `.*-published` whereas
 * internally maintained targets will pass the name of the original dependency configuration
 *
 * ### Example
 * external target: `apiElements-published` -> `apiElements`
 * non-external target: `apiElements` -> `apiElements`
 *
 */
private val KotlinUsageContext.variantName get() = kotlinVariantNameFromPublishedVariantName(name)

private fun buildKotlinProjectStructureMetadata(extension: KotlinMultiplatformExtension): KotlinProjectStructureMetadata {
    val project = extension.project
    require(project.state.executed) { "Cannot build 'KotlinProjectStructureMetadata' during project configuration phase" }

    val sourceSetsWithMetadataCompilations = extension.targets
        .getByName(KotlinMetadataTarget.METADATA_TARGET_NAME)
        .compilations.associateBy { it.defaultSourceSet }

    val publishedVariantsNamesWithCompilation = project.future { getPublishedPlatformCompilations(project).mapKeys { it.key.variantName } }
        .getOrThrow()

    return KotlinProjectStructureMetadata(
        sourceSetNamesByVariantName = publishedVariantsNamesWithCompilation.mapValues { (_, compilation) ->
            compilation.allKotlinSourceSets.filter { it in sourceSetsWithMetadataCompilations }.map { it.name }.toSet()
        },
        sourceSetsDependsOnRelation = sourceSetsWithMetadataCompilations.keys.associate { sourceSet ->
            sourceSet.name to sourceSet.dependsOn.filter { it in sourceSetsWithMetadataCompilations }.map { it.name }.toSet()
        },
        /** Will be populated in task action [GenerateProjectStructureMetadata.generateMetadataXml] because requires configuration resolution */
        sourceSetModuleDependencies = emptyMap(),
        sourceSetCInteropMetadataDirectory = sourceSetsWithMetadataCompilations.keys
            .filter { it.isNativeSourceSet.getOrThrow() }
            .associate { sourceSet -> sourceSet.name to cinteropMetadataDirectoryPath(sourceSet.name) },
        hostSpecificSourceSets = project.future { getHostSpecificSourceSets(project) }.getOrThrow()
            .filter { it in sourceSetsWithMetadataCompilations }.map { it.name }
            .toSet(),
        sourceSetBinaryLayout = sourceSetsWithMetadataCompilations.keys.associate { sourceSet ->
            sourceSet.name to SourceSetMetadataLayout.chooseForProducingProject()
        },
        isPublishedAsRoot = true,
        sourceSetNames = sourceSetsWithMetadataCompilations.keys.map { it.name }.toSet(),
    )
}

internal fun KotlinProjectStructureMetadata.toJson(): String {
    return KotlinProjectStructureMetadataJson(
        projectStructure = ProjectStructureNodeJson(
            formatVersion = formatVersion,
            isPublishedAsRoot = isPublishedAsRoot,
            variants = sourceSetNamesByVariantName.map { (variantName, sourceSets) ->
                VariantNodeJson(
                    name = variantName,
                    sourceSet = sourceSets.toList(),
                )
            },
            sourceSets = sourceSetNames.map { sourceSetName ->
                SourceSetNodeJson(
                    name = sourceSetName,
                    dependsOn = sourceSetsDependsOnRelation[sourceSetName].orEmpty().toList(),
                    moduleDependency = sourceSetModuleDependencies[sourceSetName].orEmpty().toList(),
                    sourceSetCInteropMetadataDirectory = sourceSetCInteropMetadataDirectory[sourceSetName],
                    binaryLayout = sourceSetBinaryLayout[sourceSetName]?.name,
                    hostSpecific = sourceSetName in hostSpecificSourceSets,
                )
            },
        )
    ).encodeToString()
}

/** Parses `groupId:moduleId`. Extra segments are ignored. */
internal fun parseModuleDependencyIdentifier(moduleDependency: String): ModuleDependencyIdentifier {
    val parts = moduleDependency.split(":")
    check(parts.size >= 2) {
        "Malformed module dependency '$moduleDependency' in project structure metadata, expected '<groupId>:<moduleId>'"
    }
    return ModuleDependencyIdentifier(parts[0], parts[1])
}

internal fun parseKotlinSourceSetMetadataFromJson(string: String): KotlinProjectStructureMetadata {
    val projectStructure = decodeKotlinProjectStructureMetadataJson(string).projectStructure

    val sourceSetNames = mutableSetOf<String>()
    val sourceSetsDependsOnRelation = mutableMapOf<String, Set<String>>()
    val sourceSetModuleDependencies = mutableMapOf<String, Set<ModuleDependencyIdentifier>>()
    val sourceSetCInteropMetadataDirectory = mutableMapOf<String, String>()
    val sourceSetBinaryLayout = mutableMapOf<String, SourceSetMetadataLayout>()
    val hostSpecificSourceSets = mutableSetOf<String>()

    for (sourceSet in projectStructure.sourceSets) {
        val sourceSetName = sourceSet.name
        sourceSetNames.add(sourceSetName)
        sourceSetsDependsOnRelation[sourceSetName] = sourceSet.dependsOn.toSet()
        sourceSetModuleDependencies[sourceSetName] = sourceSet.moduleDependency.toSet()
        sourceSet.sourceSetCInteropMetadataDirectory?.let { cinteropMetadataDirectory ->
            sourceSetCInteropMetadataDirectory[sourceSetName] = cinteropMetadataDirectory
        }
        sourceSet.binaryLayout?.let { binaryLayout ->
            SourceSetMetadataLayout.byName(binaryLayout)?.let { layout -> sourceSetBinaryLayout[sourceSetName] = layout }
        }
        if (sourceSet.hostSpecific) {
            hostSpecificSourceSets.add(sourceSetName)
        }
    }

    return KotlinProjectStructureMetadata(
        sourceSetNamesByVariantName = projectStructure.variants.associate { variant -> variant.name to variant.sourceSet.toSet() },
        sourceSetsDependsOnRelation = sourceSetsDependsOnRelation,
        sourceSetBinaryLayout = sourceSetBinaryLayout,
        sourceSetModuleDependencies = sourceSetModuleDependencies,
        sourceSetCInteropMetadataDirectory = sourceSetCInteropMetadataDirectory,
        hostSpecificSourceSets = hostSpecificSourceSets,
        isPublishedAsRoot = projectStructure.isPublishedAsRoot,
        sourceSetNames = sourceSetNames,
        formatVersion = projectStructure.formatVersion,
    )
}
