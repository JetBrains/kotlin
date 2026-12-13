/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.vfs.DeprecatedVirtualFileSystem
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.cli.common.localfs.KotlinLocalFileSystem
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesIndexImpl
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.VfsClassFileHandle
import org.jetbrains.kotlin.cli.jvm.index.nio.JarClassFileHandle
import org.jetbrains.kotlin.cli.jvm.index.nio.NioRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.nio.PathClassFileHandle
import org.jetbrains.kotlin.cli.jvm.index.nio.PathRootEntry
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Paths

/** Behavior of the NIO directory entries ([PathRootEntry]) under [JvmDependenciesIndexImpl] which the shared contract does not pin. */
class JvmDependenciesIndexNioEntriesTest : JvmDependenciesIndexContractTestBase() {
    private val fastJarFileSystem = LazyFastJarFileSystem()

    @AfterEach
    fun clearArchives() = fastJarFileSystem.clear()

    private fun nioIndex(vararg roots: JavaRoot) =
        JvmDependenciesIndexImpl(
            roots.asList(), NioRootEntryFactory(fastJarFileSystem.archivesFor(roots.asList(), rootRegistry), rootRegistry),
        )

    @Test
    fun directoryAndJarRootsGetNioEntries() {
        val out = dir("out", "p/A.class")
        val lib = jar("lib.jar", "q/B.class")
        val index = nioIndex(out.dirRoot(), lib.jarRoot())
        assertInstanceOf(PathClassFileHandle::class.java, index.findClassFiles(classId("p/A"), CLASS).single())
        assertInstanceOf(JarClassFileHandle::class.java, index.findClassFiles(classId("q/B"), CLASS).single())
    }

    @Test
    fun jarRootsGetVfsEntriesWithoutFastJarArchives() {
        val lib = jar("lib.jar", "q/B.class")
        val index = JvmDependenciesIndexImpl(listOf(lib.jarRoot()), NioRootEntryFactory(jarArchives = null, rootRegistry = rootRegistry))
        assertInstanceOf(VfsClassFileHandle::class.java, index.findClassFiles(classId("q/B"), CLASS).single())
    }

    @Test
    fun directoryOfAFileSystemWithoutNioPathsGetsAVfsEntryEvenWithTheFileProtocol() {
        val onDisk = dir("out", content = mapOf("p/A.class" to byteArrayOf(1)))
        val virtual = InMemoryFileSystem(StandardFileSystems.FILE_PROTOCOL)
            .directory(onDisk.pathForVfs(), mapOf("p/A.class" to byteArrayOf(2)))
        assertEquals(StandardFileSystems.FILE_PROTOCOL, virtual.fileSystem.protocol)
        assertEquals(onDisk.pathForVfs(), virtual.path)

        val handle = nioIndex(rootRegistry.javaRoot(virtual, JavaRoot.RootType.BINARY)).findClassFiles(classId("p/A"), CLASS).single()
        assertInstanceOf(VfsClassFileHandle::class.java, handle)
        assertArrayEquals(byteArrayOf(2), handle.readBytes(), "the bytes of the root's file system, not of the file at its path on disk")
    }

    @Test
    fun jarProtocolRootOutsideFastJarKeepsItsVfsEntry() {
        // As the in-memory output of the IntelliJ build (`OutputFileSystem`): the `jar` protocol, but no archive on disk.
        val inMemory = InMemoryFileSystem(StandardFileSystems.JAR_PROTOCOL)
            .directory("__in-memory__output__!/", mapOf("p/A.class" to byteArrayOf()))
        val index = JvmDependenciesIndexImpl(
            listOf(rootRegistry.javaRoot(inMemory, JavaRoot.RootType.BINARY)),
            NioRootEntryFactory(fastJarFileSystem.fileSystem.archives, rootRegistry),
        )
        val handle = index.findClassFiles(classId("p/A"), CLASS).single()
        assertInstanceOf(VfsClassFileHandle::class.java, handle)
        assertEquals("A.class", handle.fileName())
    }

    @Test
    fun namesAreMatchedCaseSensitively() {
        val out = dir("out", "p/a.class", "Q/B.class")
        val index = nioIndex(out.dirRoot())
        assertTrue(index.findClassFiles(classId("p/A"), CLASS).isEmpty())
        assertEquals("a.class", index.findClassFiles(classId("p/a"), CLASS).single().fileName())
        assertFalse(index.hasPackage(FqName("q")))
        assertTrue(index.hasPackage(FqName("Q")))
    }

