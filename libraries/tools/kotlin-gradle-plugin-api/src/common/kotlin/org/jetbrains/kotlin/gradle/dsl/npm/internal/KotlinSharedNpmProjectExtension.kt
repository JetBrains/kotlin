/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl.npm.internal

import org.gradle.api.file.Directory
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.DelicateKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.JsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmLockFileMismatchReport
import org.jetbrains.kotlin.gradle.dsl.npm.SharedNpmDependenciesMode
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import javax.inject.Inject

/**
 * Internal extension for `KotlinSharedNpmProjectPlugin` options.
 *
 * Users should not use this class directly.
 * All options are configurable from `KotlinEcosystemPlugin` settings extension.
 */
@InternalKotlinGradlePluginApi
@OptIn(ExperimentalNpmDependencyManagementDsl::class)
// TODO rename to KotlinSharedNpmProjectOptions or something. It's not really a project extension.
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

}
