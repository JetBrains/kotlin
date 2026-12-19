/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironment
import org.jetbrains.kotlin.analysis.api.standalone.KaEnvironmentBuilder
import org.jetbrains.kotlin.analysis.api.standalone.extensions.KaExtensionsBuilder
import org.jetbrains.kotlin.analysis.api.standalone.fir.extensions.KaExtensionsBuilderImpl
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builderNew.KaProjectStructureBuilderImpl
import org.jetbrains.kotlin.analysis.api.standalone.projectStructure.KaProjectStructureBuilder
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtFile

internal class KaEnvironmentBuilderImpl(
    projectDisposable: Disposable,
) : KaEnvironmentBuilder, KaBaseEnvironmentBuilderImpl(projectDisposable, false) {
    /**
     * All [projectStructure] calls contribute to the same project structure, so modules declared in different calls can depend on each
     * other. The defaults, such as [KaProjectStructureBuilder.defaultTargetPlatform], are reset for each call.
     */
    private val projectStructureBuilder: KaProjectStructureBuilderImpl =
        KaProjectStructureBuilderImpl(kotlinCoreProjectEnvironment.environment, kotlinCoreProjectEnvironment.project)

    override fun projectStructure(init: KaProjectStructureBuilder.() -> Unit) {
        projectStructureBuilder.blockDefaults = KaProjectStructureBuilderImpl.BlockDefaults()
        projectStructureBuilder.init()
    }

    /**
     * All [extensions] calls contribute to the same builder, so the extensions are registered in the order in which they are declared.
     */
    private val extensionsBuilder: KaExtensionsBuilderImpl = KaExtensionsBuilderImpl()

    override fun extensions(init: KaExtensionsBuilder.() -> Unit) {
        extensionsBuilder.init()
    }

    /**
     * Returns the handles declared in this builder to their initial state, so they can be declared again after a failed build.
     */
    fun resetHandles() {
        projectStructureBuilder.resetHandles()
    }


    override fun registerProjectServices(
        sourceKtFiles: List<KtFile>,
        libraryRoots: List<VirtualFile>,
    ) {
        super.registerProjectServices(sourceKtFiles, libraryRoots)
        extensionsBuilder.registerExtensions(project, projectDisposable)
    }

    fun build(): KaEnvironment {
        val project = kotlinCoreProjectEnvironment.project
        val allModules = projectStructureBuilder.build()

        // The default target platform is local to each `projectStructure` call, so the modules which the Analysis API creates on its own
        // use the default JVM platform.
        val projectStructureProvider = KotlinStandaloneProjectStructureProvider(
            JvmPlatforms.defaultJvmPlatform,
            project,
            KaModuleContainerImpl(allModules),
        )

        // All modules are registered when they are declared, including library sources, so the binary roots don't require a dependency
        // traversal.
        val libraryRoots = StandaloneProjectFactory.getBinaryRootFiles(allModules, kotlinCoreProjectEnvironment.environment)

        // The language version defaults are local to each `projectStructure` call, so the project-wide services use the latest settings.
        StandaloneProjectFactory.registerServicesForProjectEnvironment(
            kotlinCoreProjectEnvironment,
            projectStructureProvider,
            libraryRoots = libraryRoots,
        )

        val sourceKtFiles = projectStructureProvider.allSourceFiles.filterIsInstance<KtFile>()
        registerProjectServices(sourceKtFiles, libraryRoots)

        return KaEnvironmentImpl(kotlinCoreProjectEnvironment, projectDisposable, projectStructureProvider.allModules)
    }
}

/**
 * Builds a [KaEnvironment] with a project disposable owned by the environment. If building fails, the project is disposed, and the
 * declared module handles are reset.
 */
internal fun buildEnvironmentImpl(init: KaEnvironmentBuilder.() -> Unit): KaEnvironment {
    val projectDisposable = Disposer.newDisposable("KaEnvironment.project")
    var builder: KaEnvironmentBuilderImpl? = null
    try {
        builder = KaEnvironmentBuilderImpl(projectDisposable)
        builder.init()
        return builder.build()
    } catch (e: Throwable) {
        builder?.resetHandles()
        disposeProject(projectDisposable)
        throw e
    }
}
