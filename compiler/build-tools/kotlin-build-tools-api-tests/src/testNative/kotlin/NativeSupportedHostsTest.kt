/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KonanTarget
import org.jetbrains.kotlin.buildtools.api.konan.NativePlatformToolchain.Companion.native
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@MustRunAlways
@DisplayName("Hosts supported by the Kotlin/Native compiler")
class NativeSupportedHostsTest {
    private val hosts = KotlinToolchains.loadImplementation(btaClassloader).native.supportedHosts

    @Test
    @DisplayName("Lists every host once, with its own target supported for everything")
    fun testHosts() {
        assertEquals(setOf(KonanTarget.MACOS_ARM64, KonanTarget.LINUX_X64, KonanTarget.MINGW_X64), hosts.map { it.target }.toSet())
        assertEquals(hosts.size, hosts.distinctBy { it.target }.size) { "Duplicated hosts in $hosts" }
        for (host in hosts) {
            assertTrue(host.target in host.klibTargets) { "$host does not compile klibs for its own target" }
            assertTrue(host.target in host.cinteropTargets) { "$host does not run cinterop for its own target" }
            assertTrue(host.target in host.binaryTargets) { "$host does not build binaries for its own target" }
        }
    }

    @Test
    @DisplayName("Every host compiles klibs for iOS, but only macOS runs cinterop and builds binaries for it")
    fun testCapabilitiesDiffer() {
        for (host in hosts) {
            val isMacos = host.target == KonanTarget.MACOS_ARM64
            assertTrue(KonanTarget.IOS_ARM64 in host.klibTargets) { "$host" }
            assertEquals(isMacos, KonanTarget.IOS_ARM64 in host.cinteropTargets) { "$host" }
            assertEquals(isMacos, KonanTarget.IOS_ARM64 in host.binaryTargets) { "$host" }
        }
    }
}
