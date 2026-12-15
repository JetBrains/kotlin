/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.openapi.vfs.VirtualFileSystem
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import com.intellij.openapi.vfs.local.CoreLocalFileSystem
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.findVirtualFile
import org.jetbrains.kotlin.cli.jvm.index.nio.NioRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.putJavaModuleInfoSourceReader
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.ClassIdToJavaClass
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

/**
 * `cli-base` cannot parse `module-info.java` itself, so [ClasspathRootsResolver] reads it through the
 * [org.jetbrains.kotlin.cli.jvm.modules.javaModuleInfoSourceReader] of the configuration.
 *
 * The JDK is left out (`jdkHome = null`, `-Xjdk-release 8`): only the roots of the test are resolved. The module finder reports that as
 * a `JAVA_MODULE_RESOLUTION_ERROR`, which the tests ignore.
 */
class ClasspathRootsResolverModuleInfoTest {

    @Test
    fun testMissingReaderIsAnError(@TempDir tempDir: Path) {
        val sourceRoot = tempDir.writeModuleInfo()
        val configuration = CompilerConfiguration.create()

        val result = configuration.resolver(findClassOnClasspath = { null }).convertClasspathRoots(sourceRoot.asSourceRoots())

        assertEquals(
            listOf(CliDiagnostics.CLASSPATH_RESOLUTION_ERROR),
            configuration.diagnosticsCollector.diagnostics.map { it.factory }
                .filter { it == CliDiagnostics.CLASSPATH_RESOLUTION_ERROR || it == CliDiagnostics.CLASSPATH_RESOLUTION_WARNING },
            "a module-info.java without a configured reader is reported as an error",
        )
        assertTrue(result.modules.isEmpty(), "the source root does not become a module")
    }

    @Test
    fun testReaderMustNotSearchClasspathWhileRootsAreComputed(@TempDir tempDir: Path) {
        val sourceRoot = tempDir.writeModuleInfo()
        val configuration = CompilerConfiguration.create()
        configuration.putJavaModuleInfoSourceReader { _, findClassOnClasspath ->
            findClassOnClasspath(ClassId.topLevel(FqName("org.jspecify.annotations.NullMarked")))
            null
        }

        val exception = assertThrows<IllegalStateException> {
            configuration.resolver(findClassOnClasspath = { null }).convertClasspathRoots(sourceRoot.asSourceRoots())
        }
        assertTrue("while its roots are computed" in exception.message.orEmpty(), exception.message)
    }

    @Test
    fun testModuleInfoIsReadThroughRootEntries(@TempDir tempDir: Path) {
        val sourceRoot = tempDir.writeModuleInfo()
        val configuration = CompilerConfiguration.create()
        val texts = mutableListOf<String>()
        configuration.putJavaModuleInfoSourceReader { text, _ ->
            texts += text.toString()
            JavaModuleInfo("m", emptyList(), emptyList(), emptyList())
        }
        val rootRegistry = JavaRootRegistry()
        val nioEntries = NioRootEntryFactory(jarArchives = null, rootRegistry)
        val entryRoots = mutableListOf<JavaRoot>()
        val rootEntries = JvmRootEntryFactory { root -> entryRoots += root; nioEntries.createRootEntry(root) }

        val result = configuration.resolver(findClassOnClasspath = { null }, rootRegistry = rootRegistry, rootEntries = rootEntries)
            .convertClasspathRoots(sourceRoot.asSourceRoots())

        assertEquals(listOf("module m { }\n"), texts)
        assertEquals(listOf(JvmClasspathRootId.of(sourceRoot)), entryRoots.map { it.id }, "the source root is read through its entry")
        assertEquals(listOf("m"), result.modules.map { it.name })
        assertEquals(
            sourceRoot.resolve("module-info.java").toString(),
            (result.modules.single() as JavaModule.Explicit).moduleInfoFile.path,
            "the module keeps the virtual file of its descriptor",
        )
    }

    @Test
    fun testOutputDirectoryOnClasspathIsARootOfTheSourceModule(@TempDir tempDir: Path) {
        val sourceRoot = tempDir.writeModuleInfo()
        val outputDirectory = tempDir.resolve("out").createDirectories()
        val configuration = CompilerConfiguration.create()
        configuration.putJavaModuleInfoSourceReader { _, _ -> JavaModuleInfo("m", emptyList(), emptyList(), emptyList()) }

        val result = configuration.resolver(findClassOnClasspath = { null }, outputDirectory = JvmClasspathRootId.of(outputDirectory))
            .convertClasspathRoots(sourceRoot.asSourceRoots() + JvmClasspathRoot(outputDirectory.toFile()))

        assertEquals(
            listOf(JvmClasspathRootId.of(sourceRoot) to false, JvmClasspathRootId.of(outputDirectory) to true),
            result.modules.single().moduleRoots.map { it.id to it.isBinary },
        )
    }

