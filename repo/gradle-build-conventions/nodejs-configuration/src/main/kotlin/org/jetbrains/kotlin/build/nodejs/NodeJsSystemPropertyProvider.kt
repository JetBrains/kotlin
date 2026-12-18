/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.build.nodejs

import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.newInstance
import org.gradle.process.CommandLineArgumentProvider
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.BuildPlatform
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService

/**
 * Contributes a system property with the path to the Node.js executable provisioned by a [NodeJsToolchainService].
 *
 * The requested and provisioned Node.js version and platform are tracked as inputs, while the machine-specific
 * installation path is not. The toolchain is resolved when the test inputs are fingerprinted or the test JVM
 * command line is assembled, rather than while storing the configuration cache.
 */
abstract class NodeJsSystemPropertyProvider : CommandLineArgumentProvider {

    /**
     * The name of the contributed system property, for example `javascript.engine.path.NodeJs`.
     */
    @get:Input
    abstract val property: Property<String>

    /**
     * The requested Node.js version and platform.
     */
    @get:Nested
    abstract val nodeJsRequest: Property<NodeJsRequest>

    @get:Internal
    abstract val nodeJsToolchainService: Property<NodeJsToolchainService<*>>

    // A nested executable provider is realized while storing the configuration cache, which can observe
    // the installation before it is provisioned. This input is evaluated when task inputs are fingerprinted.
    @get:Input
    val resolvedNodeJs: List<String>
        get() {
            val installation = nodeJsToolchainService.get().request(nodeJsRequest.get()).get()
            val platform = installation.platform.get()
            return listOf(installation.version.get().version, platform.os, platform.arch)
        }

    override fun asArguments(): Iterable<String> {
        val executable = nodeJsToolchainService.get().request(nodeJsRequest.get()).get().executable.orNull
            ?: error("Node.js executable should be provisioned by the toolchain service")
        return listOf("-D${property.get()}=$executable")
    }
}

/**
 * Makes the test JVM receive the [property] system property with the path to the Node.js executable that
 * [nodeJsToolchainService] provisions for [version] on the platform of the machine running the build.
 *
 * The service is also associated with the test via `usesService`. The executable is resolved lazily: the test is
 * fingerprinted by the requested and provisioned Node.js version and platform, not by the installation path
 * (see [NodeJsSystemPropertyProvider]).
 */
fun Test.addNodeJsSystemProperty(
    nodeJsToolchainService: Provider<NodeJsToolchainService<*>>,
    version: String,
    property: String,
) {
    usesService(nodeJsToolchainService)

    val nodeJsRequest = project.objects.newInstance(NodeJsRequest::class.java)
    nodeJsRequest.version(version)
    nodeJsRequest.platform.set(currentBuildPlatform())

    val systemPropertyProvider = project.objects.newInstance<NodeJsSystemPropertyProvider>()
    systemPropertyProvider.nodeJsRequest.set(nodeJsRequest)
    systemPropertyProvider.nodeJsToolchainService.set(nodeJsToolchainService)
    systemPropertyProvider.property.set(property)
    jvmArgumentProviders.add(systemPropertyProvider)
}

/**
 * The platform of the machine running the build, in the Node.js distribution naming,
 * mirroring how the Kotlin Gradle Plugin maps `os.name` and `os.arch`.
 */
private fun currentBuildPlatform(): BuildPlatform {
    val osName = System.getProperty("os.name").lowercase()
    val osArch = System.getProperty("os.arch").lowercase()

    val os = when {
        osName.contains("windows") -> "win"
        osName.contains("mac") -> "darwin"
        else -> "linux"
    }

    val arch = if (os == "win") {
        when {
            osArch.startsWith("aarch") || osArch.startsWith("arm") -> "arm64"
            osArch.contains("64") -> "x64"
            else -> "x86"
        }
    } else {
        when {
            osArch == "aarch64" || osArch == "arm64" -> "arm64"
            osArch == "arm" || osArch == "aarch32" -> "armv7l"
            osArch == "ppc64le" -> "ppc64le"
            osArch == "s390x" -> "s390x"
            osArch.contains("64") -> "x64"
            else -> "x86"
        }
    }

    return BuildPlatform(os, arch)
}
