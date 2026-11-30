/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.mock.MockProject
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinder
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** How the default [VirtualFileFinder] of a compiler environment, [VirtualFileFinder.getInstance], is created, and which roots it sees. */
class CliVirtualFileFinderTest {
    @TempDir
    lateinit var tempDir: File

    private val disposable = Disposer.newDisposable()

    @AfterEach
    fun tearDown() {
        disposeRootDisposable(disposable)
    }

    @Test
    fun defaultFinderSeesAllClasspathRootsAndTheJdk() {
        val root = tempDir.canonicalFile
        val directory = root.resolve("classes").apply { resolve("p").mkdirs() }
        directory.resolve("p/A.class").writeBytes(byteArrayOf(1))
        val jar = root.resolve("lib.jar")
        ZipOutputStream(jar.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("q/B.class"))
            out.write(byteArrayOf(2))
            out.closeEntry()
        }
        val notOnClasspath = root.resolve("other").apply { resolve("r").mkdirs() }
        notOnClasspath.resolve("r/C.class").writeBytes(byteArrayOf(3))

        val finder = VirtualFileFinder.getInstance(environment(listOf(directory, jar)).project)

        assertEquals(directory.resolve("p/A.class").invariantSeparatorsPath, finder.findVirtualFileWithHeader(classId("p/A"))?.path)
        assertArrayEquals(byteArrayOf(1), finder.findBinaryClassBytes(classId("p/A")))
        assertEquals(jar.invariantSeparatorsPath + "!/q/B.class", finder.findVirtualFileWithHeader(classId("q/B"))?.path)
        assertArrayEquals(byteArrayOf(2), finder.findBinaryClassBytes(classId("q/B")))
        assertNotNull(finder.findVirtualFileWithHeader(classId("java/lang/Object")), "the JDK")
        assertNull(finder.findVirtualFileWithHeader(classId("r/C")), "a directory that is not on the classpath")
    }

    @Test
    fun defaultFinderIsCreatedByTheProjectOverloadOfTheFactory() {
        val forProject = NoClassesFinder()
        val project = MockProject(null, disposable)
        project.registerService(VirtualFileFinderFactory::class.java, object : VirtualFileFinderFactory {
            override fun create(scope: GlobalSearchScope): VirtualFileFinder = NoClassesFinder()
            override fun create(project: Project): VirtualFileFinder = forProject
        })

        assertSame(forProject, VirtualFileFinder.getInstance(project))
    }

    private fun environment(classpath: List<File>): KotlinCoreEnvironment {
        val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.JDK_ONLY, TestJdkKind.MOCK_JDK, classpath, emptyList())
        @OptIn(CoreEnvironmentDeprecation::class)
        return KotlinCoreEnvironment.create(disposable, configuration)
    }

    private fun classId(internalName: String): ClassId = ClassId.fromString(internalName)

    private class NoClassesFinder : VirtualFileFinder() {
        override fun findVirtualFileWithHeader(classId: ClassId): VirtualFile? = null
        override fun findSourceOrBinaryVirtualFile(classId: ClassId): VirtualFile? = null
        override fun findMetadata(classId: ClassId): InputStream? = null
        override fun findMetadataTopLevelClassesInPackage(packageFqName: FqName): Set<String>? = null
        override fun hasMetadataPackage(fqName: FqName): Boolean = false
        override fun findBuiltInsData(packageFqName: FqName): InputStream? = null
    }
}
