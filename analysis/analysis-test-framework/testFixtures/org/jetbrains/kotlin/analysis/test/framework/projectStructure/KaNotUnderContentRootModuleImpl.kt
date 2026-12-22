/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.test.framework.projectStructure

import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaPlatformInterface
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.KaModuleBase
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaNotUnderContentRootModule
import org.jetbrains.kotlin.platform.TargetPlatform

/**
 * A [KaNotUnderContentRootModule] for a single [file] without any dependencies.
 *
 * Modules for the same [file] are equal, so that the module can be created on demand.
 */
class KaNotUnderContentRootModuleImpl(
    override val name: String,
    override val file: PsiFile,
    override val targetPlatform: TargetPlatform,
) : KaModuleBase(), KaNotUnderContentRootModule {
    override val directRegularDependencies: List<KaModule> get() = emptyList()
    override val directDependsOnDependencies: List<KaModule> get() = emptyList()
    override val directFriendDependencies: List<KaModule> get() = emptyList()

    @KaPlatformInterface
    override val baseContentScope: GlobalSearchScope get() = GlobalSearchScope.fileScope(file)

    override val project: Project get() = file.project

    @KaExperimentalApi
    override val moduleDescription: String get() = "Not-under-content-root module '$name'"

    override fun equals(other: Any?): Boolean = this === other || other is KaNotUnderContentRootModuleImpl && file == other.file

    override fun hashCode(): Int = file.hashCode()
}
