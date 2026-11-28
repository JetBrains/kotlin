/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.buildtoolsapi

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Property
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.kotlinExtensionOrNull
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion

/**
 * KT-91738 prototype: picks the Build Tools API / compiler version before `kotlin("jvm")` is applied,
 * instead of through the version-specific `kotlin { compilerVersion.set(...) }` DSL.
 */
@ExperimentalKotlinGradlePluginApi
interface BuildToolsApiVersionExtension {
    val version: Property<String>
}

internal const val BUILD_TOOLS_API_VERSION_EXTENSION_NAME = "buildToolsApiVersion"
private const val KOTLIN_JVM_PLUGIN_ID = "org.jetbrains.kotlin.jvm"

/**
 * Applied before `kotlin("jvm")`, this plugin lets a build pick the compiler version through its own
 * [BuildToolsApiVersionExtension] rather than the `kotlin { compilerVersion.set(...) }` DSL, which only
 * exists once KGP itself is applied and is tied to KGP's own compiler-options DSL version.
 *
 * Once KGP applies, picking up this plugin:
 * - forwards the chosen version into `kotlin.compilerVersion`, so existing BTA plumbing is reused as-is;
 * - pins the per-compilation `kotlinCompilerPluginClasspath*` configurations (e.g. `kotlinCompilerPluginClasspathMain`)
 *   to the same version, removing the manual `resolutionStrategy` workaround that KT-81629 currently requires
 *   (see that issue's build-script snippet). The bare `kotlinCompilerPluginClasspath` configuration is only
 *   extended from by those, and is never resolved directly, so pinning it alone would be a no-op.
 *
 * Projects that do not apply this plugin see no behavior change: `kotlin.compilerVersion` keeps its
 * current default and DSL.
 */
@ExperimentalKotlinGradlePluginApi
@ExperimentalBuildToolsApi
class BuildToolsApiVersionSelectorPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create(BUILD_TOOLS_API_VERSION_EXTENSION_NAME, BuildToolsApiVersionExtension::class.java)
        extension.version.convention(project.provider { project.getKotlinPluginVersion() })

        project.plugins.withId(KOTLIN_JVM_PLUGIN_ID) {
            val kotlinExtension = project.kotlinExtensionOrNull ?: return@withId
            kotlinExtension.compilerVersion.set(extension.version)

            project.configurations.matching { configuration ->
                configuration.name.startsWith(PLUGIN_CLASSPATH_CONFIGURATION_NAME) &&
                    configuration.name != PLUGIN_CLASSPATH_CONFIGURATION_NAME
            }.configureEach { configuration ->
                configuration.resolutionStrategy.eachDependency { details ->
                    if (details.requested.group == KOTLIN_MODULE_GROUP) {
                        details.useVersion(extension.version.get())
                    }
                }
            }
        }
    }
}
