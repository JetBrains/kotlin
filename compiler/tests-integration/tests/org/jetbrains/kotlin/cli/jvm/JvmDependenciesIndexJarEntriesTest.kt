/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesIndexImpl
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.index.nio.JarClassFileHandle
import org.jetbrains.kotlin.cli.jvm.index.nio.JarRootEntry
import org.jetbrains.kotlin.cli.jvm.index.nio.NioRootEntryFactory
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.outputStream
import kotlin.io.path.writeBytes

/** The root entry of the [jar] archive of this cache. */
internal fun JarArchiveCache.rootEntry(jar: Path): JarRootEntry =
    JarRootEntry.build(this[jar.toAbsolutePath().normalize().toString()])

/**
 * A FastJar file system for a test, whose archives are released by [FastJarFileSystem.clearHandlersCache] after the test.
 * Skips the test if mapped buffers cannot be unmapped on this JVM: the compiler does not read jars with FastJar there.
 */
internal fun newFastJarFileSystem(): FastJarFileSystem {
    val fileSystem = FastJarFileSystem.createIfUnmappingPossible()
    assumeTrue(fileSystem != null, "mapped buffers cannot be unmapped on this JVM")
    return fileSystem!!
}

/** The FastJar file system of a test, created by [newFastJarFileSystem] on first use, so that only the tests using it need FastJar. */
internal class LazyFastJarFileSystem {
    private var created: FastJarFileSystem? = null

    val fileSystem: FastJarFileSystem
        get() = created ?: newFastJarFileSystem().also { created = it }

    /** The archives for an index over [roots]; `null` without jar roots, which then need no FastJar. */
    fun archivesFor(roots: List<JavaRoot>, rootRegistry: JavaRootRegistry): JarArchiveCache? =
        if (roots.any { rootRegistry.location(it.id).let { it is JvmRootLocation.ArchiveDirectory || it is JvmRootLocation.CtSym } }) {
            fileSystem.archives
        } else null

    fun clear() {
        created?.clearHandlersCache()
    }
}

/** Behavior of the jar entries ([JarRootEntry]) over the archives of FastJar. */
class JvmDependenciesIndexJarEntriesTest : JvmDependenciesIndexContractTestBase() {
    private val lazyFileSystem = LazyFastJarFileSystem()

    private val fileSystem: FastJarFileSystem
        get() = lazyFileSystem.fileSystem

    private val archives: JarArchiveCache
        get() = fileSystem.archives

    @AfterEach
    fun clearArchives() = lazyFileSystem.clear()

    private fun index(vararg roots: JavaRoot) = JvmDependenciesIndexImpl(roots.asList(), NioRootEntryFactory(archives, rootRegistry))

    @Test
    fun readsDeflatedAndStoredEntries() {
        val bytes = ByteArray(10_000) { (it % 7).toByte() }
        val lib = jar("lib.jar", content = mapOf("p/A.class" to bytes))
        val stored = tempDir.resolve("stored.jar").also { writeStoredJar(it, "p/B.class", bytes) }
        val index = index(lib.jarRoot(), stored.jarRoot())

        val a = index.findClassFiles(classId("p/A"), CLASS).single()
        assertInstanceOf(JarClassFileHandle::class.java, a)
        assertArrayEquals(bytes, a.readBytes())
        assertEquals(JvmClasspathRootId.of(lib), a.rootId)
        assertTrue(a.pathForDiagnostics.endsWith("lib.jar!/p/A.class"), a.pathForDiagnostics)
        assertArrayEquals(bytes, index.findClassFiles(classId("p/B"), CLASS).single().readBytes())
    }

    @Test
    fun parentDirectoriesExistWithAndWithoutTheirOwnEntries() {
        val lib = jar("lib.jar", "a/", "a/b/", "a/b/C.class", "x/y/Z.class")
        val index = index(lib.jarRoot())
        assertTrue(index.hasPackage(FqName("a.b")))
        assertTrue(index.hasPackage(FqName("x.y")))
        assertNotNull(index.findClassFiles(classId("x/y/Z"), CLASS).singleOrNull())
        val root = archives.rootEntry(lib)
        assertEquals(listOf("a", "x"), root.children.map { it.name })
        // As a FastJar virtual file, a directory with its own entry `a/b/` has an extra child with an empty name.
        val virtualDirectory = checkNotNull(fileSystem.findFileByPath("${lib.toAbsolutePath()}!/a/b"))
        assertEquals(virtualDirectory.children.map { it.name }, root.findByRelativePath("a/b")!!.children.map { it.name })
        assertEquals(listOf("C.class"), root.findByRelativePath("a/b")!!.children.filter { !it.isDirectory }.map { it.name })
    }

    @Test
    fun entriesShowTheTreeOfTheFastJarVirtualFiles() {
        val lib = jar(
            "lib.jar", "p/dir/", "p/A.class", "p/A\$1.class", "q/", "q/r/", "q/r/B.kotlin_module", "META-INF/MANIFEST.MF",
            // FastJar takes an entry without content for a directory.
            content = mapOf("p/Empty.class" to ByteArray(0)),
        )
        val virtualRoot = checkNotNull(fileSystem.findFileByPath("${lib.toAbsolutePath()}!/"))
        assertEquals(virtualRoot.describe(), archives.rootEntry(lib).describe())
    }

