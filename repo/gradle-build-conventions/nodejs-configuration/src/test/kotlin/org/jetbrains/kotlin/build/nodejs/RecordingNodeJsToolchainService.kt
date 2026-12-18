/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.build.nodejs

import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.BuildPlatform
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsExecutable
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsToolchainService
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import java.io.File
import javax.inject.Inject

@OptIn(ExperimentalNodeJsToolchainDsl::class)
abstract class RecordingNodeJsToolchainService @Inject constructor(
    private val objects: ObjectFactory,
    private val providers: ProviderFactory,
) : NodeJsToolchainService<RecordingNodeJsToolchainService.Parameters> {

    interface Parameters : NodeJsToolchainService.Parameters {
        val markerPath: Property<String>
        val missingExecutable: Property<Boolean>
    }

    override fun request(nodeJsRequest: NodeJsRequest): Provider<NodeJsExecutable> = providers.provider {
        val version = nodeJsRequest.version.get().version
        val platform = nodeJsRequest.platform.get()
        val marker = File(parameters.markerPath.get())
        if (!marker.exists()) marker.writeText("$version|${platform.os}|${platform.arch}")
        val reportedVersion = marker.resolveSibling("reported-version.txt")
        val reportedOs = marker.resolveSibling("reported-os.txt")

        objects.newInstance(NodeJsExecutable::class.java).apply {
            if (!parameters.missingExecutable.get()) executable.set("fake-node")
            this.version.set(if (reportedVersion.exists()) NodeJsVersion(reportedVersion.readText()) else nodeJsRequest.version.get())
            this.platform.set(if (reportedOs.exists()) BuildPlatform(reportedOs.readText(), platform.arch) else platform)
        }
    }
}
