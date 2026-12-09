/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostArchitecture.ARM64
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostArchitecture.X64
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostCapability.BINARIES
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostCapability.CINTEROP
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostCapability.KLIBS
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostOs.LINUX
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostOs.MACOS
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostOs.UNKNOWN
import org.jetbrains.kotlin.buildtools.nativehost.KotlinNativeHostOs.WINDOWS
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInNative
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Isolated
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Isolated("The HostManager comparison modifies system properties")
@OptIn(DelicateKotlinNativeHostApi::class)
class KotlinNativeTargetSupportTest {

    companion object {
        @JvmStatic
        fun detectedHosts() = KotlinNativeHostTest.detectedHosts()
    }

    private val bundled = KotlinNativeTargetSupport.bundled()

    private val macosArm64 = KotlinNativeHost.of(MACOS, ARM64)
    private val linuxX64 = KotlinNativeHost.of(LINUX, X64)
    private val windowsX64 = KotlinNativeHost.of(WINDOWS, X64)

    @Test
    fun `an unsupported host has no target and supports nothing`() {
        val unsupportedHosts = listOf(
            KotlinNativeHost.of(LINUX, ARM64),
            KotlinNativeHost.of(MACOS, X64),
            KotlinNativeHost.of(UNKNOWN, KotlinNativeHostArchitecture.UNKNOWN),
        )
        unsupportedHosts.forEach { host ->
            assertFalse(host in bundled.supportedHosts, host.name)
            assertNull(bundled.hostTarget(host), host.name)
            KotlinNativeHostCapability.entries.forEach { capability ->
                assertEquals(emptySet(), bundled.targets(host, capability), "${host.name} $capability")
                KonanTarget.predefinedTargets.values.forEach { target ->
                    assertFalse(bundled.supports(host, target, capability), "${host.name} $capability $target")
                }
            }
        }
    }

    @Test
    fun `capabilities of one host have different targets`() {
        // Linux and Windows compile klibs for an Apple target. Only macOS runs cinterop or produces binaries for it.
        listOf(linuxX64, windowsX64).forEach { host ->
            assertTrue(bundled.supports(host, KonanTarget.IOS_ARM64, KLIBS), host.name)
            assertFalse(bundled.supports(host, KonanTarget.IOS_ARM64, CINTEROP), host.name)
            assertFalse(bundled.supports(host, KonanTarget.IOS_ARM64, BINARIES), host.name)
        }
        KotlinNativeHostCapability.entries.forEach { capability ->
            assertTrue(bundled.supports(macosArm64, KonanTarget.IOS_ARM64, capability), "$capability")
        }
    }

    @Test
    fun `a supported host supports every capability for its own target`() {
        assertEquals(listOf(macosArm64, linuxX64, windowsX64), bundled.supportedHosts)
        bundled.supportedHosts.forEach { host ->
            val hostTarget = bundled.hostTarget(host)
            KotlinNativeHostCapability.entries.forEach { capability ->
                assertTrue(hostTarget in bundled.targets(host, capability), "${host.name} $capability")
            }
        }
    }

    @Test
    fun `the value survives java serialization`() {
        val restored = serializeAndRestore(bundled)
        assertEquals(bundled, restored)
        assertEquals(bundled.hashCode(), restored.hashCode())
        assertEquals(bundled.targets(macosArm64, BINARIES), restored.targets(macosArm64, BINARIES))
    }

    @MustRunOnChangesInNative
    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("detectedHosts")
    fun `bundled host target agrees with HostManager`(
        osName: String,
        osArch: String,
        @Suppress("UNUSED_PARAMETER") expected: KotlinNativeHostTest.Expected,
    ) {
        KotlinNativeHostTest.withSystemProperties(osName, osArch) {
            val host = KotlinNativeHost.current()
            assertEquals(HostManager.hostOrNull, bundled.hostTarget(host))
            assertEquals(HostManager.hostIsSupported, host in bundled.supportedHosts)
        }
    }

    @MustRunOnChangesInNative
    @Test
    fun `bundled targets agree with HostManager`() {
        val enabledByHost = HostManager().enabledByHost
        // Catches a host that only HostManager or only the library has.
        assertEquals(enabledByHost.keys, bundled.supportedHosts.map { bundled.hostTarget(it) }.toSet())

        bundled.supportedHosts.forEach { host ->
            val enabled = enabledByHost.getValue(bundled.hostTarget(host)!!)
            // HostManager has one list for both.
            assertEquals(enabled, bundled.targets(host, BINARIES), "${host.name} binaries")
            assertEquals(enabled, bundled.targets(host, CINTEROP), "${host.name} cinterop")
            // Whatever a host produces binaries for, it compiles klibs for.
            assertTrue(bundled.targets(host, KLIBS).containsAll(enabled), "${host.name} klibs")
        }
    }
}
