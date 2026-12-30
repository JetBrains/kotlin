/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.utils

import org.gradle.api.Project
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion

/**
 * The default language version of the compiler that matches this KGP version.
 */
internal val defaultKotlinVersion: KotlinVersion
    get() = UnsupportedKotlinLanguageVersionsMetadata.defaultLanguageVersion

internal val nextKotlinVersion: KotlinVersion
    get() = KotlinVersion.entries.first { it > defaultKotlinVersion }

/**
 * @throws IllegalArgumentException if [version] is not a known Kotlin version
 */
internal fun parseKotlinVersion(version: String): KotlinVersion =
    version.toKotlinVersionOrNull()
        ?: throw IllegalArgumentException(
            "Unknown Kotlin version: $version,\navailable versions are ${KotlinVersion.entries.joinToString { it.stringValue }}\n" +
                    "Prefer configuring 'apiVersion' or 'languageVersion' values via 'compilerOptions' DSL: https://kotl.in/compiler-options-dsl"
        )

internal fun KotlinToolingVersion.toKotlinReleaseVersion(): KotlinReleaseVersion = KotlinReleaseVersion(major, minor, patch)

internal fun String.toKotlinToolingVersionOrNull(): KotlinToolingVersion? = runCatching { KotlinToolingVersion(this) }.getOrNull()

internal fun compilerLanguageVersion(compilerVersion: KotlinToolingVersion, pluginVersion: KotlinToolingVersion): KotlinVersion? =
    if (compilerVersion == pluginVersion) defaultKotlinVersion
    else "${compilerVersion.major}.${compilerVersion.minor}".toKotlinVersionOrNull()

internal fun Project.isCustomCompilerVersion(compilerVersion: String): Boolean =
    compilerVersion.toKotlinToolingVersionOrNull() != kotlinToolingVersion
