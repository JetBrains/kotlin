/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.targets.js.nodejs.PackageManagerEnvironment
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.UsesNodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.web.npm.ObsoleteNpmDependencyModel

@ObsoleteNpmDependencyModel
@OptIn(ExperimentalNodeJsToolchainDsl::class)
internal interface NodeJsEnvironmentTask : UsesNodeJsToolchainService {
    @get:Internal
    @InternalKotlinGradlePluginApi
    val nodeJsEnvironment: Property<NodeJsEnvironment>

    @get:Internal
    @InternalKotlinGradlePluginApi
    val packageManagerEnv: Property<PackageManagerEnvironment>

    /**
     * The Node.js requested from the toolchain service to run the package manager with.
     */
    @get:Nested
    @InternalKotlinGradlePluginApi
    val nodeJsRequest: Property<NodeJsRequest>
}
