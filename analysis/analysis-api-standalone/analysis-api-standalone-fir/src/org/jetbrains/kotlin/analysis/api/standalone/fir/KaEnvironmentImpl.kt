/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.psi.PsiFile
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreProjectEnvironmentBase

internal class KaEnvironmentImpl(
    kotlinCoreProjectEnvironment: KotlinCoreProjectEnvironmentBase,
    private val projectDisposable: Disposable,
    override val allModules: List<KaModule>,
) : KaEnvironment {
    override val project: Project = kotlinCoreProjectEnvironment.project

    override val coreApplicationEnvironment: CoreApplicationEnvironment = kotlinCoreProjectEnvironment.environment

    override val sourceModulesWithFiles: Map<KaSourceModule, List<PsiFile>> by lazy {
        allModules
            .filterIsInstance<KaSourceModule>()
            .associateWith { it.psiRoots.filterIsInstance<PsiFile>() }
    }

    override fun close() {
        disposeProject(projectDisposable)
    }
}


/**
 * Disposes the project in a write action, as disposing its `PsiManager` requires write access. The application is shared, so it may be one
 * which enforces this, such as the one of the Analysis API tests. This is the same as `disposeRootInWriteAction` in `:compiler:cli`.
 */
internal fun disposeProject(projectDisposable: Disposable) {
    val application = ApplicationManager.getApplication()
    if (application != null) {
        application.runWriteAction {
            Disposer.dispose(projectDisposable)
        }
    } else {
        Disposer.dispose(projectDisposable)
    }
}
