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
    val js: JsNpmDependencyManagementDsl =
        objects.newInstance(JsNpmDependencyManagementDsl::class.java)

    val wasmJs: WasmJsNpmDependencyManagementDsl =
        objects.newInstance(WasmJsNpmDependencyManagementDsl::class.java)

    /**
     * JS npm dependency management options from `KotlinEcosystemPlugin`.
     */
    val jsFromSettings: JsNpmDependencyManagementDsl =
        objects.newInstance(JsNpmDependencyManagementDsl::class.java)

    /**
     * WasmJS npm dependency management options from `KotlinEcosystemPlugin`.
     */
    val wasmJsFromSettings: WasmJsNpmDependencyManagementDsl =
        objects.newInstance(WasmJsNpmDependencyManagementDsl::class.java)

}
