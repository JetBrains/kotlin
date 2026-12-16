/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.ecosystem.targets

import org.gradle.api.Action
import org.gradle.api.file.BuildLayout
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.ecosystem.KotlinEcosystemExtension
import org.jetbrains.kotlin.gradle.targets.js.npm.internal.createNpmDependencyManagementDsl
import javax.inject.Inject

/**
 * `wasmJs { ... }` block of [KotlinEcosystemExtension].
 *
 * Configures build-wide settings of the Kotlin/Wasm JS targets.
 *
 * @since 2.5.20
 */
abstract class KotlinWasmJsSettingsDsl @Inject internal constructor(
    objects: ObjectFactory,
    providers: ProviderFactory,
    layout: BuildLayout,
) {

    /**
     * Configures how the npm dependencies of the Kotlin/Wasm JS targets of the build are installed.
     *
     * @see WasmJsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    val npmDependencyManagement: WasmJsNpmDependencyManagementDsl =
        @OptIn(InternalKotlinGradlePluginApi::class)
        createNpmDependencyManagementDsl(
            WasmJsNpmDependencyManagementDsl::class,
            objects,
            providers,
            layout.settingsDirectory.dir("kotlin-js-store/wasm")
        )

    /**
     * Configures how the npm dependencies of the Kotlin/Wasm JS targets of the build are installed.
     *
     * @see WasmJsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    fun npmDependencyManagement(configure: WasmJsNpmDependencyManagementDsl.() -> Unit) {
        npmDependencyManagement.configure()
    }

    /**
     * [Action] based version of [npmDependencyManagement] above.
     *
     * @see WasmJsNpmDependencyManagementDsl
     * @since 2.5.20
     */
    @ExperimentalNpmDependencyManagementDsl
    fun npmDependencyManagement(configure: Action<WasmJsNpmDependencyManagementDsl>) {
        npmDependencyManagement {
            configure.execute(this)
        }
    }
}
