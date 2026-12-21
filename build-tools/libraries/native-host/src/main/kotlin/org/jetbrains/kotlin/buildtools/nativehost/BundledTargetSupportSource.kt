/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget

/**
 * The data for [KotlinNativeTargetSupport.bundled], copied from kotlin-native-utils.
 * KotlinNativeTargetSupportTest checks that the two match.
 */
@OptIn(DeprecatedCompilerArgument::class) // the table includes deprecated targets
internal object BundledTargetSupportSource : KotlinNativeTargetSupportSource {
    private val commonTargets: Set<KonanTarget> = setOf(
        KonanTarget.LINUX_X64,
        KonanTarget.LINUX_ARM32_HFP,
        KonanTarget.LINUX_ARM64,
        KonanTarget.MINGW_X64,
        KonanTarget.ANDROID_X86,
        KonanTarget.ANDROID_X64,
        KonanTarget.ANDROID_ARM32,
        KonanTarget.ANDROID_ARM64,
    )

    private val appleTargets: Set<KonanTarget> = setOf(
        KonanTarget.MACOS_ARM64,
        KonanTarget.IOS_ARM64,
        KonanTarget.IOS_X64,
        KonanTarget.IOS_SIMULATOR_ARM64,
        KonanTarget.WATCHOS_ARM64,
        KonanTarget.WATCHOS_X64,
        KonanTarget.WATCHOS_SIMULATOR_ARM64,
        KonanTarget.WATCHOS_DEVICE_ARM64,
        KonanTarget.TVOS_ARM64,
        KonanTarget.TVOS_X64,
        KonanTarget.TVOS_SIMULATOR_ARM64,
    )

    // Every supported host compiles klibs for the same targets. This is not KonanTarget.entries, because the enum
    // can keep a removed target for a few releases.
    private val klibTargets: Set<KonanTarget> = commonTargets + appleTargets + KonanTarget.MACOS_X64

    override fun supportedHosts(): List<SupportedHost> = listOf(
        SupportedHost(
            host = KotlinNativeHost.of(KotlinNativeHostOs.MACOS, KotlinNativeHostArchitecture.ARM64),
            hostTarget = KonanTarget.MACOS_ARM64,
            targets = capabilities(cinterop = commonTargets + appleTargets, binaries = commonTargets + appleTargets),
        ),
        SupportedHost(
            host = KotlinNativeHost.of(KotlinNativeHostOs.LINUX, KotlinNativeHostArchitecture.X64),
            hostTarget = KonanTarget.LINUX_X64,
            targets = capabilities(cinterop = commonTargets, binaries = commonTargets),
        ),
        SupportedHost(
            host = KotlinNativeHost.of(KotlinNativeHostOs.WINDOWS, KotlinNativeHostArchitecture.X64),
            hostTarget = KonanTarget.MINGW_X64,
            targets = capabilities(cinterop = commonTargets, binaries = commonTargets),
        ),
    )

    // Cinterop and binaries have the same targets today, but one can change without the other.
    private fun capabilities(
        cinterop: Set<KonanTarget>,
        binaries: Set<KonanTarget>,
    ): Map<KotlinNativeHostCapability, Set<KonanTarget>> = mapOf(
        KotlinNativeHostCapability.KLIBS to klibTargets,
        KotlinNativeHostCapability.CINTEROP to cinterop,
        KotlinNativeHostCapability.BINARIES to binaries,
    )
}
