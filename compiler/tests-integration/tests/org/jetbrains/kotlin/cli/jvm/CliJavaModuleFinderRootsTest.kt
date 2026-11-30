/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.CliDiagnostics
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmClasspathIndexes
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithoutSource
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.asJvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream
import kotlin.io.path.writeText

/** The JDK module roots are registered with the locations and ids their virtual files have, and are read without the VFS. */
class CliJavaModuleFinderRootsTest {
    private val testRootDisposable: Disposable = Disposer.newDisposable()

    @AfterEach
    fun tearDown() = disposeRootDisposable(testRootDisposable)

    @Test
    fun testJrtModuleRoots() {
        checkJrtModuleRoots(modularJdkHome())
    }

    /** The image is opened once for a JDK home that is not normalized: the module paths and the virtual files share its file system. */
    @Test
    fun testJrtModuleRootsWithNonNormalizedJdkHome() {
        val jdkHome = modularJdkHome()
        val roots = checkJrtModuleRoots(File(jdkHome, "./."))
        assertEquals(systemModuleRoots(jdkHome, jdkRelease = null).second, roots)
    }

    /** `link/..` of a JDK home is resolved by the file system, after following the symbolic link `link`. */
    @Test
    fun testJrtModuleRootsWithJdkHomeBehindSymbolicLinkAndParentSegment(@TempDir tempDir: Path) {
        val jdkHome = modularJdkHome()
        val link = tempDir.resolve("link")
        val linksCreated = runCatching {
            Files.createSymbolicLink(tempDir.resolve("real").createDirectories().resolve("jdk"), jdkHome.toPath())
            Files.createSymbolicLink(link, tempDir.resolve("real/child").createDirectories())
        }
        assumeTrue(linksCreated.isSuccess, "symbolic links must be supported")
        val roots = checkJrtModuleRoots(File(link.toFile(), "../jdk"))
        assertTrue(roots.any { it.id.endsWith("java.base") }, "$roots")
    }

    private fun checkJrtModuleRoots(jdkHome: File): List<JvmClasspathRootId> {
        val [registry, roots] = systemModuleRoots(jdkHome, jdkRelease = null)

        assertTrue(roots.isNotEmpty())
        for (root in roots) {
            val file = registry.virtualFile(root)
            assertTrue(registry.location(root) is JvmRootLocation.JrtModule, "$root")
            assertEquals(JvmRootLocation.of(file), registry.location(root))
            assertEquals(file.asJvmClasspathRootId(), root)
        }
        return roots
    }

    @Test
    fun testCtSymModuleRoots() {
        val [registry, roots] = systemModuleRoots(modularJdkHome(CT_SYM_RELEASE), CT_SYM_RELEASE)

        assertTrue(roots.size > 1)
        for (root in roots) {
            val location = registry.location(root)
            assertTrue(location is JvmRootLocation.CtSym && location.parts.isNotEmpty(), "$root: $location")
            assertEquals(JvmRootLocation.of(registry.virtualFile(root)), location)
        }
    }

    @Test
    fun testJrtModulesWithoutVirtualFiles() {
        checkModulesWithoutVirtualFiles(jdkRelease = null, moduleInfoFileName = "module-info.class")
    }

    @Test
    fun testCtSymModulesWithoutVirtualFiles() {
        checkModulesWithoutVirtualFiles(jdkRelease = CT_SYM_RELEASE, moduleInfoFileName = "module-info.sig")
    }

    /**
     * With NIO entries, the finder reads the system modules without asking for any [com.intellij.openapi.vfs.VirtualFile], and the
     * descriptors of the modules are found once the PSI Java view can ask for them.
     */
    private fun checkModulesWithoutVirtualFiles(jdkRelease: Int?, moduleInfoFileName: String) {
        val jdkHome = modularJdkHome(jdkRelease)
        val configuration = newConfiguration(jdkHome)
        val jarArchives = JarArchiveCache(unmapBuffer = {}) { path, e -> throw AssertionError("Invalid archive $path", e) }
        try {
            val indexes = JvmClasspathIndexes(useNioEntries = true, jarArchives, LanguageVersionSettingsImpl.DEFAULT)
            val finder = CliJavaModuleFinder(
                jdkHome, configuration, javaFileManager = null, jdkRelease, indexes.rootRegistry, indexes.rootEntryFactory,
            )
            val modules = finder.systemModules.toList()
            assertEquals(emptySet<JvmClasspathRootId>(), indexes.rootRegistry.rootsWithResolvedFiles)
            val javaBase = modules.single { it.name == "java.base" }
            assertTrue(javaBase.exports(FqName("java.lang")))
            assertFalse(javaBase.isSourceModule)
            assertEquals(jdkRelease != null, javaBase.isJdkModuleFromCtSym)
            assertTrue(modules.size > 1)

            @OptIn(CoreEnvironmentDeprecation::class)
            KotlinCoreEnvironment.create(testRootDisposable, configuration)
            for (module in modules) {
                assertEquals(moduleInfoFileName, module.moduleInfoFile.name, module.name)
                for (root in module.moduleRoots) {
                    assertEquals(JvmRootLocation.of(indexes.rootRegistry.virtualFile(root)), indexes.rootRegistry.location(root.id))
                }
            }
        } finally {
            jarArchives.clear()
        }
    }

