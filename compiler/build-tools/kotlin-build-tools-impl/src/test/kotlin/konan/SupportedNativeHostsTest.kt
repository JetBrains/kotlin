/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.konan

import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget
import org.jetbrains.kotlin.buildtools.api.konan.NativeHost
import org.jetbrains.kotlin.buildtools.internal.arguments.toApiEnumOrNull
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInNative
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.jetbrains.kotlin.konan.target.KonanTarget as CompilerKonanTarget

class SupportedNativeHostsTest {
    private val hosts = NativePlatformToolchainImpl("").supportedHosts

    /**
     * Fails when a host or a target is added to the compiler, or removed from it, but not updated in [supportedNativeHosts].
     * `HostManager` doesn't tell cinterop from binaries.
     */
    @Test
    @MustRunOnChangesInNative
    fun testCinteropAndBinaryTargetsMatchHostManager() {
        val expected = HostManager().enabledByHost.entries.associate { [host, targets] -> host.name to targets.map { it.name }.toSet() }
        assertEquals(expected, hosts.associate { it.target.stringValue to it.cinteropTargets.names() })
        assertEquals(expected, hosts.associate { it.target.stringValue to it.binaryTargets.names() })
    }

    /**
     * Every host compiles klibs for all the targets the compiler has, except `watchos_arm32`: the compiler keeps it only to report
     * a deprecation error.
     */
    @Test
    @MustRunOnChangesInNative
    fun testKlibTargetsMatchCompilerTargets() {
        val expected = CompilerKonanTarget.predefinedTargets.keys - "watchos_arm32"
        for (host in hosts) {
            assertEquals(expected, host.klibTargets.names(), "${host.target}")
        }
    }

    @Test
    fun testTargetUnknownToApiIsLeftOut() {
        val withoutIosArm64 = hostsForApiWithout(KonanTarget.IOS_ARM64)

        assertEquals(hosts.map { it.target }, withoutIosArm64.map { it.target })
        for ([full, reduced] in hosts.zip(withoutIosArm64)) {
            assertEquals(full.klibTargets - KonanTarget.IOS_ARM64, reduced.klibTargets)
            assertEquals(full.cinteropTargets - KonanTarget.IOS_ARM64, reduced.cinteropTargets)
            assertEquals(full.binaryTargets - KonanTarget.IOS_ARM64, reduced.binaryTargets)
        }
    }

    @Test
    fun testHostUnknownToApiIsLeftOut() {
        assertEquals(
            listOf(KonanTarget.LINUX_X64, KonanTarget.MINGW_X64),
            hostsForApiWithout(KonanTarget.MACOS_ARM64).map { it.target },
        )
    }

    @Test
    fun testResultIsUnmodifiable() {
        assertUnmodifiable(hosts)
        for (host in hosts) {
            assertUnmodifiable(host.klibTargets)
            assertUnmodifiable(host.cinteropTargets)
            assertUnmodifiable(host.binaryTargets)
        }
    }

    private fun hostsForApiWithout(missing: KonanTarget): List<NativeHost> =
        supportedNativeHosts { target -> target.toApiEnumOrNull<KonanTarget>()?.takeIf { it != missing } }

    private fun assertUnmodifiable(collection: Collection<*>) {
        assertFailsWith<UnsupportedOperationException> { (collection as MutableCollection<*>).clear() }
    }

    private fun Set<KonanTarget>.names(): Set<String> = mapTo(mutableSetOf()) { it.stringValue }
}
