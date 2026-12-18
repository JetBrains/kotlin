/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure

import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileSystemItem
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaBuiltinsModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaNotUnderContentRootModule
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinProjectStructureProvider
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KotlinProjectStructureProviderBase
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.factory.LLFirBuiltinsSessionFactory
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.serialization.deserialization.builtins.BuiltInSerializerProtocol

/**
 * A [KotlinProjectStructureProvider] with a static module structure.
 *
 * Static project structure providers may still create [KaNotUnderContentRootModule]s on the fly, because files which don't belong to any
 * of the pre-registered modules are by definition not part of the *static* module structure.
 */
@KaImplementationDetail
abstract class KotlinStaticProjectStructureProvider : KotlinProjectStructureProviderBase() {
    /**
     * All [KaModule]s registered with the project structure provider, excluding [KaNotUnderContentRootModule]s and the built-ins module.
     *
     * [allModules] may be used by other services to pre-build caches based on the full module structure.
     */
    abstract val allModules: List<KaModule>

    abstract val allSourceFiles: List<PsiFileSystemItem>

    /**
     * Returns the built-ins module that contains [file], or `null` if [file] isn't a built-in file.
     *
     * Built-in files are shared by all platforms, so their module depends on the use site: each session resolves built-ins from the
     * built-ins module of its own platform. Without a use-site module, [defaultPlatform] is used.
     */
    @OptIn(LLFirInternals::class)
    protected fun findBuiltinsModule(file: PsiFile, useSiteModule: KaModule?, defaultPlatform: TargetPlatform): KaBuiltinsModule? {
        val virtualFile = file.virtualFile ?: return null
        if (virtualFile.extension != BuiltInSerializerProtocol.BUILTINS_FILE_EXTENSION) return null

        val builtinsModule = LLFirBuiltinsSessionFactory.getInstance(file.project)
            .getBuiltinsModule(useSiteModule?.targetPlatform ?: defaultPlatform)
        return builtinsModule.takeIf { virtualFile in it.contentScope }
    }
}
