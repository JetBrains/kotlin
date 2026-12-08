/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.arguments

import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionContainer
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import javax.inject.Inject

class GradleKotlinCompilerArgumentsPlugin @Inject constructor(
    private val providerFactory: ProviderFactory
) : KotlinBasePlugin {
    override val pluginVersion = "test"

    override fun apply(project: Project) {
        val properties = KotlinTaskProperties(providerFactory)
        project.configureKotlinVersions(properties)
    }

    private fun Project.configureKotlinVersions(properties: KotlinTaskProperties) {
        plugins.withType(KotlinBasePlugin::class.java).configureEach {
            configureExtension(properties)
            if (properties.kotlinOverrideUserValues.get()) {
                forceConfigureTask(properties)
            } else {
                configureTask(properties)
            }
        }
    }

    private fun Project.configureExtension(properties: KotlinTaskProperties) {
        extensions.projectCompilerOptions()?.let {
            configureKotlinOptions(
                properties,
                it,
                ignoreExtensionValue = true
            )
        }
    }

    private fun Project.configureTask(properties: KotlinTaskProperties) {
        tasks.withType(KotlinCompilationTask::class.java).configureEach {
            configureKotlinOptions(properties, it.compilerOptions)
        }
    }

    private fun Project.forceConfigureTask(properties: KotlinTaskProperties) {
        // Wrapping into afterEvaluate to reduce the number of exceptions trying to modify value from the user-script
        afterEvaluate {
            tasks.withType(KotlinCompilationTask::class.java).configureEach {
                configureKotlinOptions(properties, it.compilerOptions, true)
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun ExtensionContainer.projectCompilerOptions(): KotlinCommonCompilerOptions? {
        val kotlinExtension = findByName("kotlin") ?: return null // Return on this plugin apply

        return when (kotlinExtension) {
            is KotlinJvmProjectExtension -> kotlinExtension.compilerOptions
            is KotlinAndroidProjectExtension -> kotlinExtension.compilerOptions
            is KotlinMultiplatformExtension -> kotlinExtension.compilerOptions
            else -> null // org.jetbrains.kotlin.js add "kotlin" as convention
        }
    }

    @Suppress("DEPRECATION") // TODO KT-92551 Read the property directly once it has the BTA type
    private fun Project.projectLevelLanguageVersion(): Provider<KotlinVersion> {
        return extensions.projectCompilerOptions()?.languageVersion?.map { it.toBtaKotlinVersion() } ?: providers.provider { null }
    }

    @Suppress("DEPRECATION") // TODO KT-92551 Read the property directly once it has the BTA type
    private fun Project.projectLevelApiVersion(): Provider<KotlinVersion> {
        return extensions.projectCompilerOptions()?.apiVersion?.map { it.toBtaKotlinVersion() } ?: providers.provider { null }
    }

    private fun Project.configureKotlinOptions(
        properties: KotlinTaskProperties,
        taskOptions: KotlinCommonCompilerOptions,
        shouldSetValue: Boolean = false,
        ignoreExtensionValue: Boolean = false,
    ) {
        val languageVersion = properties.kotlinLanguageVersion.run {
            if (!ignoreExtensionValue) orElse(projectLevelLanguageVersion()) else this
        }
        val apiVersion = properties.kotlinApiVersion.run {
            if (!ignoreExtensionValue) orElse(projectLevelApiVersion()) else this
        }
        if (shouldSetValue) {
            taskOptions.languageVersion.set(languageVersion)
            taskOptions.apiVersion.set(apiVersion)
        } else {
            taskOptions.languageVersion.convention(languageVersion)
            taskOptions.apiVersion.convention(apiVersion)
        }
    }
}
