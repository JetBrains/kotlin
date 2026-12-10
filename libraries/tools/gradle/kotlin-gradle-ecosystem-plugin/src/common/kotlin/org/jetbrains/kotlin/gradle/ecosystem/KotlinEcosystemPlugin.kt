/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(
    InternalKotlinGradlePluginApi::class,
    ExperimentalNpmDependencyManagementDsl::class,
)

package org.jetbrains.kotlin.gradle.ecosystem

import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.JsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.ecosystem.internal.KotlinEcosystemExtensionImpl
import org.jetbrains.kotlin.gradle.targets.web.npm.applyKotlinSharedNpmProjectPlugin
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.isKotlinSharedNpmProjectEnabled
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.registerKotlinSharedNpmProjectsRegistry
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.setNpmDependencyManagementConventions

abstract class KotlinEcosystemPlugin internal constructor() : Plugin<Settings> {

    override fun apply(settings: Settings) {
        val kotlin = settings.extensions.create(
            KotlinEcosystemExtension::class.java,
            "kotlin",
            KotlinEcosystemExtensionImpl::class.java,
            settings,
        ) as KotlinEcosystemExtensionImpl

        setNpmDependencyManagementConventions(kotlin.js.npmDependencyManagement, settings.layout.settingsDirectory, settings.providers)
        setNpmDependencyManagementConventions(kotlin.wasmJs.npmDependencyManagement, settings.layout.settingsDirectory, settings.providers)

        setupKotlinSharedNpmProject(settings, kotlin.js.npmDependencyManagement, kotlin.wasmJs.npmDependencyManagement)
    }

    private fun setupKotlinSharedNpmProject(
        settings: Settings,
        js: JsNpmDependencyManagementDsl,
        wasmJs: WasmJsNpmDependencyManagementDsl,
    ) {
        if (!isKotlinSharedNpmProjectEnabled(settings.providers)) {
            // TODO KT-91658 Replace `isKotlinSharedNpmProjectEnabled` opt-in with the settings DSL's `sharedNpmDependenciesMode`.
            //      Register the registry and apply the plugin if JS or WasmJS is enabled, pass the enabled platforms to the registry,
            //      and have `KotlinSharedNpmProjectPlugin` only collect registered projects for enabled platforms.
            return
        }

        registerKotlinSharedNpmProjectsRegistry(settings.gradle)
        // This approach is recommended by Gradle, but it's blocked by https://github.com/gradle/gradle/issues/36229
        //settings.gradle.lifecycle.beforeProject { project ->
        //    if (project.isRootProject()) {
        //        applyKotlinSharedNpmProjectPlugin(project, js, wasmJs)
        //    }
        //}
        settings.gradle.rootProject { project ->
            applyKotlinSharedNpmProjectPlugin(project, js, wasmJs)
        }
    }
}