    @Test
    fun testSingleJavaFileRootsAreReturnedSeparately(@TempDir tempDir: Path) {
        val sourceDirectory = tempDir.resolve("src").createDirectories()
        val javaFile = tempDir.resolve("A.java").also { it.writeText("class A {}\n") }
        val configuration = CompilerConfiguration.create()

        val result = configuration.resolver(findClassOnClasspath = { null })
            .convertClasspathRoots(listOf(JavaSourceRoot(sourceDirectory.toFile(), null), JavaSourceRoot(javaFile.toFile(), null)))

        assertEquals(listOf(JvmClasspathRootId.of(sourceDirectory)), result.roots.map { it.id })
        assertEquals(listOf(JvmClasspathRootId.of(javaFile)), result.singleJavaFileRoots.map { it.id })
    }

    @Test
    fun testModulePathJarIsReadWithoutVirtualFiles(@TempDir tempDir: Path) {
        checkModulePathJarIsReadWithoutVirtualFiles(tempDir, "module-info.class", manifest = null)
    }

    @Test
    fun testMultiReleaseModulePathJarIsReadWithoutVirtualFiles(@TempDir tempDir: Path) {
        checkModulePathJarIsReadWithoutVirtualFiles(
            tempDir, "META-INF/versions/9/module-info.class", manifest = "Manifest-Version: 1.0\nMulti-Release: true\n",
        )
    }

    private fun checkModulePathJarIsReadWithoutVirtualFiles(tempDir: Path, moduleInfoPath: String, manifest: String?) {
        val jarFileSystem = checkNotNull(FastJarFileSystem.createIfUnmappingPossible())
        try {
            val jar = tempDir.writeModularJar(moduleInfoPath, manifest)
            val rootRegistry = JavaRootRegistry()

            val result = CompilerConfiguration.create().resolver(
                findClassOnClasspath = { null },
                rootRegistry = rootRegistry,
                rootEntries = NioRootEntryFactory(jarFileSystem.archives, rootRegistry),
                jarFileSystem = jarFileSystem,
            ).convertClasspathRoots(listOf(JvmModulePathRoot(jar.toFile())))

            val module = result.modules.single() as JavaModule.Explicit
            assertEquals("m", module.name)
            assertFalse(module.isSourceModule)
            assertFalse(jarFileSystem.hasHandler(jar), "the descriptor is read through the NIO entries of the jar")
            assertEquals(jarFileSystem.findFileByPath("$jar!/$moduleInfoPath"), module.moduleInfoFile)
        } finally {
            jarFileSystem.clearHandlersCache()
        }
    }

    private fun CompilerConfiguration.resolver(
        findClassOnClasspath: ClassIdToJavaClass,
        outputDirectory: JvmClasspathRootId? = null,
        rootRegistry: JavaRootRegistry = JavaRootRegistry(),
        rootEntries: JvmRootEntryFactory = rootRegistry.vfsEntries,
        jarFileSystem: VirtualFileSystem = CoreJarFileSystem(),
    ): ClasspathRootsResolver {
        val localFileSystem = CoreLocalFileSystem()
        return ClasspathRootsResolver(
            this,
            additionalModules = emptyList(),
            locationToVirtualFile = { it.findVirtualFile(localFileSystem, jarFileSystem) },
            javaModuleFinder = CliJavaModuleFinder(jdkHome = null, this, findClassOnClasspath = null, jdkRelease = 8, rootRegistry),
            requireStdlibModule = false,
            outputDirectory = outputDirectory,
            findClassOnClasspath = findClassOnClasspath,
            jdkRelease = 8,
            hasKotlinSources = true,
            rootRegistry = rootRegistry,
            rootEntries = rootEntries,
        )
    }

    private fun Path.writeModuleInfo(): Path {
        val sourceRoot = resolve("src").createDirectories()
        sourceRoot.resolve("module-info.java").writeText("module m { }\n")
        return sourceRoot
    }

    private fun Path.asSourceRoots(): List<ContentRoot> = listOf(JavaSourceRoot(toFile(), packagePrefix = null))

    private fun Path.writeModularJar(moduleInfoPath: String, manifest: String?): Path {
        val source = resolve("module-src").createDirectories().resolve("module-info.java").apply { writeText("module m { }\n") }
        val classes = resolve("module-classes").createDirectories()
        assertEquals(
            0,
            ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "9", "-d", classes.toString(), source.toString()),
        )
        return resolve("m.jar").also { jar ->
            ZipOutputStream(jar.outputStream()).use { zip ->
                if (manifest != null) {
                    zip.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                    zip.write(manifest.toByteArray())
                }
                zip.putNextEntry(ZipEntry(moduleInfoPath))
                zip.write(classes.resolve("module-info.class").readBytes())
            }
        }
    }
}
