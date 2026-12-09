/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.api.Project
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.absolute
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isDirectory

private const val ROOT_PROPERTY_NAME = "kotlin.native.libffi"
private val supportedHosts = listOf(
        KonanTarget.LINUX_X64,
        KonanTarget.LINUX_ARM64,
        KonanTarget.MACOS_ARM64,
        KonanTarget.MACOS_X64,
        KonanTarget.MINGW_X64,
)

internal data class RemoteLibffiDistribution(val host: KonanTarget, val address: String) {
    val name: String
        get() = address.substringAfterLast("/")

    val dir: String
        get() = address.substringBeforeLast("/")
}

internal sealed interface LibffiDistributionSource {
    @JvmInline
    value class Default(val distributions: List<RemoteLibffiDistribution>) : LibffiDistributionSource

    @JvmInline
    value class Local(val path: Path) : LibffiDistributionSource
}

private fun Project.getRemoteLibffiDistribution(host: KonanTarget): RemoteLibffiDistribution? {
    val addressPropertyName = "${ROOT_PROPERTY_NAME}.default.${host.name.lowercase()}"
    val address = providers.gradleProperty(addressPropertyName).orNull
    if (address == null) {
        logger.warn("Missing the default libffi distribution for $host. Specify it with $addressPropertyName")
        return null
    }
    return RemoteLibffiDistribution(host, address)
}

private fun Project.getRemoteLibffiDistributions(): List<RemoteLibffiDistribution> =
        supportedHosts.mapNotNull { host ->
            getRemoteLibffiDistribution(host)
        }

/**
 * Reads `kotlin.native.libffi` property to determine which libffi to use.
 * Possible options:
 * - `default`
 * - absolute path to the locally built libffi distribution
 */
internal val Project.libffiDistributionSource: LibffiDistributionSource
    get() {
        return when (val libffiProperty = providers.gradleProperty(ROOT_PROPERTY_NAME).get()) {
            "default" -> LibffiDistributionSource.Default(getRemoteLibffiDistributions())
            else -> {
                val path = Paths.get(libffiProperty)
                check(path.isAbsolute) {
                    "Path to the local libffi distribution must be absolute. $ROOT_PROPERTY_NAME=`$path`"
                }
                check(path.isDirectory()) {
                    "The local libffi distribution must be a directory. $ROOT_PROPERTY_NAME=`$path`"
                }
                LibffiDistributionSource.Local(path)
            }
        }
    }

private val List<RemoteLibffiDistribution>.remoteAsProperties: Map<String, String>
    get() = buildMap {
        put("predefinedLibffiVersions", this@remoteAsProperties.joinToString(separator = " ") { it.name })
        this@remoteAsProperties.forEach {
            put("${it.name}.default", it.dir)
            put("libffiDir.${it.host}", it.name)
        }
    }

private val LibffiDistributionSource.Local.localAsProperties: Map<String, String>
    get() = mapOf(
            "libffiDir.${HostManager.host}" to path.absolute().invariantSeparatorsPathString
    )

/**
 * Convert the source to [Map] compatible with `konan.properties`
 */
internal val LibffiDistributionSource.asProperties: Map<String, String>
    get() = when (this) {
        is LibffiDistributionSource.Local -> this.localAsProperties
        is LibffiDistributionSource.Default -> this.distributions.remoteAsProperties
    }.toMap() // toMap() is required to work with Gradle/Java serialization for some reason.
