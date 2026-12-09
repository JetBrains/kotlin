/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.konan.target.KonanTarget
import java.io.Serializable
import java.util.Collections

/**
 * What one Kotlin/Native version supports: the hosts it has a distribution for and, for each of them, the targets
 * of every [KotlinNativeHostCapability].
 *
 * The answers differ between Kotlin/Native versions, so an instance holds the data of one version. [bundled] is
 * the data that ships with this library.
 *
 * No function throws: an unsupported host gives `null`, an empty set or `false`.
 */
public class KotlinNativeTargetSupport private constructor(
    private val hostTargets: Map<KotlinNativeHost, KonanTarget>,
    private val targets: Map<KotlinNativeHost, Map<KotlinNativeHostCapability, Set<KonanTarget>>>,
) : Serializable {

    /**
     * The hosts that have a Kotlin/Native distribution, in the order of the [KotlinNativeHostOs] entries.
     * `host in supportedHosts` tells whether a host is supported. For the current host it is what
     * `HostManager.hostIsSupported` returns.
     */
    public val supportedHosts: List<KotlinNativeHost> get() = hostTargets.keys.toList()

    /**
     * The target whose binaries run directly on the [host], e.g. [KonanTarget.MACOS_ARM64] on an Apple Silicon Mac,
     * or `null` if the host is not supported. For the current host it is what `HostManager.hostOrNull` returns.
     */
    public fun hostTarget(host: KotlinNativeHost): KonanTarget? = hostTargets[host]

    /**
     * The targets the [host] supports the [capability] for. Empty if the host is not supported.
     */
    public fun targets(host: KotlinNativeHost, capability: KotlinNativeHostCapability): Set<KonanTarget> =
        targets[host]?.get(capability).orEmpty()

    /**
     * Whether the [host] supports the [capability] for the [target]. For example, only a macOS host supports
     * [KotlinNativeHostCapability.BINARIES] for [KonanTarget.IOS_ARM64].
     *
     * `HostManager().isEnabled(target)` has one answer for all capabilities and throws on an unsupported host.
     */
    public fun supports(host: KotlinNativeHost, target: KonanTarget, capability: KotlinNativeHostCapability): Boolean =
        target in targets(host, capability)

    override fun equals(other: Any?): Boolean =
        other is KotlinNativeTargetSupport && hostTargets == other.hostTargets && targets == other.targets

    override fun hashCode(): Int = 31 * hostTargets.hashCode() + targets.hashCode()

    override fun toString(): String = "KotlinNativeTargetSupport(hosts=${hostTargets.values})"

    /** Factory of [KotlinNativeTargetSupport]. */
    public companion object {
        @Suppress("unused") // read by Java serialization
        private const val serialVersionUID = 1L

        /**
         * The support data of the Kotlin/Native version this library was released with. It can be wrong if the
         * build uses another Kotlin/Native version.
         */
        @JvmStatic
        @DelicateKotlinNativeHostApi
        public fun bundled(): KotlinNativeTargetSupport = bundled

        // Copied from HostManager.enabledByHost in kotlin-native-utils; KotlinNativeTargetSupportTest checks they agree.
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

        // A supported host compiles klibs for every target, e.g. Linux for iOS.
        private val allTargets: Set<KonanTarget> = KonanTarget.predefinedTargets.values.toSet()

        private val macosArm64 = KotlinNativeHost.of(KotlinNativeHostOs.MACOS, KotlinNativeHostArchitecture.ARM64)
        private val linuxX64 = KotlinNativeHost.of(KotlinNativeHostOs.LINUX, KotlinNativeHostArchitecture.X64)
        private val windowsX64 = KotlinNativeHost.of(KotlinNativeHostOs.WINDOWS, KotlinNativeHostArchitecture.X64)

        // Cinterop and binaries have the same targets today. The lists are separate, so one can change without
        // the other.
        private val bundled = KotlinNativeTargetSupport(
            hostTargets = linkedMapOf(
                macosArm64 to KonanTarget.MACOS_ARM64,
                linuxX64 to KonanTarget.LINUX_X64,
                windowsX64 to KonanTarget.MINGW_X64,
            ),
            targets = linkedMapOf(
                macosArm64 to capabilities(cinterop = commonTargets + appleTargets, binaries = commonTargets + appleTargets),
                linuxX64 to capabilities(cinterop = commonTargets, binaries = commonTargets),
                windowsX64 to capabilities(cinterop = commonTargets, binaries = commonTargets),
            ),
        )

        private fun capabilities(
            cinterop: Set<KonanTarget>,
            binaries: Set<KonanTarget>,
        ): Map<KotlinNativeHostCapability, Set<KonanTarget>> = linkedMapOf(
            KotlinNativeHostCapability.KLIBS to readOnly(allTargets),
            KotlinNativeHostCapability.CINTEROP to readOnly(cinterop),
            KotlinNativeHostCapability.BINARIES to readOnly(binaries),
        )

        // `targets` returns these sets as they are, and Java code could otherwise modify the shared data.
        private fun readOnly(targets: Set<KonanTarget>): Set<KonanTarget> = Collections.unmodifiableSet(LinkedHashSet(targets))
    }
}

/**
 * Something a host can do for a Kotlin/Native target. A host supports each capability for its own list of targets,
 * see [KotlinNativeTargetSupport.targets].
 *
 * New entries can be added, so keep an `else` branch in `when`.
 */
public enum class KotlinNativeHostCapability {
    /**
     * Compiling Kotlin sources to a klib. A host can support it for targets it supports nothing else for, such as
     * Apple targets on Linux.
     */
    KLIBS,

    /** Running cinterop: generating a klib from the definition of a C or Objective-C library. */
    CINTEROP,

    /** Producing final binaries: executables, frameworks, static and shared libraries. */
    BINARIES,
}
