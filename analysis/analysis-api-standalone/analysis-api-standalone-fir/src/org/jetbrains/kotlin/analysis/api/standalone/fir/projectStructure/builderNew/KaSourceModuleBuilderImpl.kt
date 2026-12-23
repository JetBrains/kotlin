/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KaSourceModuleImpl
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.getFilesForAnalysis
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaLanguageVersionBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaSourceModuleBuilder
import java.nio.file.Path

internal class KaSourceModuleBuilderImpl(
    projectStructureBuilder: KaProjectStructureBuilderImpl,
    handle: KaModuleHandleImpl<KaSourceModule>,
    private val name: String,
) : KaModuleBuilderBase<KaSourceModule>(projectStructureBuilder, handle), KaSourceModuleBuilder {
    override val debugName: String
        get() = name

    private val languageVersionBuilder = KaLanguageVersionBuilderImpl(blockDefaults.languageVersionBuilder)

    override fun languageVersion(init: KaLanguageVersionBuilder.() -> Unit) {
        languageVersionBuilder.init()
    }

    override var baseContentScope: GlobalSearchScope? = null

    override val sourceRoots: MutableList<VirtualFile> = mutableListOf()

    /**
     * Adds the source files at [path] in the same way as [sourceVirtualFile]. A path which doesn't exist is ignored.
     */
    override fun sourceRoot(path: Path) {
        val virtualFile = VirtualFileManager.getInstance().findFileByNioPath(path.toAbsolutePath()) ?: return

        sourceVirtualFile(virtualFile)
    }

    override fun sourceRoots(paths: Collection<Path>) {
        paths.forEach(::sourceRoot)
    }

    override fun sourceVirtualFile(virtualFile: VirtualFile) {
        sourceRoots.addAll(virtualFile.getFilesForAnalysis())
    }

    override fun sourceVirtualFiles(virtualFiles: Collection<VirtualFile>) {
        virtualFiles.forEach(::sourceVirtualFile)
    }

    override fun createModule(): KaSourceModule {
        val project = projectStructureBuilder.project
        val virtualFiles = sourceRoots.distinct().sortedBy { it.path }
        val psiManager = PsiManager.getInstance(project)
        val psiFiles = virtualFiles.mapNotNull { psiManager.findFile(it) }
        val contentScope = baseContentScope ?: GlobalSearchScope.filesScope(project, virtualFiles)
        return KaSourceModuleImpl(
            regularDependencies,
            dependsOnDependencies,
            friendDependencies,
            contentScope,
            targetPlatform,
            project,
            name,
            languageVersionBuilder.build(),
            psiFiles,
        )
    }
}
