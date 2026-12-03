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

/**
 * Reading of archives: an archive that cannot be opened is read like one whose central directory cannot be parsed,
 * and the tree of an archive has the entries in the order of its central directory.
 */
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

    @Test
    fun treeKeepsCentralDirectoryOrderWithInterleavedDirectories(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("lib.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            for (name in listOf("a/X.class", "b/Y.class", "a/Z.class", "c/d/e/W.class", "f/", "f/V.class", "a/b/U.class")) {
                zip.putNextEntry(ZipEntry(name))
                // An entry without content is read as a directory.
                if (!name.endsWith("/")) zip.write(1)
            }
        }
        val archive = JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> throw e }) { _, _ -> error("not read") }

        val root = archive.buildTree(RecordingTreeFactory)

        // The trailing slash of `f/` makes a directory with an empty name in `f`.
        assertEquals("[a[X.class,Z.class,b[U.class]],b[Y.class],c[d[e[W.class]]],f[[],V.class]]", root.render())
    }

    @Test
    fun treeHasDecodedNonAsciiNames(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("lib.jar")
        // ZipOutputStream writes the names in UTF-8; U+802F is `E8 80 AF`, without a slash byte.
        ZipOutputStream(jar.outputStream()).use { zip ->
            for (name in listOf("\u00E9/X.class", "\u00E9/\u802F.class", "p/\u00FC/Y.class", "p/Z.class")) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(1)
            }
        }
        val archive = JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> throw e }) { _, _ -> error("not read") }

        val root = archive.buildTree(RecordingTreeFactory)

        assertEquals("[\u00E9[X.class,\u802F.class],p[\u00FC[Y.class],Z.class]]", root.render())
    }

    private class Node(val name: String, val isDirectory: Boolean) {
        var children: List<Node> = emptyList()

        fun render(): String = if (isDirectory) children.joinToString(",", "$name[", "]") { it.render() } else name
    }

    private object RecordingTreeFactory : JarTreeFactory<Node> {
        override fun createRoot(): Node = Node("", isDirectory = true)

        override fun createDirectory(name: CharSequence, parent: Node): Node = Node(name.toString(), isDirectory = true)

        override fun createFile(name: CharSequence, parent: Node, entry: ZipEntryDescription): Node = Node(name.toString(), isDirectory = false)

        override fun setChildren(directory: Node, children: List<Node>) {
            directory.children = children.toList()
        }
    }
}
