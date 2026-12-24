/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir

import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFileSystemItem
import com.intellij.psi.PsiJavaFile
import org.jetbrains.kotlin.analysis.api.platform.projectStructure.asDebugString
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaNotUnderContentRootModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.allDirectDependencies
import org.jetbrains.kotlin.analysis.api.projectStructure.isResolvable
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KotlinStaticProjectStructureProvider
import org.jetbrains.kotlin.analysis.project.structure.builder.KaModuleContainer
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KaNotUnderContentRootModuleImpl
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.StandaloneProjectFactory.findJvmRootsForJavaFiles
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.utils.KotlinExceptionWithAttachments

internal class KotlinStandaloneProjectStructureProvider(
    private val platform: TargetPlatform,
    private val project: Project,
    private val moduleContainer: KaModuleContainer,
) : KotlinStaticProjectStructureProvider() {
    private val ktNotUnderContentRootModuleWithoutPsiFile by lazy {
        KaNotUnderContentRootModuleImpl(
            name = "unnamed-outside-content-root",
            moduleDescription = "Standalone not-under-content-root module without a PSI file.",
            targetPlatform = platform,
            project = project,
        )
    }

    override fun getNotUnderContentRootModule(project: Project): KaNotUnderContentRootModule {
        return ktNotUnderContentRootModuleWithoutPsiFile
    }

    override fun getModule(element: PsiElement, useSiteModule: KaModule?): KaModule {
        val containingFile = element.containingFile
            ?: return ktNotUnderContentRootModuleWithoutPsiFile

        findBuiltinsModule(containingFile, useSiteModule, platform)?.let { return it }

        computeSpecialModule(containingFile)?.let { return it }

        val virtualFile = containingFile.virtualFile
            ?: throw KotlinExceptionWithAttachments("Cannot find a KaModule for a non-physical file")
                .withPsiAttachment("containingFile", containingFile)
                .withAttachment("useSiteModule", useSiteModule?.asDebugString())

        return allModules
            .firstOrNull { module -> virtualFile in module.contentScope }
            ?: findUnregisteredDependency(virtualFile, useSiteModule)
            ?: KaNotUnderContentRootModuleImpl(
                file = containingFile,
                name = "unnamed-outside-content-root",
                moduleDescription = "Standalone not-under-content-root module with a PSI file.",
                targetPlatform = platform,
                project = project,
            )
    }

    /**
     * Finds the module of [virtualFile] among the dependencies of the registered modules that aren't registered themselves.
     *
     * A workaround for the module builders, which allow registering a module without registering its dependencies, even though
     * registering only the source modules is documented as enough. The new Standalone DSL will likely require the dependencies
     * of a registered module to be registered as well, making this method unnecessary.
     *
     * Several such modules can contain the same library file, so the dependencies of [useSiteModule] come first.
     * The registered modules among the dependencies of [useSiteModule] don't contain [virtualFile], because [getModule] checks them before.
     * Modules that aren't [resolvable][isResolvable], such as fallback dependencies, are never the module of a file.
     */
    private fun findUnregisteredDependency(virtualFile: VirtualFile, useSiteModule: KaModule?): KaModule? {
        val useSiteDependencies = useSiteModule?.let { transitiveDependencies(listOf(it)) }.orEmpty()
        return (useSiteDependencies + unregisteredDependencies).firstOrNull { module ->
            module.isResolvable && virtualFile in module.contentScope
        }
    }

    /**
     * The transitive dependencies of the registered modules that aren't registered themselves, the nearest first.
     */
    private val unregisteredDependencies: List<KaModule> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val registeredModules = allModules.toHashSet()
        transitiveDependencies(allModules).filter { it !in registeredModules }.toList()
    }

    /**
     * The transitive dependencies of [modules] in breadth-first order, without [modules] themselves.
     */
    private fun transitiveDependencies(modules: List<KaModule>): Sequence<KaModule> = sequence {
        val visited = modules.toHashSet()
        val queue = ArrayDeque(modules)
        while (queue.isNotEmpty()) {
            for (dependency in queue.removeFirst().allDirectDependencies()) {
                if (visited.add(dependency)) {
                    yield(dependency)
                    queue.addLast(dependency)
                }
            }
        }
    }

    override fun getImplementingModules(module: KaModule): List<KaModule> {
        return allModules.filter { module in it.directDependsOnDependencies }
    }

    internal val binaryModules: List<KaLibraryModule> by lazy {
        allModules
            .flatMap { it.allDirectDependencies() }
            .filterIsInstance<KaLibraryModule>()
    }

    override val allModules: List<KaModule>
        get() = moduleContainer.allModules

    override val allSourceFiles: List<PsiFileSystemItem> by lazy {
        buildList {
            val files = allModules.mapNotNull { (it as? KaSourceModule)?.psiRoots }.flatten()
            addAll(files)
            addAll(findJvmRootsForJavaFiles(files.filterIsInstance<PsiJavaFile>()))
        }
    }
}
