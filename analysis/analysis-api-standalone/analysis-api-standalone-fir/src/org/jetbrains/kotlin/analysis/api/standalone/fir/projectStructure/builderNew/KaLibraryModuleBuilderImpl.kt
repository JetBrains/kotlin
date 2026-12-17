/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.util.io.URLUtil.JAR_SEPARATOR
import org.jetbrains.kotlin.analysis.api.fir.utils.LibraryUtils
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KaLibrarySourceModuleImpl
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builder.buildLibraryModule
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaLibraryModuleBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.StandaloneLibraryScopeConstructionMode
import org.jetbrains.kotlin.platform.jvm.isJvm
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/**
 * The builder keeps all library roots as [VirtualFile]s. Roots given as paths are converted when they are added.
 */
internal class KaLibraryModuleBuilderImpl(
    projectStructureBuilder: KaProjectStructureBuilderImpl,
    handle: KaModuleHandleImpl<KaLibraryModule>,
    private val name: String,
) : KaModuleBuilderBase<KaLibraryModule>(projectStructureBuilder, handle), KaLibraryModuleBuilder {
    override val debugName: String
        get() = name

    @StandaloneWorkaroundApi
    private var explicitLibraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode? = null

    @StandaloneWorkaroundApi
    override var libraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode
        get() = explicitLibraryScopeConstructionMode ?: blockDefaults.libraryScopeConstructionMode
        set(value) {
            explicitLibraryScopeConstructionMode = value
        }

    override var baseContentScope: GlobalSearchScope? = null

    private var explicitIsSdk: Boolean? = null

    override var isSdk: Boolean
        get() = explicitIsSdk ?: (jdkHome != null)
        set(value) {
            explicitIsSdk = value
        }

    /**
     * The home of the JDK added with [jdkRoot], as an absolute and normalized path.
     */
    private var jdkHome: Path? = null

    override val binaryRoots: MutableList<VirtualFile> = mutableListOf()

    private val sourceFiles: MutableList<VirtualFile> = mutableListOf()

    override fun binaryRoot(path: Path) {
        binaryRoots(listOf(path))
    }

    override fun binaryRoots(paths: Collection<Path>) {
        binaryRoots.addAll(findLibraryRoots(paths))
    }

    override fun binaryVirtualFile(file: VirtualFile) {
        binaryRoots.add(file)
    }

    override fun binaryVirtualFiles(files: Collection<VirtualFile>) {
        binaryRoots.addAll(files)
    }

    override fun jdkRoot(path: Path) {
        val normalizedHome = path.toAbsolutePath().normalize()
        val previousHome = jdkHome
        requireWithAttachment(
            previousHome == null || previousHome == normalizedHome,
            { "A library module can only contain one JDK" },
        ) {
            withEntry("module", debugName)
            withEntry("jdkHome", previousHome.toString())
            withEntry("otherJdkHome", normalizedHome.toString())
        }

        // The flag only matters for JDKs older than 9: a JDK keeps its JARs in `jre/lib`, and a JRE in `lib`.
        val isJre = !normalizedHome.resolve("jre/lib").isDirectory()
        val roots = findLibraryRoots(LibraryUtils.findClassesFromJdkHome(normalizedHome, isJre))
        requireWithAttachment(roots.isNotEmpty(), { "The JDK home of a library module contains no class roots" }) {
            withEntry("module", debugName)
            withEntry("jdkHome", normalizedHome.toString())
        }

        binaryRoots.addAll(roots)
        sourceFiles.addAll(findJdkSourceRoots(normalizedHome))
        jdkHome = normalizedHome
    }

    /**
     * Finds the source roots of the JDK at [home] in its `src.zip`: `lib/src.zip` in a modular JDK (9 or later), and `src.zip` in the home
     * of an older one. The home of an older JDK can also be given as its `jre` directory, so the archive is looked up next to it as well.
     * A JDK without `src.zip` has no sources.
     *
     * The sources of a modular JDK are grouped by module, e.g. `java.base/java/lang/Object.java`, so each module directory is a separate
     * root, in which the packages start.
     */
    private fun findJdkSourceRoots(home: Path): List<VirtualFile> {
        val candidates = buildList {
            add(home.resolve("lib/src.zip"))
            add(home.resolve("src.zip"))
            if (home.fileName?.toString() == "jre") {
                home.parent?.let { add(it.resolve("src.zip")) }
            }
        }
        val sourceArchive = candidates.firstOrNull { it.isRegularFile() } ?: return emptyList()

        // `findLibraryRoots` only opens `.jar` and `.klib` files as archives.
        val archiveRoot = StandardFileSystems.jar()
            .findFileByPath(FileUtil.toSystemIndependentName(sourceArchive.toString()) + JAR_SEPARATOR)
            ?: return emptyList()

        val moduleRoots = archiveRoot.children.filter { it.isDirectory && it.findChild("module-info.java") != null }
        return moduleRoots.ifEmpty { listOf(archiveRoot) }
    }

    override fun sourceRoot(path: Path) {
        sourceRoots(listOf(path))
    }

    override fun sourceRoots(paths: Collection<Path>) {
        sourceFiles.addAll(findLibraryRoots(paths))
    }

    override fun sourceVirtualFile(file: VirtualFile) {
        sourceFiles.add(file)
    }

    override fun sourceVirtualFiles(files: Collection<VirtualFile>) {
        sourceFiles.addAll(files)
    }

    /**
     * Finds the root virtual files of the library roots at [paths]: JARs and KLIBs in the JAR file system, JDK modules in the JRT file
     * system, and directories in the local file system. Roots which don't exist are skipped.
     */
    private fun findLibraryRoots(paths: Collection<Path>): List<VirtualFile> =
        StandaloneProjectFactory.getVirtualFilesForLibraryRoots(paths, projectStructureBuilder.coreApplicationEnvironment)

    /**
     * Creates the library module from its [binaryVirtualFiles] and, if it has [sourceVirtualFiles], the library source module paired with it. The
     * library sources share the library's dependencies, platform, and name.
     */
    @OptIn(StandaloneWorkaroundApi::class)
    override fun createModule(): KaLibraryModule {
        // The target platform is only known when the module is built, as it may be set after the JVM-only roots are added, or come from
        // the default.
        requireWithAttachment(
            jdkHome == null || targetPlatform.isJvm(),
            { "A JDK is added to a library module whose target platform isn't JVM" },
        ) {
            withEntry("module", debugName)
            withEntry("targetPlatform", targetPlatform.toString())
        }

        val project = projectStructureBuilder.project
        val librarySourcesScope = if (sourceFiles.isNotEmpty()) {
            StandaloneProjectFactory.createLibraryModuleSearchScope(
                binaryRoots = emptyList(),
                sourceFiles.distinct(),
                libraryScopeConstructionMode,
                projectStructureBuilder.coreApplicationEnvironment,
                project,
            )
        } else {
            null
        }

        return buildLibraryModule(
            regularDependencies,
            dependsOnDependencies,
            friendDependencies,
            emptyList(),
            binaryRoots,
            baseContentScope,
            libraryScopeConstructionMode,
            targetPlatform,
            name,
            isSdk,
            projectStructureBuilder.coreApplicationEnvironment,
            project,
        ) { library ->
            librarySourcesScope?.let { scope ->
                KaLibrarySourceModuleImpl(
                    regularDependencies,
                    dependsOnDependencies,
                    friendDependencies,
                    scope,
                    targetPlatform,
                    project,
                    name,
                    library,
                )
            }
        }
    }
}
