/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.framework.services

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileSystemItem
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.asDebugString
import org.jetbrains.kotlin.analysis.api.projectStructure.KaBuiltinsModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaNotUnderContentRootModule
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KotlinStaticProjectStructureProvider
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KaNotUnderContentRootModuleImpl
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModuleStructure
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.psi.psiUtil.contains
import org.jetbrains.kotlin.serialization.deserialization.builtins.BuiltInSerializerProtocol
import org.jetbrains.kotlin.utils.KotlinExceptionWithAttachments

class KotlinTestProjectStructureProvider(
    override val globalLanguageVersionSettings: LanguageVersionSettings,
    private val builtinsModule: KaBuiltinsModule,
    private val ktTestModuleStructure: KtTestModuleStructure,
) : KotlinStaticProjectStructureProvider() {
    override fun getNotUnderContentRootModule(project: Project): KaNotUnderContentRootModule {
        error("Not-under content root modules must be initialized explicitly in tests")
    }

    override fun getModule(element: PsiElement, useSiteModule: KaModule?): KaModule {
        val containingFile = element.containingFile
        val virtualFile = containingFile.virtualFile

        if (virtualFile != null) {
            if (
                virtualFile.extension == BuiltInSerializerProtocol.BUILTINS_FILE_EXTENSION &&
                virtualFile in builtinsModule.contentScope
            ) {
                return builtinsModule
            }

            findBinaryModule(containingFile, virtualFile)?.let { return it }
        }

        computeSpecialModule(containingFile)?.let { return it }

        // If the module cannot be found, in contrast to `KotlinStandaloneProjectStructureProvider`, we throw an exception instead of
        // returning a not-under-content-root module to make the absence explicit and clear in tests.
        return ktTestModuleStructure.mainModules.firstOrNull { module ->
            element in module.ktModule.contentScope
        }?.ktModule
            ?: throw KotlinExceptionWithAttachments("Cannot find KaModule; see the attachment for more details.")
                .withAttachment(
                    virtualFile?.path ?: containingFile.name,
                    allModules.joinToString(separator = System.lineSeparator()) { it.asDebugString() }
                )
    }

    /**
     * Finds the binary module for [file], or creates a not-under-content-root module if the file is part of a library, but excluded from
     * its content scope. Production platforms treat such files in the same way.
     *
     * The content scopes of all binary modules have to be checked first: A file excluded from one module may be part of another module's
     * content scope. Also, a content scope may contain files outside the base content scope due to enlargement scopes.
     */
    private fun findBinaryModule(file: PsiFile, virtualFile: VirtualFile): KaModule? {
        val binaryModules = ktTestModuleStructure.binaryModules
        binaryModules.firstOrNull { virtualFile in it.contentScope }?.let { return it }

        val excludingModule = binaryModules.firstOrNull { virtualFile in it.baseContentScope } ?: return null
        return KaNotUnderContentRootModuleImpl("excluded library file", file, excludingModule.targetPlatform)
    }

    override fun getImplementingModules(module: KaModule): List<KaModule> {
        return ktTestModuleStructure.mainAndBinaryKtModules.filter { module in it.directDependsOnDependencies }
    }

    override val allModules: List<KaModule> = ktTestModuleStructure.mainAndBinaryKtModules

    override val allSourceFiles: List<PsiFileSystemItem> = ktTestModuleStructure.allSourceFiles
}