    @Test
    fun testInvalidCtSymIsReportedWithBothEntries(@TempDir tempDir: Path) {
        val jdkHome = fakeJdkHome(tempDir) { it.writeText("not an archive") }
        assertEquals(listOf(true, true), ctSymOpenErrorsWithBothEntries(jdkHome))
    }

    @Test
    fun testCtSymWithoutReleasesIsReadable(@TempDir tempDir: Path) {
        val jdkHome = fakeJdkHome(tempDir) { ctSym ->
            ZipOutputStream(ctSym.outputStream()).use { it.putNextEntry(ZipEntry("META-INF/")) }
        }
        assertEquals(listOf(false, false), ctSymOpenErrorsWithBothEntries(jdkHome))
    }

    /** The core VFS cannot open an archive without entries, NIO entries read it as an empty root. */
    @Test
    fun testCtSymWithoutEntriesIsReadableWithNioEntries(@TempDir tempDir: Path) {
        val jdkHome = fakeJdkHome(tempDir) { ZipOutputStream(it.outputStream()).close() }
        assertEquals(false, ctSymOpenErrorsWithBothEntries(jdkHome)[1])
    }

    private fun fakeJdkHome(tempDir: Path, writeCtSym: (Path) -> Unit): File {
        val lib = tempDir.resolve("jdk/lib").createDirectories()
        writeCtSym(lib.resolve("ct.sym"))
        return lib.parent.toFile()
    }

    /** Whether `ct.sym` of [jdkHome] is reported as an archive that cannot be opened, with VFS and with NIO entries. */
    private fun ctSymOpenErrorsWithBothEntries(jdkHome: File): List<Boolean> {
        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreEnvironment.create(testRootDisposable, KotlinTestUtils.newConfiguration())
        return listOf(false, true).map { useNioEntries ->
            val configuration = newConfiguration(jdkHome)
            val jarArchives = JarArchiveCache(unmapBuffer = {}) { _, _ -> }
            try {
                val indexes = JvmClasspathIndexes(useNioEntries, jarArchives, LanguageVersionSettingsImpl.DEFAULT)
                val _ = CliJavaModuleFinder(
                    jdkHome, configuration, javaFileManager = null, CT_SYM_RELEASE, indexes.rootRegistry, indexes.rootEntryFactory,
                ).systemModules.toList()
            } finally {
                jarArchives.clear()
            }
            configuration.diagnosticsCollector.diagnostics
                .filter { it.factory == CliDiagnostics.JAVA_MODULE_RESOLUTION_ERROR }
                .any { (it as KtDiagnosticWithoutSource).message.startsWith("Can't open `ct.sym` as jar file") }
        }
    }

    /** The JDK of the test JVM; with [jdkRelease], its `ct.sym` must have that release. */
    private fun modularJdkHome(jdkRelease: Int? = null): File {
        val jdkHome = File(System.getProperty("java.home"))
        assumeTrue(File(jdkHome, "lib/modules").isFile, "the test JVM must be a full modular JDK")
        if (jdkRelease != null) {
            val code = jdkRelease.toString(36).uppercase()
            val ctSym = File(jdkHome, "lib/ct.sym")
            // The release folders of `ct.sym` are named by the codes of the releases they apply to, as `CliJavaModuleFinder` reads them.
            val hasRelease = ctSym.isFile && ZipFile(ctSym).use { zip ->
                zip.entries().asSequence().map { it.name.substringBefore('/') }.any { "-" !in it && code in it }
            }
            assumeTrue(hasRelease, "the ct.sym of the test JVM must have release $jdkRelease")
        }
        return jdkHome
    }

    private fun newConfiguration(jdkHome: File) = KotlinTestUtils.newConfiguration().apply {
        put(JVMConfigurationKeys.JDK_HOME, jdkHome)
    }

    private fun systemModuleRoots(jdkHome: File, jdkRelease: Int?): Pair<JavaRootRegistry, List<JvmClasspathRootId>> {
        val configuration = newConfiguration(jdkHome)
        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreEnvironment.create(testRootDisposable, configuration)

        val registry = JavaRootRegistry()
        val finder = CliJavaModuleFinder(jdkHome, configuration, javaFileManager = null, jdkRelease, registry)
        return registry to finder.systemModules.flatMap { it.moduleRoots }.map { it.id }.toList()
    }

    private companion object {
        /** A release below the test JDK that its `ct.sym` has as modules. */
        const val CT_SYM_RELEASE = 11
    }
}
