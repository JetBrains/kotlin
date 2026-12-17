/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import java.nio.file.Path

/**
 * Configures a [library module][org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule]
 * declared with [KaProjectStructureBuilder.libraryModule].
 *
 * ### Library sources
 *
 * If the library has sources (see [sourceVirtualFiles] and [sourceVirtualFiles]), a
 * [KaLibrarySourceModule][org.jetbrains.kotlin.analysis.api.projectStructure.KaLibrarySourceModule] is created for them as the library's
 * [librarySources][org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule.librarySources]. It has the same name, platform,
 * and dependencies as the library.
 *
 * ### SDKs
 *
 * An SDK, such as the JDK, is a library module whose [isSdk] is `true`. [jdkRoot] adds a JDK to the library and makes it an SDK. An SDK
 * module should only contain the roots of the SDK, so that other libraries aren't treated as a part of it.
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaLibraryModuleBuilder : KaModuleBuilder {
    /**
     * Whether the library is an [SDK][org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule.isSdk].
     *
     * If it isn't set, the library is an SDK if a JDK was added with [jdkRoot]. Set it to mark an SDK which isn't a JDK, such as
     * `android.jar`.
     */
    public var isSdk: Boolean

    /**
     * The binary roots added so far, in the order in which they were added, including the roots represented by [Path].
     */
    public val binaryRoots: List<VirtualFile>

    /**
     * Adds the binary root at [path] to the library. The root can be a JAR, a KLIB (an archive or a directory), or a directory with
     * `.class` files.
     *
     * The root is looked up immediately: JAR and KLIB archives in the JAR file system, and other paths in the local file system. A path
     * which doesn't exist is ignored.
     */
    public fun binaryRoot(path: Path)

    /**
     * Adds the binary roots at [paths] to the library. The root can be a JAR, a KLIB (an archive or a directory), or a directory with
     * `.class` files.
     *
     * The root is looked up immediately: JAR and KLIB archives in the JAR file system, and other paths in the local file system. A path
     * which doesn't exist is ignored.
     */
    public fun binaryRoots(paths: Collection<Path>)

    /**
     * Adds [file] as a binary root to the library. The root can be a JAR, a KLIB (an archive or a directory), or a directory with
     * `.class` files.
     */
    public fun binaryVirtualFile(file: VirtualFile)

    /**
     * Adds [files] as a binary roots to the library. The root can be a JAR, a KLIB (an archive or a directory), or a directory with
     * `.class` files.
     */
    public fun binaryVirtualFiles(files: Collection<VirtualFile>)

    /**
     * Adds the class roots of the JDK or JRE whose home is at [path] to the library, and makes the library an SDK (see [isSdk]): the modules
     * of a modular JDK (9 or later), or the JARs of an older one.
     *
     * The layout is detected from the directory. For a JDK older than 9, [path] can be the JDK's home, which keeps its JARs in `jre/lib`,
     * or the home of a JRE, which keeps them in `lib`. The latter includes the `jre` directory of a JDK, which is its `java.home`.
     *
     * A library can only contain one JDK. The library must have a JVM [targetPlatform], which is checked when the environment is built.
     *
     * If the JDK has sources, they are added to the library's sources (see [sourceVirtualFiles]): the `src.zip` archive in `lib` of a modular JDK,
     * or in the home of an older one. For an older JDK given as its `jre` directory, `src.zip` is looked up next to that directory.
     *
     * @throws IllegalArgumentException if [path] contains no class roots, for example, because it isn't the home of a JDK or JRE, or if
     *  the library already contains a JDK from another home.
     */
    public fun jdkRoot(path: Path)

    /**
     * Adds the root of the library's sources at [path], such as a sources JAR or a directory. The root is looked up immediately, as
     * described in [binaryVirtualFile].
     */
    public fun sourceRoot(path: Path)

    /**
     * Adds the root of the library's sources at each of the [paths], as described in [sourceVirtualFiles].
     */
    public fun sourceRoots(paths: Collection<Path>)

    /**
     * Adds [file] as a root of the library's sources, such as the root of a sources JAR in the JAR file system or a directory.
     */
    public fun sourceVirtualFile(file: VirtualFile)

    /**
     * Adds each of the [files] as a root of the library's sources, as described in [sourceVirtualFiles].
     */
    public fun sourceVirtualFiles(files: Collection<VirtualFile>)

    /**
     * The strategy which builds the content scopes of the library and its sources from their roots. If it isn't set, the module uses
     * [KaProjectStructureBuilder.defaultLibraryScopeConstructionMode].
     *
     * The option is a **workaround** for exceptional cases. See [StandaloneLibraryScopeConstructionMode] for more information.
     */
    @StandaloneWorkaroundApi
    public var libraryScopeConstructionMode: StandaloneLibraryScopeConstructionMode

    /**
     * The base content scope of the library, which replaces the scope built from its binary roots.
     */
    @KaImplementationDetail
    public var baseContentScope: GlobalSearchScope?
}
