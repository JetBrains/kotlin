/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.utils.currentBuildId
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitId
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.importmodels.proto.projectModel
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.invariantSeparatorsPathString

internal fun Project.projectImportModel(): ProjectModel = projectModel {
    id = KotlinImportModelIds.PROJECT_INFORMATION
    // Ordered for byte stability; the contract does not require it
    compilationUnitIds += importModelUnits().map { it.id }
}

/**
 * One servable compilation: its import model unit id and the compilation it names.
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
    val target = kotlinJvmExtension.target
    // The plain JVM target's name is empty, so the id scheme carries "jvm" as its target key
    val targetKey = target.targetName.ifEmpty { "jvm" }
    val buildPath = currentBuildId().buildPath
    return target.compilations.toList()
        .map { compilation ->
            ImportModelUnit(
                id = compilationUnitId {
                    value = compilationUnitIdValue(buildPath, path, targetKey, compilation.name)
                },
                compilation = compilation,
            )
        }
        .sortedBy { it.id.value }
}

/** Resolves the unit a request names, null when this project serves no such unit. */
internal fun Project.resolveImportModelUnit(unitId: CompilationUnitId): ImportModelUnit? =
    importModelUnits().singleOrNull { it.id.value == unitId.value }

/**
 * The stable opaque key of a compilation unit: <build-path>|<project-path>|<target-key>|<compilation-name>,
 * with `%` and `|` percent-escaped per component.
 * Consumers match unit ids across builds, so the layout and the escaping must not change.
 */
internal fun compilationUnitIdValue(
    buildPath: String,
    projectPath: String,
    targetKey: String,
    compilationName: String,
): String = listOf(buildPath, projectPath, targetKey, compilationName)
    .joinToString("|") { it.replace("%", "%25").replace("|", "%7C") }

/** The path as the models carry it: relative to the project and slash-separated. */
internal fun Project.importModelRelativePath(path: Path): String =
    Paths.get(relativePath(path.toFile())).invariantSeparatorsPathString
