/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm

import org.gradle.api.Task
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.targets.js.nodejs.PackageManagerEnvironment
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.NodeJsInstallation
import org.jetbrains.kotlin.gradle.targets.web.npm.ObsoleteNpmDependencyModel

@ObsoleteNpmDependencyModel
internal interface NodeJsEnvironmentTask : Task {
    @get:Internal
    @InternalKotlinGradlePluginApi
    val nodeJsEnvironment: Property<NodeJsEnvironment>

    @get:Internal
    @InternalKotlinGradlePluginApi
    val packageManagerEnv: Property<PackageManagerEnvironment>

    /**
     * The Node.js to run the package manager with.
     */
    @get:Nested
    @InternalKotlinGradlePluginApi
    val nodeJsInstallation: Property<NodeJsInstallation>
}
