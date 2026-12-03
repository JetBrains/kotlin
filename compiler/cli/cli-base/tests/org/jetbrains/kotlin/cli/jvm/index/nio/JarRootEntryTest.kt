/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchive
import org.jetbrains.kotlin.cli.jvm.index.JavaFileExtension
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream

/** The names of [JarRootEntry], read from its name sequence, and its paths, which its handles compare without building them. */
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

    @Test
    fun extensionsAndNamesWithoutExtensionsAreTheSubstringsAroundTheLastDot() {
        val names = listOf("A.class", "a.b.class", "noext", "trailing.", ".hidden", "A.kotlin_module", "A.CLASS", "\u00C4.class")
        val children = rootEntry(*names.map { "p/$it" }.toTypedArray()).findByRelativePath("p")!!.children
        assertEquals(names.toSet(), children.map { it.name }.toSet())
        assertExtensionsAndNamesWithoutExtensions(children)
        assertSame(JavaFileExtension.CLASS.extension, children.single { it.name == "A.class" }.extension)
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

internal fun assertExtensionsAndNamesWithoutExtensions(entries: Collection<JvmRootEntry>) {
    for (entry in entries) {
        val name = entry.name
        assertEquals(if ('.' in name) name.substringAfterLast('.') else null, entry.extension, name)
        assertEquals(name.substringBeforeLast('.'), entry.nameWithoutExtension, name)
    }
}
