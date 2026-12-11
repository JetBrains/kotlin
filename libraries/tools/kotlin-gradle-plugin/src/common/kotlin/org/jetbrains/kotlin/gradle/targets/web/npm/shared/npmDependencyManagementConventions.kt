/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm.shared

import org.gradle.api.file.Directory
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.JsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmLockFileMismatchReport
import org.jetbrains.kotlin.gradle.dsl.npm.SharedNpmDependenciesMode
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask
import org.jetbrains.kotlin.internal.KgpBuildConstants

/**
 * Sets the default values of [npmDependencyManagement].
 *
 * This is the only definition of the defaults.
 * The `org.jetbrains.kotlin.ecosystem` settings plugin calls it for the `npmDependencyManagement` blocks of the settings DSL.
 *
 * The lock file locations are the same as the ones of the legacy NodeJsRootPlugin and WasmNodeJsRootPlugin,
 * so the lock files users have committed keep working.
 *
 * @param rootDirectory the directory that contains the default lock file directories.
 */
@InternalKotlinGradlePluginApi
@OptIn(
    ExperimentalNpmDependencyManagementDsl::class,
    ExperimentalNodeJsToolchainDsl::class,
)
fun setNpmDependencyManagementConventions(
    npmDependencyManagement: NpmDependencyManagementDsl,
    rootDirectory: Directory,
    providers: ProviderFactory,
) {
    npmDependencyManagement.ignoreScripts.convention(true)
    npmDependencyManagement.sharedNpmDependenciesMode.convention(SharedNpmDependenciesMode.SHARED_IN_ROOT_PROJECT)
    npmDependencyManagement.nodeJsVersionForDependencyResolution.convention(
        providers.gradleProperty(PropertiesProvider.PropertyNames.KOTLIN_NODEJS_DEFAULT_VERSION)
            .orElse(KgpBuildConstants.DEFAULT_NODE_JS_VERSION)
            .map(::NodeJsVersion)
    )
    npmDependencyManagement.lockFile.directory.convention(
        when (npmDependencyManagement) {
            is JsNpmDependencyManagementDsl -> rootDirectory.dir(LockCopyTask.KOTLIN_JS_STORE)
            is WasmJsNpmDependencyManagementDsl -> rootDirectory.dir("${LockCopyTask.KOTLIN_JS_STORE}/wasm")
            else -> error("Unexpected ${npmDependencyManagement::class} instance")
        }
    )
    npmDependencyManagement.lockFile.mismatchReport.convention(NpmLockFileMismatchReport.FAIL)
    npmDependencyManagement.lockFile.reportNewLockFile.convention(false)
    npmDependencyManagement.lockFile.autoReplace.convention(false)
}
