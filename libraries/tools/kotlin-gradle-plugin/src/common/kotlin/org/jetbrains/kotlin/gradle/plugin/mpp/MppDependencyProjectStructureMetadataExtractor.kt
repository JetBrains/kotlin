/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.mpp

import java.io.File

sealed class MppDependencyProjectStructureMetadataExtractor {
    abstract fun getProjectStructureMetadata(): KotlinProjectStructureMetadata?

    companion object Factory
}

internal abstract class AbstractProjectMppDependencyProjectStructureMetadataExtractor(
    val projectPath: String?,
) : MppDependencyProjectStructureMetadataExtractor()

@Deprecated(
    message = "This class is not compatible with Gradle Isolated Projects. Scheduled for removal in Kotlin 2.3.",
    replaceWith = ReplaceWith("ProjectMppDependencyProjectStructureMetadataExtractor"),
    level = DeprecationLevel.ERROR,
)
internal class ProjectMppDependencyProjectStructureMetadataExtractorDeprecated(
    projectPath: String,
    private val projectStructureMetadataProvider: () -> KotlinProjectStructureMetadata?,
) : AbstractProjectMppDependencyProjectStructureMetadataExtractor(projectPath) {

    override fun getProjectStructureMetadata(): KotlinProjectStructureMetadata? = projectStructureMetadataProvider()
}

internal class ProjectStructureMetadataFileExtractor(
    private val projectStructureMetadataFile: File,
) : AbstractProjectMppDependencyProjectStructureMetadataExtractor(null) {

    override fun getProjectStructureMetadata(): KotlinProjectStructureMetadata {
        return parseKotlinSourceSetMetadataFromJson(projectStructureMetadataFile.readText())
    }
}
