/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream

/** An archive that cannot be opened is read like one whose central directory cannot be parsed. */
class JarArchiveTest {
    @Test
    fun testArchiveWithoutReadPermissionIsNotReadable(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("lib.jar")
        ZipOutputStream(jar.outputStream()).use { it.putNextEntry(ZipEntry("p/A.class")) }
        try {
            jar.toFile().setReadable(false)
            assumeFalse(Files.isReadable(jar), "the file stays readable, e.g. for root or on Windows")
            val failures = mutableListOf<Exception>()

            val archive = JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> failures += e }) { _, _ -> error("not read") }

            assertFalse(archive.isReadable)
            assertEquals(listOf(AccessDeniedException::class.java), failures.map { it.javaClass })
        } finally {
            jar.toFile().setReadable(true)
        }
    }

    @Test
    fun fileWithoutEndOfCentralDirectoryRecordIsNotReadable(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("placeholder.jar")
        Files.write(jar, ByteArray(32))
        val failures = mutableListOf<Exception>()

        val archive = JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> failures += e }) { _, _ -> error("not read") }

        assertFalse(archive.isReadable)
        assertEquals(listOf(IllegalStateException::class.java), failures.map { it.javaClass })
    }

    @Test
    fun zipWithOnlyTheEndOfCentralDirectoryRecordIsReadable(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("empty.jar")
        Files.write(jar, byteArrayOf(0x50, 0x4B, 0x05, 0x06) + ByteArray(18))

        val archive = JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> throw e }) { _, _ -> error("not read") }

        assertTrue(archive.isReadable)
    }
}
