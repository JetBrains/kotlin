/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.ecosystem.targets

import org.gradle.api.Action
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinWebMaxParallelWorkersSettings
import org.jetbrains.kotlin.gradle.ecosystem.KotlinEcosystemExtension
import org.jetbrains.kotlin.gradle.ecosystem.npm.JsNpmDependencyManagementDsl
import javax.inject.Inject

/**
 * `js { ... }` block of [KotlinEcosystemExtension].
 *
 * Configures build-wide settings of the Kotlin/JS targets.
 *
 * @since 2.5.20
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class)
abstract class KotlinJsSettingsDsl @Inject internal constructor(
    maxParallelWorkers: KotlinWebMaxParallelWorkersSettings,
    objects: ObjectFactory,
) : KotlinWebMaxParallelWorkersSettings {

    /**
     * Configures how the npm dependencies of the Kotlin/JS targets of the build are installed.
     *
     * @see JsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    val npmDependencyManagement: JsNpmDependencyManagementDsl =
        objects.newInstance(JsNpmDependencyManagementDsl::class.java)

    /**
     * Configures how the npm dependencies of the Kotlin/JS targets of the build are installed.
     *
     * @see JsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    fun npmDependencyManagement(configure: JsNpmDependencyManagementDsl.() -> Unit) {
        npmDependencyManagement.configure()
    }

    /**
     * [Action] based version of [npmDependencyManagement] above.
     *
     * @see JsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    fun npmDependencyManagement(configure: Action<JsNpmDependencyManagementDsl>) {
        npmDependencyManagement {
            configure.execute(this)
        }
    }

    /**
     * Max Kotlin/JS compile tasks that run at once across the build. No limit when unset.
     * Defaults to the `kotlin.js.compileMaxWorkers` Gradle property.
     *
     * @since 2.5.20
     */
    @ExperimentalKotlinGradlePluginApi
    final override val compileMaxWorkers: Property<Int> = maxParallelWorkers.compileMaxWorkers

    /**
     * Max Kotlin/JS link tasks that run at once across the build. No limit when unset.
     * Defaults to the `kotlin.js.linkMaxWorkers` Gradle property.
     *
     * @since 2.5.20
     */
    @ExperimentalKotlinGradlePluginApi
    final override val linkMaxWorkers: Property<Int> = maxParallelWorkers.linkMaxWorkers
}
