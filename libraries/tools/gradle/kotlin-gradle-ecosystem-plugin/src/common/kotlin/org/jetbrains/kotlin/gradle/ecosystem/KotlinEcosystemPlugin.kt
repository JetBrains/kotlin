/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(
    DelicateKotlinGradlePluginApi::class,
    ExperimentalKotlinGradlePluginApi::class,
    ExperimentalNodeJsToolchainDsl::class,
    ExperimentalNpmDependencyManagementDsl::class,
    InternalKotlinGradlePluginApi::class,
)

package org.jetbrains.kotlin.gradle.ecosystem

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.initialization.Settings
import org.jetbrains.kotlin.gradle.*
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.internal.KotlinSharedNpmProjectExtension
import org.jetbrains.kotlin.gradle.ecosystem.internal.KotlinEcosystemExtensionImpl
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.isKotlinSharedNpmProjectEnabled
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.registerKotlinSharedNpmProjectsRegistry

abstract class KotlinEcosystemPlugin internal constructor() : Plugin<Settings> {

    override fun apply(settings: Settings) {
        val kotlinEcosystemExt = settings.extensions.create(
            KotlinEcosystemExtension::class.java,
            "kotlin",
            KotlinEcosystemExtensionImpl::class.java,
            settings,
        ) as KotlinEcosystemExtensionImpl

        setupKotlinSharedNpmProject(settings, kotlinEcosystemExt)
    }

    private fun setupKotlinSharedNpmProject(
        settings: Settings,
        kotlinEcosystemExt: KotlinEcosystemExtensionImpl,
    ) {
        if (!isKotlinSharedNpmProjectEnabled(settings.providers)) {
            // TODO KT-91658 Replace `isKotlinSharedNpmProjectEnabled` opt-in with the settings DSL's `sharedNpmDependenciesMode`.
            //      Register the registry and apply the plugin if JS or WasmJS is enabled, pass the enabled platforms to the registry,
            //      and have `KotlinSharedNpmProjectPlugin` only collect registered projects for enabled platforms.
            return
        }

        registerKotlinSharedNpmProjectsRegistry(settings.gradle)
        // `settings.gradle.lifecycle.beforeProject {}` is recommended by Gradle,
        // but it doesn't work https://github.com/gradle/gradle/issues/36229.
        // Use `settings.gradle.rootProject {}` instead.
        settings.gradle.rootProject { project ->
            applyKotlinSharedNpmProjectPlugin(project, kotlinEcosystemExt)
        }
    }

    private fun applyKotlinSharedNpmProjectPlugin(
        project: Project,
        kotlinEcosystemExt: KotlinEcosystemExtensionImpl,
    ) {
        project.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
        val sharedNpmProjectExtension = project.extensions.getByType(KotlinSharedNpmProjectExtension::class.java)
        configureNpmDependencyManagementConventions(
            source = kotlinEcosystemExt.js.npmDependencyManagement,
            target = sharedNpmProjectExtension.jsFromSettings,
        )
        configureNpmDependencyManagementConventions(
            source = kotlinEcosystemExt.wasmJs.npmDependencyManagement,
            target = sharedNpmProjectExtension.wasmJsFromSettings,
        )
    }

    private fun configureNpmDependencyManagementConventions(
        source: NpmDependencyManagementDsl,
        target: NpmDependencyManagementDsl,
    ) {
        target.ignoreScripts.set(source.ignoreScripts)
        target.nodeJsVersionForDependencyResolution.set(source.nodeJsVersionForDependencyResolution)
        target.sharedNpmDependenciesMode.set(source.sharedNpmDependenciesMode)
        target.overrides.versions.set(source.overrides.versions)
        target.lockFile.directory.set(source.lockFile.directory)
        target.lockFile.mismatchReport.set(source.lockFile.mismatchReport)
        target.lockFile.reportNewLockFile.set(source.lockFile.reportNewLockFile)
        target.lockFile.autoReplace.set(source.lockFile.autoReplace)
    }
}
