/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir

import com.intellij.openapi.Disposable
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.analysis.api.fir.utils.KaFirCacheCleaner
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinAnnotationsResolverFactory
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinDeclarationProviderFactory
import org.jetbrains.kotlin.analysis.api.platform.declarations.KotlinDeclarationProviderMerger
import org.jetbrains.kotlin.analysis.api.platform.modification.KotlinModificationTrackerFactory
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinModuleMappingFileProvider
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinPackageProviderFactory
import org.jetbrains.kotlin.analysis.api.platform.packages.KotlinPackageProviderMerger
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneAnnotationsResolverFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneDeclarationProviderFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.declarations.KotlinStandaloneDeclarationProviderMerger
import org.jetbrains.kotlin.analysis.api.standalone.fir.modification.KotlinStandaloneModificationTrackerFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.packages.KotlinStandaloneModuleMappingFileProvider
import org.jetbrains.kotlin.analysis.api.standalone.fir.packages.KotlinStandalonePackageProviderFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.packages.KotlinStandalonePackageProviderMerger
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.*
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreProjectEnvironmentBase
import org.jetbrains.kotlin.cli.jvm.compiler.setupIdeaStandaloneExecution
import org.jetbrains.kotlin.psi.KtFile

/**
 * Shared implementation of [KaEnvironmentBuilderImpl] and [StandaloneAnalysisAPISessionImpl].
 */
internal abstract class KaBaseEnvironmentBuilderImpl(
    protected val projectDisposable: Disposable,
    unitTestMode: Boolean,
) {
    init {
        // We depend on swing (indirectly through PSI or something), so we want to declare headless mode,
        // to avoid accidentally starting the UI thread. But, don't set it if it was set externally.
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true")
        }
        setupIdeaStandaloneExecution()
    }

    protected val kotlinCoreProjectEnvironment: KotlinCoreProjectEnvironmentBase =
        StandaloneProjectFactory.createProjectEnvironment(projectDisposable, unitTestMode)


    private val serviceRegistrars = listOf(FirStandaloneServiceRegistrar, StandaloneSessionServiceRegistrar)

    init {
        val application = kotlinCoreProjectEnvironment.environment.application
        ApplicationServiceRegistration.registerWithCustomRegistration(application, serviceRegistrars) {
            registerApplicationServices(application, kotlinCoreProjectEnvironment.environment.parentDisposable, data = Unit)
        }
    }

    val project: Project = kotlinCoreProjectEnvironment.project

    private var isCacheCleanerEnabled = false

    fun enableCacheCleaner() {
        isCacheCleanerEnabled = true
    }

    protected open fun registerProjectServices(
        sourceKtFiles: List<KtFile>,
        libraryRoots: List<VirtualFile>,
    ) {
        val project = kotlinCoreProjectEnvironment.project
        project.apply {
            serviceRegistrars.registerProjectExtensionPoints(project, data = Unit)
            serviceRegistrars.registerProjectServices(project, data = Unit)
            serviceRegistrars.registerProjectModelServices(project, kotlinCoreProjectEnvironment.parentDisposable, data = Unit)

            registerService(KotlinModificationTrackerFactory::class.java, KotlinStandaloneModificationTrackerFactory::class.java)

            registerService(KotlinAnnotationsResolverFactory::class.java, KotlinStandaloneAnnotationsResolverFactory(this, sourceKtFiles))
            val declarationProviderFactory = KotlinStandaloneDeclarationProviderFactory(
                this,
                kotlinCoreProjectEnvironment.environment,
                sourceKtFiles,
            )
            registerService(KotlinDeclarationProviderFactory::class.java, declarationProviderFactory)
            registerService(KotlinDeclarationProviderMerger::class.java, KotlinStandaloneDeclarationProviderMerger(this))
            registerService(
                KotlinPackageProviderFactory::class.java,
                KotlinStandalonePackageProviderFactory(
                    project,
                    sourceKtFiles,
                    declarationProviderFactory,
                    libraryRoots,
                )
            )
            registerService(KotlinPackageProviderMerger::class.java, KotlinStandalonePackageProviderMerger(this))

            registerService(KotlinModuleMappingFileProvider::class.java, KotlinStandaloneModuleMappingFileProvider(libraryRoots))

            if (!isCacheCleanerEnabled) {
                project.picoContainer.unregisterComponent(KaFirCacheCleaner::class.java.name)
            }
        }
    }
}
