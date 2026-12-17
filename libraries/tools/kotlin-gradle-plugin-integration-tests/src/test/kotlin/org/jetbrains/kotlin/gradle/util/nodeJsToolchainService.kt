/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.util

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.nodeJsServiceName

/**
 * The [NodeJsToolchainService] registered by the Kotlin Gradle Plugin.
 *
 * Only `findByName` is allowed on the registrations with Isolated Projects.
 */
@OptIn(ExperimentalNodeJsToolchainDsl::class)
@Suppress("UNCHECKED_CAST")
internal fun Project.registeredNodeJsToolchainService(): Provider<NodeJsToolchainService<*>> = gradle.sharedServices.registrations
    .findByName(nodeJsServiceName)
    ?.service as? Provider<NodeJsToolchainService<*>>
    ?: error("The Node.js toolchain service is not registered")
