/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import com.intellij.testFramework.LightVirtualFile
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.localfs.KotlinLocalFileSystem
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.config.VirtualJvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.index.findVirtualFile
import org.jetbrains.kotlin.cli.jvm.index.nio.NioRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.jvm.environment.asJvmClasspathRootId
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream
import kotlin.io.path.writeText

/**
 * Roots registered by location have absolute ids, which are those of the virtual files the compiler resolves for them on request.
 */
class ClasspathRootsResolverRootIdsTest {
    private val localFileSystem = KotlinLocalFileSystem()
    private val jarFileSystem = checkNotNull(FastJarFileSystem.createIfUnmappingPossible())

    @AfterEach
    fun clearArchives() = jarFileSystem.clearHandlersCache()

    @Test
    fun testRootIdsAreThoseOfTheirVirtualFiles(@TempDir tempDir: Path) {
        val classes = tempDir.resolve("classes").createDirectories()
        val modules = tempDir.resolve("modules").createDirectories()
        val sources = tempDir.resolve("src").createDirectories()
        val javaFile = tempDir.resolve("A.java").also { it.writeText("class A {}\n") }
        val jar = tempDir.resolve("lib.jar").also { it.writeJar("p/A.class") }
        val contentRoots = listOf(
            JvmClasspathRoot(classes.toFile()),
            JvmClasspathRoot(File(tempDir.toFile(), "./classes")),
            JvmClasspathRoot(File(tempDir.toFile(), "./lib.jar")),
            JvmModulePathRoot(modules.toFile()),
            JavaSourceRoot(sources.toFile(), null),
            JavaSourceRoot(javaFile.toFile(), null),
        )
        val rootRegistry = JavaRootRegistry()

        val result = CompilerConfiguration.create().resolver(rootRegistry).convertClasspathRoots(contentRoots)

        val ids = (result.roots + result.singleJavaFileRoots).map { it.id }
        val expectedIds = listOf(
            localFileSystem.findFileByPath(classes.toFile().absolutePath),
            jarFileSystem.findFileByPath("$jar!/"),
            localFileSystem.findFileByPath(sources.toFile().absolutePath),
            localFileSystem.findFileByPath(javaFile.toFile().absolutePath),
        ).map { checkNotNull(it).asJvmClasspathRootId() }
        assertEquals(expectedIds.toSet(), ids.toSet())
        assertEquals(2, ids.count { it == expectedIds[0] })
        for (id in ids) {
            assertEquals(id, rootRegistry.virtualFile(id).asJvmClasspathRootId())
        }
        assertEquals(JvmRootLocation.LocalDirectory(classes), rootRegistry.location(expectedIds[0]))
        assertEquals(JvmRootLocation.ArchiveDirectory(jar, ""), rootRegistry.location(expectedIds[1]))
        assertEquals(JvmRootLocation.LocalFile(javaFile), rootRegistry.location(expectedIds[3]))
    }

    @Test
    fun testRootBehindSymbolicLinkAndParentSegmentIsTheOneTheFileSystemResolves(@TempDir tempDir: Path) {
        val besideLink = tempDir.resolve("classes").createDirectories()
        val behindLink = tempDir.resolve("real/classes").createDirectories()
        val link = createSymbolicLinkOrSkip(tempDir.resolve("link"), tempDir.resolve("real/child").createDirectories())
        val contentRoots = listOf(JvmClasspathRoot(besideLink.toFile()), JvmClasspathRoot(File(link.toFile(), "../classes")))
        val rootRegistry = JavaRootRegistry()

        val ids = CompilerConfiguration.create().resolver(rootRegistry).convertClasspathRoots(contentRoots).roots.map { it.id }

        assertEquals(2, ids.toSet().size, "Two directories must not share an id: $ids")
        val locations = ids.map { (rootRegistry.location(it) as JvmRootLocation.LocalDirectory).path }
        assertTrue(Files.isSameFile(besideLink, locations[0]))
        assertTrue(Files.isSameFile(behindLink, locations[1]))
        for (id in ids) {
            assertEquals(id, rootRegistry.virtualFile(id).asJvmClasspathRootId())
        }
    }

    private fun createSymbolicLinkOrSkip(link: Path, target: Path): Path {
        val created = runCatching { Files.createSymbolicLink(link, target) }
        assumeTrue(created.isSuccess, "symbolic links must be supported")
        return created.getOrThrow()
    }

    @Test
    fun testJarBehindSymbolicLinkAndParentSegmentIsTheOneTheFileSystemResolves(@TempDir tempDir: Path) {
        tempDir.resolve("lib.jar").writeJar("p/Beside.class")
        assertEquals(listOf("Real.class", "Real.class"), classesOfJarBehindSymbolicLink(tempDir))
    }

    @Test
    fun testJarBehindSymbolicLinkAndParentSegmentIsReadWithoutJarBesideTheLink(@TempDir tempDir: Path) {
        assertEquals(listOf("Real.class", "Real.class"), classesOfJarBehindSymbolicLink(tempDir))
    }

