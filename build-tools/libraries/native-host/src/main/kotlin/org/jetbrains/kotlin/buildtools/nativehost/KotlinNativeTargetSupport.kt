/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget
import java.io.Serializable
import java.util.Collections

/**
 * The hosts one Kotlin/Native version supports, and what each of them can do for a target.
 *
 * For an unsupported host, the functions return `null`, an empty set or `false`.
 */
public class KotlinNativeTargetSupport private constructor(
    private val hostTargets: Map<KotlinNativeHost, KonanTarget>,
    private val targets: Map<KotlinNativeHost, Map<KotlinNativeHostCapability, Set<KonanTarget>>>,
) : Serializable {

    /** The hosts with a Kotlin/Native distribution, sorted by OS and architecture. */
    public val supportedHosts: List<KotlinNativeHost> get() = hostTargets.keys.toList()

    /**
     * The target whose binaries run directly on the [host], or `null` if the host is not supported. For example,
     * [KonanTarget.MACOS_ARM64] for an Apple Silicon Mac.
     */
    public fun hostTarget(host: KotlinNativeHost): KonanTarget? = hostTargets[host]

    /** The targets the [host] supports the [capability] for. */
    public fun targets(host: KotlinNativeHost, capability: KotlinNativeHostCapability): Set<KonanTarget> =
        targets[host]?.get(capability).orEmpty()

    /**
     * Whether the [host] supports the [capability] for the [target]. For example,
     * [KotlinNativeHostCapability.BINARIES] for [KonanTarget.IOS_ARM64] needs a macOS host.
     */
    public fun supports(host: KotlinNativeHost, target: KonanTarget, capability: KotlinNativeHostCapability): Boolean =
        target in targets(host, capability)

    override fun equals(other: Any?): Boolean =
        other is KotlinNativeTargetSupport && hostTargets == other.hostTargets && targets == other.targets

    override fun hashCode(): Int = 31 * hostTargets.hashCode() + targets.hashCode()

    override fun toString(): String = "KotlinNativeTargetSupport(hosts=${hostTargets.values.map { it.stringValue }})"

    /** Provides the [bundled] data. */
    public companion object {
        @Suppress("unused") // read by Java serialization
        private const val serialVersionUID = 1L

        /** The data for the Kotlin/Native version this library was released with. Can be wrong for other versions. */
        @JvmStatic
        public val bundled: KotlinNativeTargetSupport = from(BundledTargetSupportSource)

        internal fun from(source: KotlinNativeTargetSupportSource): KotlinNativeTargetSupport {
            val hosts = source.supportedHosts().sortedWith(compareBy({ it.host.os }, { it.host.architecture }))
            val duplicates = hosts.groupBy { it.host }.filterValues { it.size > 1 }.keys
            require(duplicates.isEmpty()) { "Hosts listed more than once: ${duplicates.joinToString { it.name }}" }
            return KotlinNativeTargetSupport(
                hostTargets = hosts.associateTo(LinkedHashMap()) { it.host to it.hostTarget },
                targets = hosts.associateTo(LinkedHashMap()) {
                    it.host to it.targets.mapValuesTo(LinkedHashMap()) { (_, targets) -> readOnly(targets) }
                },
            )
        }

        // Callers get these sets directly, and Java code could modify them.
        private fun readOnly(targets: Set<KonanTarget>): Set<KonanTarget> = Collections.unmodifiableSet(LinkedHashSet(targets))
    }
}

/**
 * What a host can do for a target.
 *
 * New entries can be added, so keep an `else` branch in `when`.
 */
public enum class KotlinNativeHostCapability {
    /** Compiling Kotlin to a klib. Linux and Windows can do this for Apple targets too. */
    KLIBS,

    /** Generating a klib from a C or Objective-C library with cinterop. */
    CINTEROP,

    /** Building executables, frameworks, and static or shared libraries. */
    BINARIES,
}
