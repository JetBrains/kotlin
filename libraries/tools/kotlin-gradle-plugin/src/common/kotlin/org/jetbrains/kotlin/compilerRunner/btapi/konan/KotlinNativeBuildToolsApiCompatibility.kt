/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.konan

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.internal.properties.nativeProperties
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.kotlinPropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion

/**
 * Whether the Kotlin/Native distribution can be used with the K/N klib compilation via the Build Tools API.
 *
 * The Build Tools API loads the Kotlin compiler of the Kotlin Gradle Plugin version, not the one of the Kotlin/Native distribution,
 * while the standard library and the platform libraries still come from the distribution.
 */
internal sealed interface KotlinNativeDistributionCompatibility {
    object Compatible : KotlinNativeDistributionCompatibility

    /** The distribution has version [nativeVersion], which the compiler of version [compilerVersion] doesn't accept. */
    data class IncompatibleVersion(val nativeVersion: String, val compilerVersion: String) : KotlinNativeDistributionCompatibility

    /** The distribution is set via `kotlin.native.home`, so its version is unknown. */
    data class CustomNativeHome(val nativeHome: String, val compilerVersion: String) : KotlinNativeDistributionCompatibility
}

/**
 * Whether the K/N klib compilation runs via the Build Tools API:
 * the `kotlin.native.runViaBuildToolsApi` property (enabled by default), unless the Kotlin/Native distribution is incompatible.
 */
internal val Project.runKotlinNativeCompilerViaBuildToolsApi: Provider<Boolean>
    get() = kotlinPropertiesProvider.runKotlinNativeCompilerViaBuildToolsApi
        .zip(kotlinNativeDistributionCompatibility) { requested, compatibility ->
            requested && compatibility is KotlinNativeDistributionCompatibility.Compatible
        }

internal val Project.kotlinNativeDistributionCompatibility: Provider<KotlinNativeDistributionCompatibility>
    get() {
        val nativeProperties = nativeProperties
        val compilerVersion = getKotlinPluginVersion()
        val customNativeHome = nativeProperties.userProvidedNativeHome.orElse("")
            // `konan.data.dir` takes precedence over `kotlin.native.home`
            .zip(nativeProperties.konanDataDir.map { true }.orElse(false)) { nativeHome, hasKonanDataDir ->
                if (hasKonanDataDir) "" else nativeHome
            }
        return customNativeHome.zip(nativeProperties.kotlinNativeVersion) { nativeHome, nativeVersion ->
            when {
                nativeHome.isNotBlank() -> KotlinNativeDistributionCompatibility.CustomNativeHome(nativeHome, compilerVersion)
                !isKotlinNativeVersionCompatible(nativeVersion, compilerVersion) ->
                    KotlinNativeDistributionCompatibility.IncompatibleVersion(nativeVersion, compilerVersion)
                else -> KotlinNativeDistributionCompatibility.Compatible
            }
        }
    }

/**
 * Mirrors the check of the standard library version in the compiler: the compiler accepts the standard library
 * of the same major and minor version, and of the same or a newer patch version.
 */
internal fun isKotlinNativeVersionCompatible(nativeVersion: String, compilerVersion: String): Boolean {
    val native = runCatching { KotlinToolingVersion(nativeVersion) }.getOrNull() ?: return false
    val compiler = runCatching { KotlinToolingVersion(compilerVersion) }.getOrNull() ?: return false
    return native.major == compiler.major && native.minor == compiler.minor && native.patch >= compiler.patch
}