    /** The classes in `link/../lib.jar`, where `link` is `real/child`, read through VFS and NIO entries. */
    private fun classesOfJarBehindSymbolicLink(tempDir: Path): List<String> {
        tempDir.resolve("real").createDirectories().resolve("lib.jar").writeJar("p/Real.class")
        val link = createSymbolicLinkOrSkip(tempDir.resolve("link"), tempDir.resolve("real/child").createDirectories())
        val rootRegistry = JavaRootRegistry()
        val contentRoots = listOf(JvmClasspathRoot(File(link.toFile(), "../lib.jar")))

        val root = CompilerConfiguration.create().resolver(rootRegistry).convertClasspathRoots(contentRoots).roots.single()

        return listOf(rootRegistry.vfsEntries, NioRootEntryFactory(jarFileSystem.archives, rootRegistry)).map { rootEntries ->
            rootEntries.createRootEntry(root).findChild("p")?.children.orEmpty().joinToString { it.name }
        }
    }

    @Test
    fun testJavaFileOfHostIsASingleJavaFileRoot() {
        val javaFile = LightVirtualFile("A.java", "class A {}\n")
        val rootRegistry = JavaRootRegistry()
        val contentRoots = listOf(VirtualJvmClasspathRoot(javaFile, isSdkRoot = false))

        val result = CompilerConfiguration.create().resolver(rootRegistry).convertClasspathRoots(contentRoots)

        assertEquals(emptyList<JavaRoot>(), result.roots)
        assertEquals(listOf(javaFile), result.singleJavaFileRoots.map { rootRegistry.virtualFile(it) })
    }

    @Test
    fun testJavaFileInSourceJarOfHostIsASingleJavaFileRoot(@TempDir tempDir: Path) {
        val jar = tempDir.resolve("sources.jar").also { it.writeJar("p/A.java") }
        val javaFile = checkNotNull(CoreJarFileSystem().findFileByPath("$jar!/p/A.java"))
        val rootRegistry = JavaRootRegistry()
        val contentRoots = listOf(VirtualJvmClasspathRoot(javaFile, isSdkRoot = false))

        val result = CompilerConfiguration.create().resolver(rootRegistry).convertClasspathRoots(contentRoots)

        assertEquals(emptyList<JavaRoot>(), result.roots)
        assertEquals(listOf(javaFile), result.singleJavaFileRoots.map { rootRegistry.virtualFile(it) })
    }

    @Test
    fun testSingleJavaSourceIsNotOpenedWhenRootsAreConverted(@TempDir tempDir: Path) {
        val javaFile = tempDir.resolve("A.java").also { it.writeText("class A {}\n") }
        val lookups = mutableListOf<JvmRootLocation>()
        val rootRegistry = JavaRootRegistry()

        val result = CompilerConfiguration.create().resolver(rootRegistry) { lookups += it; null }
            .convertClasspathRoots(listOf(JavaSourceRoot(javaFile.toFile(), null)))

        assertEquals(1, result.singleJavaFileRoots.size)
        assertEquals(emptyList<JvmRootLocation>(), lookups)
    }

    @Test
    fun testNonExistentRootIsReportedAndSkipped(@TempDir tempDir: Path) {
        val missing = tempDir.resolve("missing").toFile()
        val configuration = CompilerConfiguration.create()

        val result = configuration.resolver(JavaRootRegistry()).convertClasspathRoots(listOf(JvmClasspathRoot(missing)))

        assertTrue(result.roots.isEmpty())
        val warnings = configuration.diagnosticsCollector.diagnostics
            .filter { it.factory == CliDiagnostics.ROOTS_RESOLUTION_WARNING }.map { (it as KtDiagnosticWithoutSource).message }
        assertEquals(listOf("Classpath entry points to a non-existent location: $missing"), warnings)
    }

    private fun CompilerConfiguration.resolver(
        rootRegistry: JavaRootRegistry,
        locationToVirtualFile: (JvmRootLocation) -> VirtualFile? = { it.findVirtualFile(localFileSystem, jarFileSystem) },
    ): ClasspathRootsResolver =
        ClasspathRootsResolver(
            this,
            additionalModules = emptyList(),
            locationToVirtualFile = locationToVirtualFile,
            javaModuleFinder = CliJavaModuleFinder(jdkHome = null, this, javaFileManager = null, jdkRelease = 8, rootRegistry),
            requireStdlibModule = false,
            outputDirectory = null,
            findClassOnClasspath = { null },
            jdkRelease = 8,
            hasKotlinSources = true,
            rootRegistry = rootRegistry,
        )

    private fun Path.writeJar(vararg entries: String) {
        ZipOutputStream(outputStream()).use { zip ->
            for (entry in entries) {
                zip.putNextEntry(ZipEntry(entry))
                zip.closeEntry()
            }
        }
    }
}
