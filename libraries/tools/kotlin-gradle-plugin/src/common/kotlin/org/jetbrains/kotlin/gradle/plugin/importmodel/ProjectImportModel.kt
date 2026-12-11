/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinExtensionOrNull
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.utils.currentBuildId
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitId
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.importmodels.proto.projectModel
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo

internal fun Project.projectImportModel(): ProjectModel = projectModel {
    id = KotlinImportModelIds.PROJECT_INFORMATION
    // Ordered for byte stability; the contract does not require it
    compilationUnitIds += importModelUnits().map { it.id }
}

/**
 * One servable compilation: its unit id and the compilation it names.
 */
internal class ImportModelUnit(
    val id: CompilationUnitId,
    val compilation: KotlinCompilation<*>,
)

/**
 * The compilations this project serves as units, ordered by id, the same order
 * [projectImportModel] lists, so the enumeration and the project model agree on the unit set.
 */
internal fun Project.importModelUnits(): List<ImportModelUnit> {
    // Only the Kotlin JVM plugin's own extension serves units; per-target models are the later tickets'
    val target = (kotlinExtensionOrNull as? KotlinJvmProjectExtension)?.target ?: return emptyList()
    val buildPath = currentBuildId().buildPath
    return target.compilations.toList()
        .map { compilation ->
            ImportModelUnit(
                id = compilationUnitId {
                    value = compilationUnitIdValue(buildPath, path, target.toImportModelTarget().key, compilation.name)
                },
                compilation = compilation,
            )
        }
        .sortedBy { it.id.value }
}

// The import model's view of one target: the id scheme's key and the wire platform,
// the one place later platforms extend
internal data class ImportModelTargetView(
    val key: String,
    val platform: CompilationUnitModel.Platform,
)

internal fun KotlinTarget.toImportModelTarget(): ImportModelTargetView = when (platformType) {
    // The plain JVM target's name is empty, so the id scheme carries "jvm" as its key
    KotlinPlatformType.jvm -> ImportModelTargetView(
        key = targetName.ifEmpty { "jvm" },
        platform = CompilationUnitModel.Platform.PLATFORM_JVM,
    )
    else -> ImportModelTargetView(key = targetName, platform = CompilationUnitModel.Platform.PLATFORM_UNSPECIFIED)
}

/**
 * Resolves the unit a request names, null when this project serves no such unit.
 * A request naming one of several equally named units fails the resolution: ids are unique
 * by construction, so a duplicate is a broken invariant better surfaced than mis-served.
 */
internal fun Project.resolveImportModelUnit(unitId: CompilationUnitId): ImportModelUnit? {
    val matching = importModelUnits().filter { it.id.value == unitId.value }
    check(matching.size <= 1) { "Compilation unit id '${unitId.value}' matches ${matching.size} units" }
    return matching.singleOrNull()
}

/**
 * The stable opaque key of a compilation unit: <project-path>|<target-key>|<compilation-name>,
 * the build path prepended for included builds, with `%` and `|` percent-escaped per component.
 * Consumers match unit ids across builds, so the layout and the escaping must not change.
 */
internal fun compilationUnitIdValue(
    buildPath: String,
    projectPath: String,
    targetKey: String,
    compilationName: String,
): String = listOfNotNull(buildPath.takeIf { it != ":" }, projectPath, targetKey, compilationName)
    .joinToString("|") { it.replace("%", "%25").replace("|", "%7C") }

/** The path as the models carry it: relative to the project and slash-separated. */
internal fun Project.importModelRelativePath(path: Path): String =
    path.relativeTo(projectDir.toPath()).invariantSeparatorsPathString
