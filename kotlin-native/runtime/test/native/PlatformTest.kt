/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

package test.native

import kotlin.test.*

class PlatformTest {
    @Test
    fun familyId() {
        if (Platform.osFamily != OsFamily.UNKNOWN) {
            assertEquals(Platform.osFamily.name.lowercase(), Platform.familyId)
        } else {
            assertTrue(OsFamily.entries.none { it.name.lowercase() == Platform.familyId }, Platform.familyId)
        }
    }

    @Test
    fun architectureId() {
        val prefixes = when (Platform.cpuArchitecture) {
            CpuArchitecture.ARM32 -> listOf("arm", "thumb")
            CpuArchitecture.ARM64 -> listOf("aarch64", "arm64")
            CpuArchitecture.X86 -> listOf("i686", "i386")
            CpuArchitecture.X64 -> listOf("x86_64")
            else -> return assertTrue(Platform.architectureId.isNotEmpty())
        }
        assertTrue(prefixes.any { Platform.architectureId.startsWith(it) }, Platform.architectureId)
    }
}