    @Test
    fun directoryNamedLikeAClassWithoutClassesBelowIsNotAPackage() {
        val out = dir("out", "p/foo.class", "p/foo/readme.txt", "p/bar.class", "p/bar/baz/C.class")
        val index = nioIndex(out.dirRoot())
        assertFalse(index.hasPackage(FqName("p.foo")))
        assertEquals("foo.class", index.findClassFiles(classId("p/foo"), CLASS).single().fileName())
        assertTrue(index.hasPackage(FqName("p.bar")), "a class file anywhere below keeps the directory a package")
        assertTrue(index.hasPackage(FqName("p.bar.baz")))
        assertEquals("C.class", index.findClassFiles(classId("p/bar/baz/C"), CLASS).single().fileName())
    }

    @Test
    fun prefixedSourceRootIsFoundUnderItsPrefix() {
        val src = dir("src", "C.java", "sub/D.java")
        val index = nioIndex(src.dirRoot(JavaRoot.RootType.SOURCE, FqName("a.b")))
        assertEquals("C.java", index.findClassFiles(classId("a/b/C"), JAVA).single().fileName())
        assertEquals("D.java", index.findClassFiles(classId("a/b/sub/D"), JAVA).single().fileName())
        assertTrue(index.hasPackage(FqName("a")))
        assertFalse(index.hasPackage(FqName("sub")))
    }

    @Test
    fun handleReadsBytesAndFindsSiblingsInItsDirectory() {
        val out = dir("out", "p/A\$1.class", content = mapOf("p/A.class" to byteArrayOf(1, 2, 3)))
        val handle = nioIndex(out.dirRoot()).findClassFiles(classId("p/A"), CLASS).single()
        assertArrayEquals(byteArrayOf(1, 2, 3), handle.readBytes())
        assertEquals(JvmClasspathRootId.of(out), handle.rootId)
        assertEquals("A\$1.class", handle.sibling("A\$1.class")?.fileName())
        assertNull(handle.sibling("Missing.class"))
        assertNull(handle.sibling("a\$1.class"), "siblings are matched case-sensitively")
        assertTrue(handle.pathForDiagnostics.endsWith("A.class"))
    }

    @Test
    fun handlesAreEqualByRootAndRelativePath() {
        val out = dir("out", "p/A.class", "p/B.class")
        val first = nioIndex(out.dirRoot()).findClassFiles(classId("p/A"), CLASS).single()
        val second = nioIndex(out.dirRoot()).findClassFiles(classId("p/A"), CLASS).single()
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertNotEquals(first, nioIndex(out.dirRoot()).findClassFiles(classId("p/B"), CLASS).single())
    }

    @Test
    fun packageTraversalListsTheFilesOfAllRoots() {
        val out = dir("out", "p/A.class", "p/A.java", "p/sub/S.class")
        val lib = jar("lib.jar", "p/B.class")
        val names = mutableListOf<String>()
        nioIndex(out.dirRoot(), lib.jarRoot()).traverseFilesInPackage(FqName("p"), CLASS) { handle: BinaryClassFileHandle ->
            names += handle.fileName()
            true
        }
        assertEquals(listOf("A.class", "B.class"), names)
    }

    @Test
    fun localDirectoryFilesAreTraversedInTheOrderOfTheCompilerVfs() {
        val classNames = listOf("Z", "a", "M", "b-c", "b", "_x", "y1", "y")
        val out = dir("out", *classNames.map { "p/$it.class" }.toTypedArray())
        // The local file system of the compiler environment, which lists children sorted by name, unlike `CoreLocalFileSystem`.
        val vfsOrder = checkNotNull(KotlinLocalFileSystem().findFileByNioFile(out.resolve("p"))).children.map { it.name }
        assertEquals(classNames.map { "$it.class" }.sorted(), vfsOrder)
        assertEquals(vfsOrder, nioIndex(out.dirRoot()).files("p", CLASS).map { it.fileName() })
    }

