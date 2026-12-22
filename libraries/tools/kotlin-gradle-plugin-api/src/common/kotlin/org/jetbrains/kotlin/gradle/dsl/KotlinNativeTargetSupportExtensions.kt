/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dsl

import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHost
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostCapability
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeTargetSupport
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget as BuildToolsKonanTarget

/**
 * The target whose binaries run directly on the [host] as a [KonanTarget], or `null` if the host is not supported.
 * See [KotlinNativeTargetSupport.hostTarget].
 *
 * @since 2.5.20
 */
@ExperimentalKotlinGradlePluginApi
fun KotlinNativeTargetSupport.konanTarget(host: KotlinNativeHost): KonanTarget? =
    hostTarget(host)?.let { KonanTarget.predefinedTargets[it.stringValue] }

/**
 * Whether the [host] supports the [capability] for the [target]. See [KotlinNativeTargetSupport.supports].
 *
 * @since 2.5.20
 */
@ExperimentalKotlinGradlePluginApi
fun KotlinNativeTargetSupport.supports(
    host: KotlinNativeHost,
    target: KonanTarget,
    capability: KotlinNativeHostCapability,
): Boolean = BuildToolsKonanTarget.entries.firstOrNull { it.stringValue == target.name }?.let { supports(host, it, capability) } == true
