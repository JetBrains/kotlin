/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.isFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KaScriptModuleImpl
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaLanguageVersionBuilder
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaScriptModuleBuilder
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import java.nio.file.Path

internal class KaScriptModuleBuilderImpl(
    projectStructureBuilder: KaProjectStructureBuilderImpl,
    handle: KaModuleHandleImpl<KaScriptModule>,
    private val file: KtFile,
) : KaModuleBuilderBase<KaScriptModule>(projectStructureBuilder, handle), KaScriptModuleBuilder {
    override val debugName: String
        get() = file.name

    private val languageVersionBuilder = KaLanguageVersionBuilderImpl(blockDefaults.languageVersionBuilder)

    override fun languageVersion(init: KaLanguageVersionBuilder.() -> Unit) {
        languageVersionBuilder.init()
    }

    override fun createModule(): KaScriptModule {
        return KaScriptModuleImpl(
            regularDependencies,
            dependsOnDependencies,
            friendDependencies,
            targetPlatform,
            projectStructureBuilder.project,
            file,
            languageVersionBuilder.build(),
        )
    }
}

/**
 * Finds the virtual file of the script at [path] on disk. Whether it is a script is checked by [findScriptFile].
 */
internal fun findScriptVirtualFile(path: Path): VirtualFile {
    // The path must be absolute: local virtual files are compared by their path.
    val absolutePath = path.toAbsolutePath()
    val virtualFile = VirtualFileManager.getInstance().findFileByNioPath(absolutePath)
    requireWithAttachment(virtualFile != null, { "The file of a script module doesn't exist" }) {
        withEntry("path", absolutePath.toString())
    }
    return virtualFile
}

/**
 * Finds the [KtFile] of the Kotlin script [virtualFile], which must be a file in the local file system.
 */
internal fun findScriptFile(project: Project, virtualFile: VirtualFile): KtFile {
    requireWithAttachment(
        virtualFile.isFile,
        { "The virtual file of a script module must exist and be a file, not a directory" },
    ) {
        withEntry("path", virtualFile.path)
        withEntry("fileSystem", virtualFile.fileSystem.protocol)
    }

    val file: PsiFile? = PsiManager.getInstance(project).findFile(virtualFile)
    requireWithAttachment(file is KtFile && file.isScript(), { "The file of a script module is not a Kotlin script" }) {
        withEntry("path", virtualFile.path)
        withEntry("fileType", file?.fileType?.name ?: "none")
    }
    return file
}
