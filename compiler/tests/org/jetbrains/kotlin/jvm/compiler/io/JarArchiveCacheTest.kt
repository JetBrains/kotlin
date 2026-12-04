/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jvm.compiler.io

import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchive
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarTreeFactory
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.ZipEntryDescription
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.DataFormatException
import java.util.zip.ZipEntry

/** Tests of the archives that FastJar shares with readers of jars that do not use virtual files. */
class JarArchiveCacheTest {
    @TempDir
    lateinit var tempDir: File

    private var fileSystem: FastJarFileSystem? = null

    private val archives: JarArchiveCache
        get() = fileSystem!!.archives

    @BeforeEach
    fun setUp() {
        fileSystem = FastJarFileSystem.createIfUnmappingPossible()
        assumeTrue(fileSystem != null)
    }

    @AfterEach
    fun tearDown() {
        fileSystem?.clearHandlersCache()
    }

    private fun jar(name: String, entries: Map<String, String>, manifest: Manifest? = null): File {
        val file = File(tempDir, name)
        val stream = file.outputStream()
        (if (manifest != null) JarOutputStream(stream, manifest) else JarOutputStream(stream)).use { out ->
            for ([path, text] in entries) {
                out.putNextEntry(ZipEntry(path))
                out.write(text.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private class Node(val name: String, val entry: ZipEntryDescription?) {
        var children: List<Node> = emptyList()
    }

    private object NodeFactory : JarTreeFactory<Node> {
        override fun createRoot() = Node("", entry = null)
        override fun createDirectory(name: CharSequence, parent: Node) = Node(name.toString(), entry = null)
        override fun createFile(name: CharSequence, parent: Node, entry: ZipEntryDescription) = Node(name.toString(), entry)
        override fun setChildren(directory: Node, children: List<Node>) {
            directory.children = children
        }
    }

    private fun JarArchive.node(path: String): Node {
        var node = buildTree(NodeFactory)
        for (name in path.split('/')) {
            node = node.children.single { it.name == name }
        }
        return node
    }

    private fun Node.render(): String =
        if (entry != null) name else name + "/" + children.joinToString(",", "(", ")") { it.render() }

    private fun JarArchive.read(path: String): String = String(contentsToByteArray(node(path).entry!!))

    @Test
    fun archiveIsParsedOnceUntilCleared() {
        val path = jar("lib.jar", mapOf("p/A.txt" to "a")).path
        val archive = archives[path]
        assertSame(archive, archives[path])
        archives.clear()
        assertNotSame(archive, archives[path])
    }

    @Test
    fun treeHasAllParentDirectoriesInEntryOrder() {
        val path = jar("lib.jar", mapOf("b/B.txt" to "b", "a/x/A.txt" to "a", "b/C.txt" to "c", "R.txt" to "r")).path
        val archive = archives[path]
        assertEquals("/(b/(B.txt,C.txt),a/(x/(A.txt)),R.txt)", archive.buildTree(NodeFactory).render())
        assertNotSame(archive.buildTree(NodeFactory), archive.buildTree(NodeFactory))
    }

    @Test
    fun virtualFilesUseTheSharedArchives() {
        val path = jar("lib.jar", mapOf("p/A.txt" to "a")).path
        val archive = archives[path]
        val file = fileSystem!!.findFileByPath("$path!/p/A.txt")!!
        assertSame(archive, archives[path])
        assertSame(file, fileSystem!!.findFileByPath("$path!/p/A.txt"))
        assertSame(file.parent, fileSystem!!.findFileByPath("$path!/p"))
        assertEquals("a", String(file.contentsToByteArray()))
        assertEquals("$path!/p/A.txt".replace(File.separatorChar, '/'), file.path)
    }

    @Test
    fun entriesAreReadAgainAfterTheArchiveIsClosed() {
        val jars = (0 until 80).map { jar("lib$it.jar", mapOf("p/A.txt" to "a$it")).path }
        repeat(2) {
            for ([i, path] in jars.withIndex()) {
                assertEquals("a$i", archives[path].read("p/A.txt"))
            }
        }
        archives.closeOpenArchives()
        assertEquals("a0", archives[jars[0]].read("p/A.txt"))
    }

    @Test
    fun closingAndClearingUnmapTheOpenArchives() {
        val unmap = unsafeUnmapper()
        assumeTrue(unmap != null, "Unsafe.invokeCleaner is not available on this JVM")
        var unmapped = 0
        // Really unmaps, so that the jar is not kept mapped until GC, which would keep `TempDir` from deleting it on Windows.
        val cache = JarArchiveCache(unmapBuffer = { unmapped++; unmap!!(this) }) { _, e -> throw e }
        val path = jar("lib.jar", mapOf("p/A.txt" to "a")).path
        val archive = cache[path]

        assertEquals("a", archive.read("p/A.txt"))
        assertTrue(cache.isOpen(Paths.get(path)))
        val unmappedBeforeClose = unmapped
        cache.closeOpenArchives()
        assertFalse(cache.isOpen(Paths.get(path)))
        assertTrue(unmapped > unmappedBeforeClose, "closing the open archives unmaps their buffers")

        assertEquals("a", archive.read("p/A.txt"), "the archive is reopened on the next read")
        val unmappedBeforeClear = unmapped
        cache.clear()
        assertTrue(unmapped > unmappedBeforeClear, "clearing the cache unmaps the buffers of the open archives")
    }

    /** Unmaps a buffer as FastJar does on JDK 9+, or `null` if `Unsafe.invokeCleaner` is not accessible. */
    private fun unsafeUnmapper(): ((ByteBuffer) -> Unit)? {
        try {
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val invokeCleaner = unsafeClass.getMethod("invokeCleaner", ByteBuffer::class.java)
            val theUnsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            return { buffer -> invokeCleaner.invoke(theUnsafe, buffer) }
        } catch (_: Exception) {
            return null
        }
    }

    @Test
    fun archivesReadRepeatedlyStayOpenWhileManyOthersAreReadOnce() {
        val path = jar("lib.jar", mapOf("p/A.txt" to "a", "p/B.txt" to "b")).path
        val archive = archives[path]
        assertEquals("a", archive.read("p/A.txt"))
        assertEquals("a", archive.read("p/A.txt"))
        for (i in 0 until 70) {
            val other = jar("other$i.jar", mapOf("p/A.txt" to "a$i")).path
            assertEquals("a$i", archives[other].read("p/A.txt"))
        }
        // The archive can only be read without its file if it is still open.
        assumeTrue(File(path).delete())
        assertEquals("b", archive.read("p/B.txt"))
    }

    @Test
    fun concurrentReadsOfMoreArchivesThanStayOpen() {
        val jars = (0 until 80).map { i -> jar("lib$i.jar", (0 until 10).associate { "p/F$it.txt" to "$i-$it" }).path }
        val executor = Executors.newFixedThreadPool(8)
        try {
            val results = (0 until 2000).map { n ->
                executor.submit<Boolean> {
                    val i = (n * 7) % jars.size
                    if (n % 100 == 0) archives.closeOpenArchives()
                    archives[jars[i]].read("p/F${n % 10}.txt") == "$i-${n % 10}"
                }
            }
            assertTrue(results.all { it.get(1, TimeUnit.MINUTES) })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun manifestIsCached() {
        val manifest = Manifest().apply {
            mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            mainAttributes[Attributes.Name("Automatic-Module-Name")] = "auto.lib"
        }
        val path = jar("lib.jar", mapOf("p/A.txt" to "a"), manifest).path
        val archive = archives[path]
        val entry = archive.node("META-INF/MANIFEST.MF").entry!!
        val bytes = archive.contentsToByteArray(entry)
        assertTrue(String(bytes).contains("Automatic-Module-Name: auto.lib"))
        // The cached manifest is read with the central directory, not from the archive.
        assertTrue(File(path).delete())
        assertArrayEquals(bytes, archive.contentsToByteArray(entry))
    }

    @Test
    fun invalidArchiveHasNoEntries() {
        val file = File(tempDir, "broken.jar").apply { writeText("not a zip") }
        val reported = mutableListOf<Path>()
        val cache = JarArchiveCache(unmapBuffer = {}) { invalid, _ -> reported.add(invalid) }
        val archive = cache[file.path]
        assertTrue(archive.buildTree(NodeFactory).children.isEmpty())
        assertEquals(listOf(file.toPath()), reported)
    }

    @Test
    fun failedReadOfADeflatedEntryDoesNotAffectTheNextRead() {
        val first = "a".repeat(100_000)
        val second = "b".repeat(100_000)
        val file = jar("lib.jar", mapOf("p/A.txt" to first, "p/B.txt" to second))
        val archive = archives[file.path]
        val entry = archive.node("p/A.txt").entry!!

        val bytes = file.readBytes()
        // The data of the entry follows its local file header of 30 bytes, its name and its extra field.
        val headerOffset = entry.offsetInFile.toInt()
        fun unsignedShort(offset: Int) = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
        val dataOffset = headerOffset + 30 + unsignedShort(headerOffset + 26) + unsignedShort(headerOffset + 28)
        // The deflate block type is the first bits of the data; setting both bits makes it the invalid 11, so inflating fails.
        bytes[dataOffset] = (bytes[dataOffset].toInt() or 0b110).toByte()
        file.writeBytes(bytes)

        assertThrows(DataFormatException::class.java) { archive.read("p/A.txt") }
        assertEquals(second, archive.read("p/B.txt"))
    }
}
