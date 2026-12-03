/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream

/** The paths of [JarRootEntry], which its handles compare without building them. */
class JarRootEntryTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun pathHashCodeIsTheHashOfTheRelativePath() {
        val root = rootEntry("A.class", "x/y/Z.class")
        val entries = listOf(root, root.findByRelativePath("A.class")!!, root.findByRelativePath("x/y")!!, root.findByRelativePath("x/y/Z.class")!!)
        assertEquals(listOf("", "A.class", "x/y", "x/y/Z.class"), entries.map { it.relativePath })
        for (entry in entries) {
            assertEquals(entry.relativePath.hashCode(), entry.pathHashCode(), entry.relativePath)
        }
    }

    private fun rootEntry(vararg files: String): JarRootEntry {
        val jar = tempDir.resolve("lib.jar")
        ZipOutputStream(jar.outputStream()).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file))
                // An entry without content is read as a directory.
                zip.write(1)
            }
        }
        return JarRootEntry.build(JarArchive(jar, unmapBuffer = {}, onInvalidArchive = { _, e -> throw e }) { _, _ -> error("not read") })
    }
}
