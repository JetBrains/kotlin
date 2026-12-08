/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import com.intellij.openapi.vfs.local.CoreLocalFileSystem
import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.outputStream

class JavaRootRegistryTest {
    @Test
    fun testUnregisteredRootIsAnError() {
        val registry = JavaRootRegistry()
        val root = JavaRoot(JvmClasspathRootId("/not/registered"), JavaRoot.RootType.BINARY)

        val exception = assertThrows<IllegalStateException> { registry.virtualFile(root) }
        assertTrue("/not/registered" in exception.message.orEmpty(), exception.message)
        assertThrows<IllegalStateException> { registry.vfsEntries.createRootEntry(root) }
    }

    @Test
    fun testRootIsKeyedByIdAndFirstRegistrationWins(@TempDir tempDir: Path) {
        val directory = tempDir.resolve("classes").createDirectories()
        val file = checkNotNull(CoreLocalFileSystem().findFileByNioFile(directory))
        val registry = JavaRootRegistry()

        val root = registry.javaRoot(file, JavaRoot.RootType.BINARY)
        registry.register(LightVirtualFile("other"), root.id)

        assertEquals(JavaRoot(JvmClasspathRootId.of(directory), JavaRoot.RootType.BINARY), root)
        assertSame(file, registry.virtualFile(root))
        assertEquals(JvmRootLocation.LocalDirectory(Paths.get(file.path)), registry.location(root.id))
    }

    @Test
    fun testVirtualFileOfRootRegisteredByLocationIsFoundOnceOnRequest(@TempDir tempDir: Path) {
        val directory = tempDir.resolve("classes").createDirectories()
        val location = JvmRootLocation.LocalDirectory(directory)
        val registry = JavaRootRegistry()
        var lookups = 0
        val id = registry.register(JvmClasspathRootId.of(directory), location) {
            lookups++
            CoreLocalFileSystem().findFileByNioFile(directory)
        }
        var missingLookups = 0
        val missing = registry.register(JvmClasspathRootId("/missing"), JvmRootLocation.LocalDirectory(Paths.get("/missing"))) {
            missingLookups++
            null
        }

        assertEquals(location, registry.location(id))
        assertEquals(0, lookups)
        assertSame(registry.virtualFile(id), registry.virtualFile(id))
        assertEquals(1, lookups)
        val exception = assertThrows<IllegalStateException> { registry.virtualFile(missing) }
        assertTrue("has no virtual file" in exception.message.orEmpty(), exception.message)
        assertNull(registry.findVirtualFile(missing))
        assertTrue(registry.vfsEntries.createRootEntry(JavaRoot(missing, JavaRoot.RootType.BINARY)).children.isEmpty())
        assertEquals(1, missingLookups)
    }

    @Test
    fun testFirstRegistrationWinsAcrossFileAndLocation(@TempDir tempDir: Path) {
        val first = tempDir.resolve("first").createDirectories()
        val second = tempDir.resolve("second").createDirectories()
        val firstFile = checkNotNull(CoreLocalFileSystem().findFileByNioFile(first))
        val registry = JavaRootRegistry()
        val byFile = JvmClasspathRootId("/by/file")
        val byLocation = JvmClasspathRootId("/by/location")

        registry.register(firstFile, byFile)
        registry.register(byFile, JvmRootLocation.LocalDirectory(second)) { error("Not the first registration") }
        registry.register(byLocation, JvmRootLocation.LocalDirectory(first)) { firstFile }
        registry.register(checkNotNull(CoreLocalFileSystem().findFileByNioFile(second)), byLocation)

        assertSame(firstFile, registry.virtualFile(byFile))
        assertEquals(JvmRootLocation.LocalDirectory(Paths.get(firstFile.path)), registry.location(byFile))
        assertSame(firstFile, registry.virtualFile(byLocation))
        assertEquals(JvmRootLocation.LocalDirectory(first), registry.location(byLocation))
    }

    @Test
    fun testLocalRootRegisteredAgainKeepsItsId(@TempDir tempDir: Path) {
        val directory = tempDir.resolve("classes").createDirectories()
        val files = List(2) { checkNotNull(CoreLocalFileSystem().findFileByNioFile(directory)) }
        val registry = JavaRootRegistry()

        val ids = files.map { registry.register(it) }

        assertEquals(List(2) { JvmClasspathRootId.of(directory) }, ids)
        assertSame(files.first(), registry.virtualFile(ids.last()))
    }

    @Test
    fun testAnotherVirtualFileOfARegisteredRootIsAnError(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("lib.jar")
        ZipOutputStream(jar.outputStream()).use { it.putNextEntry(ZipEntry("A.class")) }
        val [first, second] = List(2) {
            checkNotNull(CoreJarFileSystem().findFileByPath(jar.invariantSeparatorsPathString + "!/"))
        }
        val registry = JavaRootRegistry()

        val id = registry.register(first)
        val exception = assertThrows<IllegalStateException> { registry.register(second) }

        assertTrue(id.id in exception.message.orEmpty(), exception.message)
        assertEquals(id, registry.register(first))
        assertSame(first, registry.virtualFile(id))
    }

    @Test
    fun testFileOfRootRegisteredByLocationIsNotLookedUpOnRegistration(@TempDir tempDir: Path) {
        val directory = tempDir.resolve("classes").createDirectories()
        val registry = JavaRootRegistry()
        val id = registry.register(JvmClasspathRootId.of(directory), JvmRootLocation.LocalDirectory(directory)) {
            error("Must not be looked up")
        }
        val file = checkNotNull(CoreLocalFileSystem().findFileByNioFile(directory))

        assertEquals(id, registry.register(file))
        assertTrue(registry.rootsWithResolvedFiles.isEmpty())
    }

    @Test
    fun testInMemoryFilesAtTheSamePathAreSeparateRoots() {
        val files = List(3) { LightVirtualFile("A.java") }
        val registry = JavaRootRegistry()

        val ids = files.map { registry.register(it) }

        assertEquals(listOf("/A.java", "/A.java!/#2", "/A.java!/#3"), ids.map { it.id })
        assertEquals(files, ids.map(registry::virtualFile))
        assertEquals(ids, files.map { registry.register(it) })
    }

    @Test
    fun testInMemoryRootIsOnlyReadableThroughItsVirtualFile() {
        val registry = JavaRootRegistry()
        val root = registry.javaRoot(LightVirtualFile("A.java"), JavaRoot.RootType.SOURCE, id = JvmClasspathRootId("/memory/A.java"))

        assertEquals(JvmRootLocation.VirtualOnly, registry.location(root.id))
    }
}
