/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNpmDependencyManagementDsl::class, ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.gradle.targets.js.npm.internal

import org.gradle.api.file.Directory
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmLockFileMismatchReport
import org.jetbrains.kotlin.gradle.dsl.npm.SharedNpmDependenciesMode
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames
import org.jetbrains.kotlin.internal.KgpBuildConstants
import kotlin.reflect.KClass

@InternalKotlinGradlePluginApi
fun <T : NpmDependencyManagementDsl> createNpmDependencyManagementDsl(
    type: KClass<T>,
    objects: ObjectFactory,
    providers: ProviderFactory,
    defaultLockFileDirectory: Directory,
): T {
    val npmDepMgmt: T = objects.newInstance(type.java)
    npmDepMgmt.ignoreScripts.convention(true)
    npmDepMgmt.sharedNpmDependenciesMode.convention(SharedNpmDependenciesMode.SHARED_IN_ROOT_PROJECT)
    npmDepMgmt.nodeJsVersionForDependencyResolution.convention(
        // KT-91833
        providers.gradleProperty(PropertyNames.KOTLIN_NODEJS_DEFAULT_VERSION)
            .orElse(KgpBuildConstants.DEFAULT_NODE_JS_VERSION)
            .map(::NodeJsVersion)
    )
    npmDepMgmt.overrides.versions.convention(emptyMap())
    npmDepMgmt.lockFile.directory.convention(defaultLockFileDirectory)
    npmDepMgmt.lockFile.mismatchReport.convention(NpmLockFileMismatchReport.FAIL)
    npmDepMgmt.lockFile.reportNewLockFile.convention(false)
    npmDepMgmt.lockFile.autoReplace.convention(false)
    return npmDepMgmt
}
