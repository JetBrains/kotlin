/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.build.nodejs

import addLazyStringSystemProperty
import kotlinBuildProperties
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.extra
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.DisabledNodeJsToolchainService
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.targets.web.nodejs.BaseNodeJsEnvSpec

abstract class NodeJsExtension(
    private val project: Project,
    private val nodeJsEnvSpec: BaseNodeJsEnvSpec,
    private val nodejsPropertyName: String,
    nodejsVersionName: String,
) {
    val nodeJsVersion: Provider<String> = project.kotlinBuildProperties.versionsProperty(nodejsVersionName)

    val nodeJsExecutablePath: Provider<String> = nodeJsEnvSpec.executable.also {
        project.extra[nodejsPropertyName] = it
    }

    fun Test.setupNodeJs(version: String) {
        with(nodeJsEnvSpec) {
            dependsOn(project.nodeJsSetupTaskProvider)
        }

        nodeJsEnvSpec.version.set(version)

        val nodeJsToolchainService = project.findRegisteredNodeJsToolchainService()
            ?.takeIf { it.orNull !is DisabledNodeJsToolchainService }

        if (nodeJsToolchainService != null) {
            // Use the provisioned executable, tracking the requested version and platform rather than its path.
            addNodeJsSystemProperty(nodeJsToolchainService, version, nodejsPropertyName)
        } else {
            // The legacy setup task provisions Node.js, so its executable path remains the test input.
            addLazyStringSystemProperty(nodeJsExecutablePath, nodejsPropertyName)
        }
    }
}

/**
 * Looks up the settings-registered KGP service by its classloader-specific name, then by class-name prefix.
 */
@Suppress("UNCHECKED_CAST")
private fun Project.findRegisteredNodeJsToolchainService(): Provider<NodeJsToolchainService<*>>? {
    val registrations = gradle.sharedServices.registrations
    val serviceClassName = NodeJsToolchainService::class.java.name
    val registration = registrations.findByName(
        "${serviceClassName}_${NodeJsToolchainService::class.java.classLoader.hashCode()}"
    ) ?: registrations.firstOrNull { it.name.startsWith(serviceClassName) }

    return registration?.service as? Provider<NodeJsToolchainService<*>>
}
