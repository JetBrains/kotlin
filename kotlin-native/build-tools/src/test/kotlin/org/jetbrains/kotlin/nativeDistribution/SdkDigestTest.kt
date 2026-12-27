/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.gradle.internal.os.OperatingSystem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files

class SdkDigestTest {
    @TempDir
    lateinit var root: File

    private fun digest(path: File) = SdkDigest().apply { directory("sysroot", path) { it != "README" } }.finish()

    @Test
    fun sysrootWithLinksIsRelocatable() {
        assumeFalse(OperatingSystem.current().isWindows)
        val sysroot = root.resolve("sysroot").apply { mkdirs() }
        sysroot.resolve("crt1.o").writeText("startup")
        Files.createSymbolicLink(sysroot.resolve("libc.so").toPath(), File("libc.so.6").toPath())
        val first = digest(sysroot)
        val relocated = root.resolve("new sysroot")
        assertEquals(true, sysroot.renameTo(relocated))
        assertEquals(first, digest(relocated))

        relocated.resolve("libc.so.6").writeText("library")
        val complete = digest(relocated)
        assertNotEquals(first, complete)
        relocated.resolve("crt1.o").writeText("changed")
        val changed = digest(relocated)
        assertNotEquals(complete, changed)
        relocated.resolve("README").writeText("filtered out")
        assertEquals(changed, digest(relocated))
    }
}