    @Test
    fun rootWithARelativeNioPathHasTheDiagnosticPathOfItsVirtualFile() {
        val out = dir("out", "p/A.class")
        val relative = Paths.get("").toAbsolutePath().relativize(out.toAbsolutePath())
        val fileSystem = KotlinLocalFileSystem()
        val virtual = checkNotNull(fileSystem.findFileByPath(relative.toString()))
        assertFalse(checkNotNull(fileSystem.getNioPath(virtual)).isAbsolute)

        val root = rootRegistry.javaRoot(virtual, JavaRoot.RootType.BINARY)
        val nio = nioIndex(root).findClassFiles(classId("p/A"), CLASS).single()
        val vfs = JvmDependenciesIndexImpl(listOf(root), rootRegistry.vfsEntries).findClassFiles(classId("p/A"), CLASS).single()
        assertInstanceOf(PathClassFileHandle::class.java, nio)
        assertTrue(File(virtual.path).isAbsolute)
        assertEquals("${virtual.path}/p/A.class", vfs.pathForDiagnostics)
        assertEquals(vfs.pathForDiagnostics, nio.pathForDiagnostics)
    }

    @Test
    fun jrtModuleEntriesFindAndReadJdkClasses() {
        val jrt = try {
            FileSystems.getFileSystem(URI.create("jrt:/"))
        } catch (_: Exception) {
            null
        }
        assumeTrue(jrt != null, "needs a JDK with a jrt:/ file system")
        val javaBase = jrt!!.getPath("/modules/java.base")
        assumeTrue(Files.isDirectory(javaBase))

        val id = "jdk!/modules/java.base"
        val root = JavaRoot(JvmClasspathRootId(id), JavaRoot.RootType.BINARY)
        val entry = PathRootEntry.root(javaBase, id)
        val index = JvmDependenciesIndexImpl(listOf(root), JvmRootEntryFactory { entry })
        assertTrue(index.hasPackage(FqName("java.lang")))
        val objectClass = index.findClassFiles(classId("java/lang/Object"), CLASS).single()
        assertInstanceOf(PathClassFileHandle::class.java, objectClass)
        assertEquals("jdk!/modules/java.base/java/lang/Object.class", objectClass.pathForDiagnostics)
        val magic = byteArrayOf(0xCA.toByte(), 0xFE.toByte(), 0xBA.toByte(), 0xBE.toByte())
        assertArrayEquals(magic, objectClass.readBytes().copyOf(4))
        assertTrue(index.findClassFiles(classId("java/lang/object"), CLASS).isEmpty())
        assertNull(objectClass.sibling("Object\$Missing.class"))
        assertEquals("Map\$Entry.class", index.findClassFiles(classId("java/util/Map.Entry"), CLASS).single().fileName())
    }
}

/**
 * A file system with the given [protocol] whose files are in memory, as the classpath of a build tool or the output of the IntelliJ
 * build may be.
 */
private class InMemoryFileSystem(private val protocol: String) : DeprecatedVirtualFileSystem() {
    override fun getProtocol(): String = protocol
    override fun findFileByPath(path: String): VirtualFile? = null
    override fun refresh(asynchronous: Boolean) {}
    override fun refreshAndFindFileByPath(path: String): VirtualFile? = null

    /** A directory at [path] holding [files] (relative path to content). */
    fun directory(path: String, files: Map<String, ByteArray>): VirtualFile {
        val root = Node(path, parentNode = null, bytes = null)
        for (file in files) {
            val parts = file.key.split('/')
            val parent = parts.dropLast(1).fold(root) { node, name -> node.child(name, bytes = null) }
            parent.child(parts.last(), file.value)
        }
        return root
    }

    private inner class Node(
        private val nodePath: String,
        private val parentNode: Node?,
        private val bytes: ByteArray?,
    ) : LightVirtualFile(nodePath.removeSuffix("/").substringAfterLast('/')) {
        private val childNodes = LinkedHashMap<String, Node>()

        fun child(name: String, bytes: ByteArray?): Node =
            childNodes.getOrPut(name) { Node("${nodePath.removeSuffix("/")}/$name", this, bytes) }

        override fun getFileSystem(): VirtualFileSystem = this@InMemoryFileSystem
        override fun getPath(): String = nodePath
        override fun getParent(): VirtualFile? = parentNode
        override fun isDirectory(): Boolean = bytes == null
        override fun getChildren(): Array<VirtualFile> = childNodes.values.toTypedArray()
        override fun findChild(name: String): VirtualFile? = childNodes[name]
        override fun contentsToByteArray(): ByteArray = checkNotNull(bytes) { "a directory: $nodePath" }
    }
}
