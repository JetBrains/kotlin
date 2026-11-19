/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmDependenciesIndexImpl
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.VfsRootEntry
import org.jetbrains.kotlin.cli.jvm.index.nio.CtSymRootEntry
import org.jetbrains.kotlin.cli.jvm.modules.CtSymDirectoryContainer
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** `ct.sym` entries ([CtSymRootEntry] over FastJar-backed jar entries). */
class JvmDependenciesIndexCtSymEntriesTest : JvmDependenciesIndexContractTestBase() {
    private val fileSystem = LazyFastJarFileSystem()

    @AfterEach
    fun clearArchives() = fileSystem.clear()

    /** A root whose entry is [entry]; the VFS file of the root only serves as its identity. */
    private fun rootWithEntry(id: String, type: JavaRoot.RootType, entry: JvmRootEntry): Pair<JavaRoot, JvmRootEntry> =
        JavaRoot(dir("vfs-${id.hashCode()}").asLocalVirtualFile(), type, id = JvmClasspathRootId(id)) to entry

    private fun index(vararg roots: Pair<JavaRoot, JvmRootEntry>): JvmDependenciesIndexImpl {
        val entries = roots.toMap()
        return JvmDependenciesIndexImpl(roots.map { it.first }, JvmRootEntryFactory { entries.getValue(it) })
    }

    private fun ctSym() = fileSystem.fileSystem.archives.rootEntry(ctSymJar())

    private fun ctSymJar() =
        jar(
            "ct.sym",
            "9/java.base/java/Top.sig",
            "9/java.base/java/lang/Object.sig",
            "9/java.base/java/lang/Object\$1.sig",
            "9/java.base/java/lang/internal/Hidden.sig",
            "9/java.base/sun/misc/Unsafe.sig",
            "A/java.base/java/lang/Record.sig",
            "A/java.base/java/lang/Object\$Nested.sig",
            "9/java.desktop/java/awt/Frame.sig",
        )

    private val javaBasePackages = mapOf("java" to false, "java.lang" to true)

    private fun ctSymIndex(id: String, parts: List<JvmRootEntry>, packages: Map<String, Boolean>, skipPackageCheck: Boolean) =
        index(rootWithEntry(id, JavaRoot.RootType.BINARY_SIG, CtSymRootEntry.root(parts, packages, skipPackageCheck)))

    @Test
    fun ctSymModuleRootMergesReleaseFoldersAndHidesNonExportedPackages() {
        val ctSym = ctSym()
        val parts = listOf(ctSym.findByRelativePath("9/java.base")!!, ctSym.findByRelativePath("A/java.base")!!)
        val index = ctSymIndex("ct.sym!/10/java.base", parts, javaBasePackages, false)

        assertTrue(index.hasPackage(FqName("java.lang")))
        val objectSig = index.findClassFiles(classId("java/lang/Object"), SIG).single()
        assertEquals(JvmClasspathRootId("ct.sym!/10/java.base"), objectSig.rootId)
        assertTrue(objectSig.pathForDiagnostics.endsWith("ct.sym!/9/java.base/java/lang/Object.sig"), objectSig.pathForDiagnostics)
        assertEquals("Object\$1.sig", objectSig.sibling("Object\$1.sig")?.fileName())
        val nested = objectSig.sibling("Object\$Nested.sig")
        assertEquals("Object\$Nested.sig", nested?.fileName(), "a nested class in another release folder, as Base64\$Encoder in ct.sym")
        assertEquals(nested, index.findClassFiles(classId("java/lang/Object.Nested"), SIG).single())
        val record = index.findClassFiles(classId("java/lang/Record"), SIG).single()
        assertEquals("Record.sig", record.fileName(), "merged from release A")

        assertTrue(index.findClassFiles(classId("java/Top"), SIG).isEmpty(), "java is not exported")
        assertFalse(index.hasPackage(FqName("java.lang.internal")))
        assertFalse(index.hasPackage(FqName("sun.misc")))
        assertTrue(index.findClassFiles(classId("java/awt/Frame"), SIG).isEmpty(), "another module")

        val names = mutableListOf<String>()
        index.traverseFilesInPackage(FqName("java.lang"), SIG) { names += it.fileName(); true }
        assertEquals(listOf("Object.sig", "Object\$1.sig", "Record.sig", "Object\$Nested.sig"), names)
    }

    @Test
    fun ctSymEntriesHaveTheTreeOfTheVfsContainer() {
        val jar = ctSymJar()
        val ctSym = fileSystem.fileSystem.archives.rootEntry(jar)
        val virtualRoot = checkNotNull(fileSystem.fileSystem.findFileByPath("${jar.toAbsolutePath()}!/"))
        for ([packages, skipPackageCheck] in listOf(javaBasePackages to false, emptyMap<String, Boolean>() to true)) {
            val releases = listOf("9", "A")
            val nio = CtSymRootEntry.root(releases.map { ctSym.findByRelativePath("$it/java.base")!! }, packages, skipPackageCheck)
            val virtualParts = releases.map { checkNotNull(virtualRoot.findFileByRelativePath("$it/java.base")) }
            val vfs = VfsRootEntry(CtSymDirectoryContainer(null, virtualParts, packages, "", "java.base", skipPackageCheck))
            assertEquals(vfs.describe(), nio.describe(), "skipPackageCheck = $skipPackageCheck")
        }
    }

    /** The paths of this entry and the entries below it, with `/` after directories, in the order of their children. */
    private fun JvmRootEntry.describe(): List<String> =
        listOf(name + if (isDirectory) "/" else "") + children.flatMap { child -> child.describe().map { "$name/$it" } }

    @Test
    fun ctSymRootWithoutPackageCheckShowsAllPackages() {
        val ctSym = ctSym()
        val parts = listOf(ctSym.findByRelativePath("9/java.base")!!)
        val index = ctSymIndex("ct.sym!/9/*", parts, emptyMap(), true)
        assertEquals("Top.sig", index.findClassFiles(classId("java/Top"), SIG).single().fileName())
        assertEquals("Unsafe.sig", index.findClassFiles(classId("sun/misc/Unsafe"), SIG).single().fileName())
        assertTrue(index.hasPackage(FqName("java.lang.internal")))
    }

    @Test
    fun ctSymRootsSharingOneArchiveHaveDistinctHandles() {
        val ctSym = ctSym()
        val parts = listOf(ctSym.findByRelativePath("9/java.base")!!)
        val first = ctSymIndex("ct.sym!/9/java.base", parts, javaBasePackages, false)
        val second = ctSymIndex("ct.sym!/10/java.base", parts, javaBasePackages, false)
        assertNotEquals(
            first.findClassFiles(classId("java/lang/Object"), SIG).single(),
            second.findClassFiles(classId("java/lang/Object"), SIG).single(),
        )
    }
}
