/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget

/** Supplies the data for [KotlinNativeTargetSupport]. Internal, so it can be replaced without an API change. */
internal fun interface KotlinNativeTargetSupportSource {
    /** Each host must be listed once. The order doesn't matter. */
    fun supportedHosts(): List<SupportedHost>
}

/**
 * A [host] with a Kotlin/Native distribution.
 *
 * @property hostTarget the target whose binaries run directly on the [host]
 * @property targets the supported targets by capability. A missing capability is not supported.
 */
internal class SupportedHost(
    val host: KotlinNativeHost,
    val hostTarget: KonanTarget,
    val targets: Map<KotlinNativeHostCapability, Set<KonanTarget>>,
)