    @Test
    fun emptyEntryIsReadAsByTheFastJarVirtualFile() {
        val lib = jar("lib.jar", "p/A.class", content = mapOf("p/A.kotlin_metadata" to ByteArray(0)))
        val virtualFile = checkNotNull(fileSystem.findFileByPath("${lib.toAbsolutePath()}!/p/A.kotlin_metadata"))
        val entry = checkNotNull(archives.rootEntry(lib).findByRelativePath("p/A.kotlin_metadata"))
        assertTrue(entry.isDirectory, "FastJar takes an entry without content for a directory")
        assertArrayEquals(virtualFile.contentsToByteArray(), entry.toHandle(lib.jarRoot()).readBytes())
        assertEquals(0, virtualFile.contentsToByteArray().size)
    }

    @Test
    fun entriesShareTheArchiveOfTheFastJarFileSystem() {
        val lib = jar("lib.jar", content = mapOf("p/A.class" to byteArrayOf(1, 2)))
        checkNotNull(fileSystem.findFileByPath("${lib.toAbsolutePath()}!/p/A.class"))
        assertSame(archives[lib.toAbsolutePath().normalize().toString()], archives.rootEntry(lib).archive)

        val a = index(lib.jarRoot()).findClassFiles(classId("p/A"), CLASS).single()
        assertArrayEquals(byteArrayOf(1, 2), a.readBytes())
        fileSystem.cleanOpenFilesCache()
        assertArrayEquals(byteArrayOf(1, 2), a.readBytes(), "a handle reads again after FastJar closed its open archives")
    }

    @Test
    fun handleFindsSiblingFilesOnly() {
        val lib = jar("lib.jar", "p/A.class", "p/A\$1.class", "p/A\$sub/X.class")
        val a = index(lib.jarRoot()).findClassFiles(classId("p/A"), CLASS).single()
        assertEquals("A\$1.class", a.sibling("A\$1.class")?.let { "${it.nameWithoutExtension}.${it.extension}" })
        assertNull(a.sibling("A\$sub"))
        assertNull(a.sibling("a\$1.class"))
    }

    @Test
    fun handlesAreEqualByRootAndPathInTheArchive() {
        val lib = jar("lib.jar", "p/A.class")
        val first = index(lib.jarRoot()).findClassFiles(classId("p/A"), CLASS).single()
        val otherFileSystem = newFastJarFileSystem()
        try {
            val second = JvmDependenciesIndexImpl(listOf(lib.jarRoot()), NioRootEntryFactory(otherFileSystem.archives, rootRegistry))
                .findClassFiles(classId("p/A"), CLASS).single()
            assertEquals(first, second, "handles of distinct archive trees of the same jar")
            assertEquals(first.hashCode(), second.hashCode())
        } finally {
            otherFileSystem.clearHandlersCache()
        }
    }

    @Test
    fun handlesOfDifferentFilesInOneDirectoryAreNotEqual() {
        val index = index(jar("lib.jar", "p/A.class", "p/B.class").jarRoot())
        val a = index.findClassFiles(classId("p/A"), CLASS).single()
        val b = index.findClassFiles(classId("p/B"), CLASS).single()
        assertNotEquals(a, b)
    }

    @Test
    fun handlesOfSameNamedFilesInDifferentDirectoriesAreNotEqual() {
        val index = index(jar("lib.jar", "p/A.class", "q/A.class").jarRoot())
        val p = index.findClassFiles(classId("p/A"), CLASS).single()
        val q = index.findClassFiles(classId("q/A"), CLASS).single()
        assertNotEquals(p, q)
    }

    @Test
    fun unreadableArchiveHasNoEntries() {
        val broken = tempDir.resolve("broken.jar").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertTrue(archives.rootEntry(broken).children.isEmpty())
    }

    @Test
    fun readsZip64Archives() {
        val lib = tempDir.resolve("zip64.jar")
        ZipOutputStream(lib.outputStream()).use { out ->
            for (i in 0 until 70_000) {
                out.putNextEntry(ZipEntry("p/C$i.class"))
                out.write(i.toString().toByteArray())
                out.closeEntry()
            }
        }
        val index = index(lib.jarRoot())
        assertEquals("69999", String(index.findClassFiles(classId("p/C69999"), CLASS).single().readBytes()))
        var count = 0
        index.traverseFilesInPackage(FqName("p"), CLASS) { count++; true }
        assertEquals(70_000, count)
    }

    private fun writeStoredJar(path: Path, name: String, bytes: ByteArray) {
        ZipOutputStream(path.outputStream()).use { out ->
            out.putNextEntry(ZipEntry(name).apply {
                method = ZipEntry.STORED
                size = bytes.size.toLong()
                crc = CRC32().apply { update(bytes) }.value
            })
            out.write(bytes)
            out.closeEntry()
        }
    }

    /** The names of this file and the files below it, with `/` after directories, in the order of their children. */
    private fun VirtualFile.describe(): List<String> =
        listOf(name + if (isDirectory) "/" else "") + children.flatMap { child -> child.describe().map { "$name/$it" } }

    private fun JvmRootEntry.describe(): List<String> =
        listOf(name + if (isDirectory) "/" else "") + children.flatMap { child -> child.describe().map { "$name/$it" } }
}
