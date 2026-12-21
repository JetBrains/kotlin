/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.nativehost

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget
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
import org.jetbrains.kotlin.konan.target.KonanTarget as CompilerKonanTarget
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Isolated
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Isolated("Changes the os.name and os.arch system properties")
class KotlinNativeTargetSupportTest {

    companion object {
        @JvmStatic
        fun detectedHosts() = KotlinNativeHostTest.detectedHosts()
    }

    private val bundled = KotlinNativeTargetSupport.bundled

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
                KonanTarget.entries.forEach { target ->
                    assertFalse(bundled.supports(host, target, capability), "${host.name} $capability $target")
                }
            }
        }
    }

    @Test
    fun `capabilities of one host have different targets`() {
        // Any supported host compiles klibs for iOS, but cinterop and binaries need macOS.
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

    @Test
    fun `answers come from the source`() {
        val linuxArm64 = KotlinNativeHost.of(LINUX, ARM64)
        val support = KotlinNativeTargetSupport.from {
            listOf(
                SupportedHost(linuxArm64, KonanTarget.LINUX_ARM64, mapOf(KLIBS to setOf(KonanTarget.IOS_ARM64))),
                SupportedHost(linuxX64, KonanTarget.LINUX_X64, emptyMap()),
                SupportedHost(macosArm64, KonanTarget.MACOS_ARM64, emptyMap()),
            )
        }

        assertEquals(listOf(macosArm64, linuxX64, linuxArm64), support.supportedHosts)
        assertEquals(KonanTarget.LINUX_ARM64, support.hostTarget(linuxArm64))
        assertEquals(setOf(KonanTarget.IOS_ARM64), support.targets(linuxArm64, KLIBS))
        assertEquals(emptySet(), support.targets(linuxArm64, BINARIES))
        assertFalse(windowsX64 in support.supportedHosts)
    }

    @Test
    fun `a source must not list a host twice`() {
        val host = SupportedHost(linuxX64, KonanTarget.LINUX_X64, emptyMap())
        val exception = assertFailsWith<IllegalArgumentException> { KotlinNativeTargetSupport.from { listOf(host, host) } }
        assertEquals("Hosts listed more than once: linux-x86_64", exception.message)
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("detectedHosts")
    fun `bundled host target agrees with HostManager`(
        osName: String,
        osArch: String,
        @Suppress("UNUSED_PARAMETER") expected: KotlinNativeHostTest.Expected,
    ) {
        KotlinNativeHostTest.withSystemProperties(osName, osArch) {
            val host = KotlinNativeHost.current()
            assertEquals(HostManager.hostOrNull?.name, bundled.hostTarget(host)?.stringValue)
            assertEquals(HostManager.hostIsSupported, host in bundled.supportedHosts)
        }
    }

    @Test
    fun `bundled targets agree with HostManager`() {
        val enabledByHost = HostManager().enabledByHost
        // Both must have the same hosts.
        assertEquals(enabledByHost.keys.names(), bundled.supportedHosts.map { bundled.hostTarget(it)!!.stringValue }.toSet())

        bundled.supportedHosts.forEach { host ->
            val hostTarget = CompilerKonanTarget.predefinedTargets.getValue(bundled.hostTarget(host)!!.stringValue)
            val enabled = enabledByHost.getValue(hostTarget).names()
            // enabledByHost doesn't tell binaries from cinterop.
            assertEquals(enabled, bundled.targetNames(host, BINARIES), "${host.name} binaries")
            assertEquals(enabled, bundled.targetNames(host, CINTEROP), "${host.name} cinterop")
            // HostManager doesn't cover klibs: every host compiles them for all targets the compiler has,
            // except watchos_arm32, which KonanTarget keeps only to report a deprecation error.
            val klibTargets = CompilerKonanTarget.predefinedTargets.keys - "watchos_arm32"
            assertEquals(klibTargets, bundled.targetNames(host, KLIBS), "${host.name} klibs")
        }
    }

    // The library and the compiler have different KonanTarget types, so the tests compare names.
    private fun Collection<CompilerKonanTarget>.names(): Set<String> = mapTo(mutableSetOf()) { it.name }

    private fun KotlinNativeTargetSupport.targetNames(host: KotlinNativeHost, capability: KotlinNativeHostCapability): Set<String> =
        targets(host, capability).mapTo(mutableSetOf()) { it.stringValue }
}
