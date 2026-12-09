/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.FileCollection
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages.sharedNpmProjectAttributes
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.utils.maybeCreateDependencyScope
import org.jetbrains.kotlin.gradle.utils.maybeCreateResolvable
import org.jetbrains.kotlin.gradle.utils.setInvisibleIfSupported

/**
 * Resolves, in a project with [platform] targets, the shared npm project artifacts that
 * [setupSharedNpmProjectConsumableConfigurations] offers, such as [packageLock] and [directoryLocation].
 *
 * [resolver] resolves the component graph once.
 * Each artifact view then selects one variant by [SharedNpmProjectArtifactAttribute],
 * and carries only the task dependencies of that variant.
 */
internal class SharedNpmProjectArtifactsResolver(
    project: Project,
    platform: KotlinWebPlatformType,
) {
    /** Declares the project that provides the shared npm project. The registry fills it lazily. */
    private val sharedNpmProject: Configuration =
        project.configurations.maybeCreateDependencyScope(platform.sharedNpmProjectConfigurationName) {
            setInvisibleIfSupported()
            description = "The project that installs the '${platform.platformName}' shared npm project. " +
                    "Internal to the Kotlin Gradle plugin, do not use it in build scripts."
            addCollectorProjectFromRegistry(project, this, platform)
        }

    private val resolver: Configuration =
        project.configurations.maybeCreateResolvable(platform.sharedNpmProjectResolverConfigurationName) {
            setInvisibleIfSupported()
            description =
                "Resolves the installed '${platform.platformName}' shared npm project from '${platform.sharedNpmProjectConfigurationName}'. " +
                        "Internal to the Kotlin Gradle plugin, do not use it in build scripts."
            extendsFrom(sharedNpmProject)
            sharedNpmProjectAttributes(project.objects, attributes, platform)
            // Without an artifact view, select the primary variant. Otherwise resolving it directly is ambiguous,
            // for example when a build resolves every resolvable configuration to write dependency locks.
            attributes.attribute(SharedNpmProjectArtifactAttribute.attribute, SharedNpmProjectArtifactAttribute.PACKAGE_LOCK)
        }

    /** See [SharedNpmProjectArtifactAttribute.PACKAGE_LOCK]. */
    val packageLock: FileCollection =
        artifactView(SharedNpmProjectArtifactAttribute.PACKAGE_LOCK)

    /** See [SharedNpmProjectArtifactAttribute.DIRECTORY_LOCATION]. */
    val directoryLocation: FileCollection =
        artifactView(SharedNpmProjectArtifactAttribute.DIRECTORY_LOCATION)

    private fun artifactView(artifact: String): FileCollection =
        resolver.incoming
            .artifactView { view ->
                view.attributes.attribute(SharedNpmProjectArtifactAttribute.attribute, artifact)
            }.files
}
