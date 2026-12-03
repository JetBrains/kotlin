/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.projectStructure

import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.impl.file.impl.JavaFileManager
import org.jetbrains.kotlin.analysis.api.fir.utils.LibraryUtils
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.AbstractStandaloneTest
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder.compileCommonKlib
import org.jetbrains.kotlin.analysis.api.standalone.fir.test.cases.session.builder.compileToJar
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.StandaloneLibraryScopeConstructionMode
import org.jetbrains.kotlin.analysis.project.structure.builder.KaModuleContainerBuilder
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.library.components.KlibMetadataConstants.KLIB_METADATA_FILE_EXTENSION
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.resolve.jvm.KotlinCliJavaFileManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createDirectories

@OptIn(StandaloneWorkaroundApi::class)
class StandaloneLibraryModuleScopeTest : AbstractStandaloneTest() {
    override val suiteName: Path
        get() = Paths.get("projectStructure", "libraryModuleScope")

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun testLibraryModuleScopeUsesParentTraversalByDefault() {
        val libraryJar = compileToJar(testDataPath("library"), tempDir)
        val otherLibraryJar = compileToJar(testDataPath("otherLibrary"), tempDir)

        lateinit var libraryModule: KaLibraryModule

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                libraryModule = addLibraryModule(libraryJar, "library")
                addLibraryModule(otherLibraryJar, "otherLibrary")
            }
        }

        val files = collectLibraryFiles(libraryJar, otherLibraryJar, session)

        assertLibraryScope(libraryModule, "Parent-traversal library search scope", files)
    }

    @Test
    fun testLibraryModuleScopeRespectsProviderDefaultAndModuleOverride() {
        val libraryJar = compileToJar(testDataPath("library"), tempDir)
        val otherLibraryJar = compileToJar(testDataPath("otherLibrary"), tempDir)

        lateinit var inheritedModule: KaLibraryModule
        lateinit var parentTraversalModule: KaLibraryModule
        lateinit var trieModule: KaLibraryModule
        lateinit var enumerationModule: KaLibraryModule

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform

                // A provider-wide default that differs from the global default ([StandaloneLibraryScopeConstructionMode.ParentTraversal]).
                libraryScopeConstructionMode = StandaloneLibraryScopeConstructionMode.Trie

                // Inherits the provider-wide default.
                inheritedModule = addLibraryModule(libraryJar, "inherited")

                // The following modules each override the provider-wide default with a specific mode.
                parentTraversalModule =
                    addLibraryModule(libraryJar, "parentTraversalOverride", StandaloneLibraryScopeConstructionMode.ParentTraversal)
                trieModule = addLibraryModule(libraryJar, "trieOverride", StandaloneLibraryScopeConstructionMode.Trie)
                enumerationModule = addLibraryModule(libraryJar, "enumerationOverride", StandaloneLibraryScopeConstructionMode.Enumeration)

                addLibraryModule(otherLibraryJar, "otherLibrary")
            }
        }

        val files = collectLibraryFiles(libraryJar, otherLibraryJar, session)

        assertLibraryScope(inheritedModule, "Trie-based library search scope", files)
        assertLibraryScope(parentTraversalModule, "Parent-traversal library search scope", files)
        assertLibraryScope(trieModule, "Trie-based library search scope", files)
        assertLibraryScope(enumerationModule, "Enumeration-based library search scope", files)
    }

    @Test
    fun testUnpackedKlibLibraryModuleScope() {
        // An unpacked KLIB in a directory whose name ends with `klib`, like the name of a KLIB archive: `library.klib`.
        val unpackedKlib = compileCommonKlib(testDataPath("library"), tempDir)

        lateinit var libraryModule: KaLibraryModule

        buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = CommonPlatforms.defaultCommonPlatform
                libraryModule = addLibraryModule(unpackedKlib, "library")
            }
        }

        val klibRoot = getLocalVirtualFile(unpackedKlib)
        val klibFiles = LibraryUtils.getAllVirtualFilesFromRoot(klibRoot, includeRoot = true)

        Assertions.assertTrue(klibRoot.isDirectory, "The KLIB should be unpacked.")
        Assertions.assertTrue(
            klibFiles.any { it.extension == KLIB_METADATA_FILE_EXTENSION },
            "The unpacked KLIB should contain at least one metadata file.",
        )

        val nonContainedFiles = listOf(klibRoot.parent, getLocalVirtualFile(testDataPath("library").resolve("library.kt")))
        assertLibraryScope(libraryModule, "Parent-traversal library search scope", LibraryFiles(klibFiles, nonContainedFiles))
    }

    /**
     * Adds a library module with the given [binaryRoot] and [libraryName] on the provider's platform.
     *
     * @param libraryScopeConstructionMode Overrides the provider-wide [KaModuleContainerBuilder.libraryScopeConstructionMode] if
     *  specified.
     */
    private fun KaModuleContainerBuilder.addLibraryModule(
        binaryRoot: Path,
        libraryName: String,
        libraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode? = null,
    ): KaLibraryModule {
        val providerPlatform = platform
        return addModule(
            buildKtLibraryModule {
                addBinaryRoot(binaryRoot)
                platform = providerPlatform
                this.libraryName = libraryName
                libraryScopeConstructionMode?.let { this.libraryScopeConstructionMode = it }
            }
        )
    }

    /**
     * @property containedFiles The files which the library scope should contain.
     * @property nonContainedFiles The files which the library scope should *not* contain.
     */
    private class LibraryFiles(
        val containedFiles: Collection<VirtualFile>,
        val nonContainedFiles: Collection<VirtualFile>,
    )

    private fun collectLibraryFiles(
        includedLibraryJar: Path,
        excludedLibraryJar: Path,
        session: StandaloneAnalysisAPISession,
    ): LibraryFiles {
        val includedLibraryJarRoot = getJarRootVirtualFile(includedLibraryJar, session)
        val excludedLibraryJarRoot = getJarRootVirtualFile(excludedLibraryJar, session)

        val containedFiles = LibraryUtils.getAllVirtualFilesFromRoot(includedLibraryJarRoot, includeRoot = true)

        val nonContainedFiles = buildList {
            // All files of a different JAR, including its root. Both JARs are called `library.jar`, but reside in different directories.
            addAll(LibraryUtils.getAllVirtualFilesFromRoot(excludedLibraryJarRoot, includeRoot = true))

            // The JAR archive itself and the directory containing it, both in the local file system.
            add(getLocalVirtualFile(includedLibraryJar))
            add(getLocalVirtualFile(includedLibraryJar.parent))

            // A source file from which the library was compiled.
            add(getLocalVirtualFile(testDataPath("library").resolve("library.kt")))
        }

        Assertions.assertTrue(containedFiles.any { !it.isDirectory }, "The included library JAR should contain at least one file.")
        Assertions.assertTrue(
            nonContainedFiles.any { !it.isDirectory && it.url.startsWith(excludedLibraryJarRoot.url) },
            "The excluded library JAR should contain at least one file.",
        )

        return LibraryFiles(containedFiles, nonContainedFiles)
    }

    @Test
    fun testJdkModuleRootWithNonNormalizedJdkHome() {
        val session = buildJvmSession()
        val jdkHome = testJdkHome()
        val nonNormalizedJdkHome = jdkHome.resolve(".")

        Assertions.assertSame(javaBaseRoots(jdkHome, session).single(), javaBaseRoots(nonNormalizedJdkHome, session).single())
    }

    /** `lib/..` of a JDK home is removed from the text, as by the compiler. */
    @Test
    fun testJdkModuleRootWithJdkHomeWithParentSegment() {
        val session = buildJvmSession()
        val jdkHome = testJdkHome()

        Assertions.assertSame(javaBaseRoots(jdkHome, session).single(), javaBaseRoots(jdkHome.resolve("lib/.."), session).single())
    }

    @Test
    fun testDirectoryNamedLikeAClassFileIsNotAClassOfItsPackage() {
        val classes = tempDir.resolve("classes")
        classes.resolve("p/Ghost.class").createDirectories()
        Files.createFile(classes.resolve("p/Real.class"))

        val session = buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                addLibraryModule(classes, "library")
            }
        }

        val javaFileManager = session.project.getService(JavaFileManager::class.java) as KotlinCliJavaFileManager
        Assertions.assertEquals(setOf("Real"), javaFileManager.knownClassNamesInPackage(FqName("p")))
    }

    private fun buildJvmSession(): StandaloneAnalysisAPISession =
        buildStandaloneAnalysisAPISession(disposable) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
            }
        }

    private fun testJdkHome(): Path = Paths.get(System.getProperty("java.home")).toAbsolutePath().normalize()

    private fun javaBaseRoots(jdkHome: Path, session: StandaloneAnalysisAPISession): List<VirtualFile> {
        val root = Paths.get("$jdkHome!/java.base")
        return StandaloneProjectFactory.getVirtualFilesForLibraryRoots(listOf(root), session.coreApplicationEnvironment)
    }

    private fun getJarRootVirtualFile(jar: Path, session: StandaloneAnalysisAPISession): VirtualFile =
        StandaloneProjectFactory.getVirtualFilesForLibraryRoots(listOf(jar), session.coreApplicationEnvironment).single()

    private fun getLocalVirtualFile(path: Path): VirtualFile =
        StandardFileSystems.local().findFileByPath(path.toAbsolutePath().toString())
            ?: error("Cannot find a local virtual file for `$path`.")

    private fun assertLibraryScope(
        module: KaLibraryModule,
        expectedDescriptionPrefix: String,
        files: LibraryFiles,
    ) {
        val scope = module.baseContentScope
        Assertions.assertTrue(
            scope.toString().startsWith(expectedDescriptionPrefix),
            "Expected a library scope matching \"$expectedDescriptionPrefix\", but got: $scope",
        )

        for (file in files.containedFiles) {
            Assertions.assertTrue(scope.contains(file), "The scope of `${module.libraryName}` should contain `$file`.")
        }

        for (file in files.nonContainedFiles) {
            Assertions.assertFalse(scope.contains(file), "The scope of `${module.libraryName}` should not contain `$file`.")
        }
    }
}
