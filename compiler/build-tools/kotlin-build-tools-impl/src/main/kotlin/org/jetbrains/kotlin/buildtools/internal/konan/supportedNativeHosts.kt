/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.konan

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget
import org.jetbrains.kotlin.buildtools.api.konan.NativeHost
import org.jetbrains.kotlin.buildtools.internal.arguments.toApiEnumOrNull
import java.util.Collections
import org.jetbrains.kotlin.buildtools.internal.arguments.enums.KonanTarget as InternalKonanTarget

private data class NativeHostImpl(
    override val target: KonanTarget,
    override val klibTargets: Set<KonanTarget>,
    override val cinteropTargets: Set<KonanTarget>,
    override val binaryTargets: Set<KonanTarget>,
) : NativeHost

private val commonTargets = setOf(
    InternalKonanTarget.LINUX_X64,
    InternalKonanTarget.LINUX_ARM32_HFP,
    InternalKonanTarget.LINUX_ARM64,
    InternalKonanTarget.MINGW_X64,
    InternalKonanTarget.ANDROID_X86,
    InternalKonanTarget.ANDROID_X64,
    InternalKonanTarget.ANDROID_ARM32,
    InternalKonanTarget.ANDROID_ARM64,
)

private val appleTargets = setOf(
    InternalKonanTarget.MACOS_ARM64,
    InternalKonanTarget.IOS_ARM64,
    InternalKonanTarget.IOS_X64,
    InternalKonanTarget.IOS_SIMULATOR_ARM64,
    InternalKonanTarget.WATCHOS_ARM64,
    InternalKonanTarget.WATCHOS_X64,
    InternalKonanTarget.WATCHOS_SIMULATOR_ARM64,
    InternalKonanTarget.WATCHOS_DEVICE_ARM64,
    InternalKonanTarget.TVOS_ARM64,
    InternalKonanTarget.TVOS_X64,
    InternalKonanTarget.TVOS_SIMULATOR_ARM64,
)

// Every host compiles klibs for the same targets.
private val klibTargets = commonTargets + appleTargets + InternalKonanTarget.MACOS_X64

/**
 * The hosts supported by the compiler this implementation is released with.
 *
 * The data is kept here and not read from `HostManager`, because `HostManager` is going to be removed. SupportedNativeHostsTest checks
 * that the two match.
 *
 * @param toApiTarget returns `null` for a target that the loaded API has no entry for. Such hosts and targets are left out:
 * the API consumer can't name them, and they must not hide the other ones.
 */
internal fun supportedNativeHosts(
    toApiTarget: (InternalKonanTarget) -> KonanTarget? = { it.toApiEnumOrNull<KonanTarget>() },
): List<NativeHost> {
    // The API consumer gets these collections directly, and Java code could modify them.
    fun Set<InternalKonanTarget>.toApiTargets(): Set<KonanTarget> =
        Collections.unmodifiableSet(mapNotNullTo(LinkedHashSet(), toApiTarget))

    fun host(target: InternalKonanTarget, cinterop: Set<InternalKonanTarget>, binaries: Set<InternalKonanTarget>): NativeHost? =
        toApiTarget(target)?.let { NativeHostImpl(it, klibTargets.toApiTargets(), cinterop.toApiTargets(), binaries.toApiTargets()) }

    return Collections.unmodifiableList(
        listOfNotNull(
            host(InternalKonanTarget.MACOS_ARM64, cinterop = commonTargets + appleTargets, binaries = commonTargets + appleTargets),
            host(InternalKonanTarget.LINUX_X64, cinterop = commonTargets, binaries = commonTargets),
            host(InternalKonanTarget.MINGW_X64, cinterop = commonTargets, binaries = commonTargets),
        )
    )
}
