/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages.sharedNpmProjectAttributes
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.utils.maybeCreateConsumable
import org.jetbrains.kotlin.gradle.utils.setInvisibleIfSupported

/**
 * Create consumable configurations of the project that provides the [platform] shared npm project,
 * see [SharedNpmProjectArtifactsResolver] for the consumer side.
 *
 * Only the primary variant takes part in resolving the component graph.
 * Consumers then pick one variant in an artifact view, by [SharedNpmProjectArtifactAttribute].
 */
internal fun setupSharedNpmProjectConsumableConfigurations(
    platform: KotlinWebPlatformType,
    project: Project,
    npmInstallTask: TaskProvider<KotlinInstallNpmDependenciesTask>,
) {
    /**
     * The primary variant: `package-lock.json`, built by `npm install`.
     * Tasks track it as an input to detect if npm dependencies have changed.
     */
    val elements: Configuration =
        project.configurations.maybeCreateConsumable(platform.sharedNpmProjectElementsConfigurationName) {
            setInvisibleIfSupported()
            description = "The installed '${platform.platformName}' shared npm project. " +
                    "Internal to the Kotlin Gradle plugin, do not use it in build scripts."
            sharedNpmProjectAttributes(project.objects, attributes, platform)
            attributes.attribute(SharedNpmProjectArtifactAttribute.attribute, SharedNpmProjectArtifactAttribute.PACKAGE_LOCK)
            outgoing.artifact(npmInstallTask.flatMap { it.lockFileOutput })
        }

    /** The shared npm project directory, without the task dependency, so other tasks can use locations in it before `npm install` runs. */
    elements.outgoing.variants.create(SharedNpmProjectArtifactAttribute.DIRECTORY_LOCATION) { v ->
        v.attributes.attribute(SharedNpmProjectArtifactAttribute.attribute, SharedNpmProjectArtifactAttribute.DIRECTORY_LOCATION)
        v.artifact(npmInstallTask.flatMap { it.sharedNpmProjectDirectory.locationOnly })
    }
}
