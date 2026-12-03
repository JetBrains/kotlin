/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NativeTargetsParserTest {
    private val valid = """
        targets:
          linux_x64:   { family: linux, architecture: x64,   tests: host }
          linux_arm64: { family: linux, architecture: arm64, tests: none, deprecation: warning }
          ios_arm64:   { family: ios,   architecture: arm64, tests: none, deprecation: error }
        groups:
          linux: [linux_x64, linux_arm64]
        hosts:
          linux_x64:
            os: linux
            architecture: x86_64
            links: ["@linux", ios_arm64]
    """.trimIndent()

    @Test
    fun testValidFile() {
        val nativeTargets = NativeTargetsParser.parse(valid)

        assertEquals(listOf("linux_x64", "linux_arm64", "ios_arm64"), nativeTargets.targets.map { it.name })
        val linuxArm64 = nativeTargets.target("linux_arm64")
        assertEquals("LINUX", linuxArm64.family)
        assertEquals("ARM64", linuxArm64.architecture)
        assertEquals(TestKind.NONE, linuxArm64.tests)
        assertEquals(DeprecationLevel.WARNING, linuxArm64.deprecation)
        assertEquals(DeprecationLevel.ERROR, nativeTargets.target("ios_arm64").deprecation)

        val host = nativeTargets.hosts.single()
        assertEquals("linux_x64", host.target.name)
        assertEquals("linux" to "x86_64", host.os to host.architecture)
        assertEquals(listOf("linux_x64", "linux_arm64", "ios_arm64"), host.linkableTargets.map { it.name })
    }

    @Test
    fun testUnknownKey() = assertError("targets.linux_x64: unknown key 'tier'") {
        replace("linux_x64:   { family: linux,", "linux_x64:   { tier: '1', family: linux,")
    }

    @Test
    fun testValueThatIsNotAString() = assertError("targets.linux_x64.family: expected a string, found '2.1'") {
        // An unquoted version is a number in YAML, and loses its trailing zero.
        replace("linux_x64:   { family: linux,", "linux_x64:   { family: 2.10,")
    }

    @Test
    fun testUnknownTestKind() = assertError("targets.linux_x64.tests: expected one of none, host, simulator, found 'device'") {
        replace("architecture: x64,   tests: host", "architecture: x64,   tests: device")
    }

    @Test
    fun testUnknownTargetInGroup() = assertError("groups.linux: unknown target 'linux_riscv64'") {
        replace("[linux_x64, linux_arm64]", "[linux_x64, linux_riscv64]")
    }

    @Test
    fun testUnknownGroup() = assertError("hosts.linux_x64.links: unknown group '@apple'") {
        replace("\"@linux\"", "\"@apple\"")
    }

    @Test
    fun testHostThatDoesNotLinkItself() = assertError("hosts.linux_x64.links: a host must link its own target 'linux_x64'") {
        replace("links: [\"@linux\", ios_arm64]", "links: [ios_arm64]")
    }

    @Test
    fun testRepositoryFileIsValid() {
        val nativeTargets = NativeTargetsParser.parse(repositoryFile("kotlin.native.targets.file"))
        assertContains(nativeTargets.hosts.map { it.target.name }, "macos_arm64")
    }

    private fun assertError(message: String, change: String.() -> String) {
        val exception = assertFailsWith<NativeTargetsFormatException> { NativeTargetsParser.parse(valid.change()) }
        assertEquals("kotlin-native-targets.yaml: $message", exception.message)
    }
}
