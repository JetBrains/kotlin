/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.projectStructure

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import java.nio.file.Path

/**
 * Configures a [source module][org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule]
 * declared with [KaProjectStructureBuilder.sourceModule].
 */
@KaExperimentalApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaSourceModuleBuilder : KaModuleBuilder {
    /**
     * Configures the language version settings of the module in [init]. Everything which the module doesn't set is taken from the
     * [project structure's defaults][KaProjectStructureBuilder.defaultLanguageVersion].
     *
     * [languageVersion] can be called several times. All calls configure the same settings.
     */
    public fun languageVersion(init: KaLanguageVersionBuilder.() -> Unit)

    /**
     * The source files added so far, in the order in which they were added, including the files added via [Path].
     */
    public val sourceRoots: List<VirtualFile>

    /**
     * Adds the source files at [path] to the module.
     *
     * If [path] is a directory, all `.kt`, `.kts`, and `.java` files under it are added, including the files in subdirectories. If [path]
     * is such a file itself, it is added. Other paths, including paths which don't exist, are ignored.
     *
     * The files are looked up immediately, not when the environment is built.
     */
    public fun sourceRoot(path: Path)

    /**
     * Adds the source files at [paths] to the module.
     *
     * If a path is a directory, all `.kt`, `.kts`, and `.java` files under it are added, including the files in subdirectories. If a path
     * is such a file itself, it is added. Other paths, including paths which don't exist, are ignored.
     *
     * The files are looked up immediately, not when the environment is built.
     */
    public fun sourceRoots(paths: Collection<Path>)

    /**
     * Adds [virtualFile] as a source file to the module.
     *
     * If [virtualFile] is a directory, all `.kt`, `.kts`, and `.java` files under it are added, including the files in subdirectories.
     * If [virtualFile] is such a file itself, it is added. Other paths, including paths which don't exist, are ignored.
     */
    public fun sourceVirtualFile(virtualFile: VirtualFile)

    /**
     * Adds [virtualFiles] as a source files to the module.
     *
     * If a file is a directory, all `.kt`, `.kts`, and `.java` files under it are added, including the files in subdirectories.
     * If a file is such a file itself, it is added. Other paths, including paths which don't exist, are ignored.
     */
    public fun sourceVirtualFiles(virtualFiles: Collection<VirtualFile>)

    /**
     * The base content scope of the module, which replaces the default scope. By default, the scope consists of exactly the module's
     * source files.
     */
    @KaImplementationDetail
    public var baseContentScope: GlobalSearchScope?
}
