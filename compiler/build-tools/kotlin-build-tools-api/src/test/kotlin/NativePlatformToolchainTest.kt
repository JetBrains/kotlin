/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.jetbrains.kotlin.buildtools.api.konan.NativePlatformToolchain
import org.jetbrains.kotlin.buildtools.api.konan.operations.NativeKlibCompilationOperation
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.lang.reflect.Modifier
import java.nio.file.Path

class NativePlatformToolchainTest {
    // Has the same members as the implementation from 2.5.20-Beta1
    private class Beta1Toolchain : NativePlatformToolchain {
        override fun nativeKlibCompilationOperationBuilder(sources: List<Path>, destination: Path): NativeKlibCompilationOperation.Builder =
            error("Not used in the test")
    }

    @Test
    @DisplayName("`supportedHosts` fails with a clear error for an implementation without it")
    fun testSupportedHostsWithOlderImplementation() {
        val exception = assertThrows(UnsupportedOperationException::class.java) { Beta1Toolchain().supportedHosts }
        assertEquals("supportedHosts is available from Kotlin compiler version 2.5.20-Beta2", exception.message)

        // An already compiled implementation gets the default only if it is in the interface itself
        val getter = NativePlatformToolchain::class.java.getMethod("getSupportedHosts")
        assertFalse(Modifier.isAbstract(getter.modifiers))
    }
}
