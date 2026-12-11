/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile

/** The names, paths and kinds of [PathRootEntry] over a local directory. */
class PathRootEntryTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun extensionsAndNamesWithoutExtensionsAreTheSubstringsAroundTheLastDot() {
        // Names that every file system keeps as they are, e.g. without the trailing dot that Windows drops.
        val names = listOf("A.class", "a.b.class", "noext", ".hidden", "A.kotlin_module")
        val directory = tempDir.resolve("p").createDirectories()
        for (name in names) directory.resolve(name).createFile()

        val children = PathRootEntry.root(tempDir).findChild("p")!!.children
        assertEquals(names.toSet(), children.map { it.name }.toSet())
        assertExtensionsAndNamesWithoutExtensions(children)
    }

    @Test
    fun relativePathIsSlashSeparatedFromTheRoot() {
        tempDir.resolve("p/q").createDirectories().resolve("R.class").createFile()
        val root = PathRootEntry.root(tempDir)
        val p = root.findChild("p") as PathRootEntry
        val q = p.findChild("q") as PathRootEntry
        val r = q.findChild("R.class") as PathRootEntry
        assertEquals(listOf("", "p", "p/q", "p/q/R.class"), listOf(root, p, q, r).map { it.relativePath })
    }

    @Test
    fun isDirectoryDistinguishesFilesAndDirectories() {
        tempDir.resolve("p").createDirectories().resolve("A.class").createFile()
        val p = PathRootEntry.root(tempDir).findChild("p")!!
        assertTrue(p.isDirectory)
        assertFalse(p.findChild("A.class")!!.isDirectory)
    }
}
