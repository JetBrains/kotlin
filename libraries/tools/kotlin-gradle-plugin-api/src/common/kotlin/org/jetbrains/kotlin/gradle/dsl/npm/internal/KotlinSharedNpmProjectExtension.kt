/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl.npm.internal

import org.gradle.api.model.ObjectFactory
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.JsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import javax.inject.Inject

/**
 * Internal extension for `KotlinSharedNpmProjectPlugin` options.
 *
 * Users should not use this class directly.
 * All options are configurable from `KotlinEcosystemPlugin` settings extension.
 */
@InternalKotlinGradlePluginApi
@OptIn(ExperimentalNpmDependencyManagementDsl::class)
abstract class KotlinSharedNpmProjectExtension
@Inject
internal constructor(
    objects: ObjectFactory,
) {
    /**
     * The JS npm dependency management options that the shared npm project uses.
     */
    val js: JsNpmDependencyManagementDsl =
        objects.newInstance(JsNpmDependencyManagementDsl::class.java)

    /**
     * The WasmJS npm dependency management options that the shared npm project uses.
     */
    val wasmJs: WasmJsNpmDependencyManagementDsl =
        objects.newInstance(WasmJsNpmDependencyManagementDsl::class.java)

    /**
     * The options set in the `KotlinEcosystemPlugin` settings DSL.
     *
     * They are the conventions of [js] and [wasmJs], with the defaults as fallback.
     * `KotlinEcosystemPlugin` can't set them on [js] and [wasmJs] directly,
     * because `Property.set` with a provider that has no value would discard the default convention.
     */
    val settingsInput: SettingsInput =
        objects.newInstance(SettingsInput::class.java)

    /**
     * The npm dependency management options set in the `KotlinEcosystemPlugin` settings DSL.
     */
    @InternalKotlinGradlePluginApi
    abstract class SettingsInput
    @Inject
    internal constructor(
        objects: ObjectFactory,
    ) {
        val js: JsNpmDependencyManagementDsl =
            objects.newInstance(JsNpmDependencyManagementDsl::class.java)

        val wasmJs: WasmJsNpmDependencyManagementDsl =
            objects.newInstance(WasmJsNpmDependencyManagementDsl::class.java)
    }
}
