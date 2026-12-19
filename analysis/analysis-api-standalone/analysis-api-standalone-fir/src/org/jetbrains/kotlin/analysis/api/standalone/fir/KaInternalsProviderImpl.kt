/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISessionBuilder
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builder.*
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew.KaModuleHandleImpl
import org.jetbrains.kotlin.analysis.api.standalone.internals.KaInternalsProvider
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaModuleHandle
import org.jetbrains.kotlin.analysis.project.structure.builder.*

@KaImplementationDetail
@Suppress("UNUSED")
internal object KaInternalsProviderImpl : KaInternalsProvider {
    override fun getStandaloneSessionBuilder(
        projectDisposable: Disposable,
        unitTestMode: Boolean,
    ): StandaloneAnalysisAPISessionBuilder {
        return StandaloneAnalysisAPISessionBuilderImpl(projectDisposable, unitTestMode)
    }

    override fun buildEnvironment(init: KaEnvironmentBuilder.() -> Unit): KaEnvironment {
        return buildEnvironmentImpl(init)
    }

    override fun <T : KaModule> createModuleHandle(): KaModuleHandle<T> {
        return KaModuleHandleImpl()
    }

    override fun getSourceModuleBuilder(
        coreApplicationEnvironment: CoreApplicationEnvironment,
        project: Project,
    ): KtSourceModuleBuilder {
        return KtSourceModuleBuilderImpl(coreApplicationEnvironment, project)
    }

    override fun getLibraryModuleBuilder(
        coreApplicationEnvironment: CoreApplicationEnvironment,
        project: Project,
    ): KtLibraryModuleBuilder {
        return KtLibraryModuleBuilderImpl(coreApplicationEnvironment, project)
    }

    override fun getSdkModuleBuilder(
        coreApplicationEnvironment: CoreApplicationEnvironment,
        project: Project,
    ): KtSdkModuleBuilder {
        return KtSdkModuleBuilderImpl(coreApplicationEnvironment, project)
    }

    override fun getLibrarySourceModuleBuilder(project: Project): KtLibrarySourceModuleBuilder {
        return KtLibrarySourceModuleBuilderImpl(project)
    }

    override fun getScriptModuleBuilder(project: Project): KtScriptModuleBuilder {
        return KtScriptModuleBuilderImpl(project)
    }
}
