/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.java

import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.*
import org.jetbrains.kotlin.analysis.api.platform.caches.NullableCaffeineCache
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.baseContextModuleOrSelf
import org.jetbrains.kotlin.analysis.api.projectStructure.isDangling
import org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.KotlinStaticProjectStructureProvider
import org.jetbrains.kotlin.cli.jvm.compiler.AllJavaSourcesInProjectScope
import org.jetbrains.kotlin.cli.jvm.compiler.CliVirtualFileFinderFactory
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.virtualFile
import org.jetbrains.kotlin.cli.jvm.modules.AbstractJavaModuleResolver
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.JavaModuleGraph
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.load.java.structure.JavaAnnotation
import org.jetbrains.kotlin.load.java.structure.impl.JavaAnnotationImpl
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.VirtualFileBasedApi
import org.jetbrains.kotlin.load.java.structure.impl.convert
import org.jetbrains.kotlin.load.java.structure.impl.source.JavaElementSourceFactory
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import org.jetbrains.kotlin.resolve.jvm.modules.checkAccessibilityByVirtualFile

/**
 * Resolves Java modules for Standalone source files.
 *
 * If a source module name is shared by several source modules or is already known to [CliJavaModuleFinder], accessibility checks between
 * named modules fail open project-wide and a warning is logged. Graph-free checks involving unnamed modules remain enabled. Conflicting
 * source modules remain mapped by [KaSourceModule], so module annotations are still available through
 * [getAnnotationsForModuleOwnerOfClass].
 */
internal class StandaloneJavaModuleResolver(
    javaModuleGraph: JavaModuleGraph,
    private val javaModuleFinder: CliJavaModuleFinder,
    private val projectStructureProvider: KotlinStaticProjectStructureProvider,
    project: Project,
    fileFinderFactory: CliVirtualFileFinderFactory,
    rootRegistry: JavaRootRegistry,
) : AbstractJavaModuleResolver(javaModuleGraph, javaModuleFinder.systemModules.toList(), rootRegistry) {
    private val sourceJavaModules by lazy { createSourceJavaModules() }

    private val javaModuleByPhysicalSourceFile = NullableCaffeineCache<VirtualFile, JavaModule.Explicit> { it }

    private val psiManager = PsiManager.getInstance(project)
    private val sourceFileFinder = fileFinderFactory.create(AllJavaSourcesInProjectScope(project))
    private val classpathFinder = fileFinderFactory.create(JvmClasspath.ProjectLibraries())

    @OptIn(VirtualFileBasedApi::class)
    override fun getAnnotationsForModuleOwnerOfClass(classId: ClassId): List<JavaAnnotation>? {
        val virtualFile = sourceFileFinder
            .takeIf { sourceJavaModules.modulesByKaSourceModule.isNotEmpty() }
            ?.findSourceOrBinaryVirtualFile(classId)
            ?: classpathFinder.findSourceOrBinaryClassFile(classId)?.virtualFile
            ?: return null
        return (findJavaModule(virtualFile) as? JavaModule.Explicit)?.moduleInfo?.annotations
    }

    override fun findSourceModule(file: VirtualFile): JavaModule? {
        if (sourceJavaModules.modulesByKaSourceModule.isEmpty()) return null
        val psiFile = psiManager.findFile(file) ?: return null

        if (!psiFile.isPhysical || psiFile is KtFile && psiFile.isDangling) return findJavaModule(psiFile)
        return javaModuleByPhysicalSourceFile.get(file) { findJavaModule(psiFile) }
    }

    override fun findBinaryModule(file: VirtualFile): JavaModule? = null

    override fun checkAccessibility(
        fileFromOurModule: VirtualFile?,
        referencedFile: VirtualFile,
        referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? {
        val ourModule = fileFromOurModule?.let(::findJavaModule)
        val referencedModule = findJavaModule(referencedFile)
        // The module graph cannot distinguish or traverse conflicting modules by name, including through transitive reads. Source ownership
        // still resolves them, so fail checks between named modules open project-wide instead of using an incomplete graph.
        if (ourModule != null && referencedModule != null && sourceJavaModules.conflictingModuleNames.isNotEmpty()) return null

        if (ourModule != null && referencedModule == null) {
            if (isSystemModuleFile(referencedFile)) return null

            if (!isOwnedBySourceModule(referencedFile)) {
                // TODO(KT-91827): Preserve Standalone's fail-open behavior until Java modules are resolved for library dependencies.
                return null
            }
        }

        return checkAccessibility(
            fileFromOurModule != null,
            ourModule,
            referencedModule,
            referencedPackage,
        )
    }

    @OptIn(VirtualFileBasedApi::class)
    override fun checkAccessibility(
        fileFromOurModule: VirtualFile?,
        referencedClassFile: BinaryClassFileHandle,
        referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? =
        checkAccessibilityByVirtualFile(fileFromOurModule, referencedClassFile, referencedPackage)

    private fun createSourceJavaModules(): SourceJavaModules {
        val modulesByKaSourceModule = createJavaModulesByKaSourceModule()
        val modulesByName = modulesByKaSourceModule.values.groupBy { it.name }
        val existingModuleNames = modulesByName.keys.filterTo(mutableSetOf()) { javaModuleFinder.findModule(it) != null }

        val conflictingModulesByName = modulesByName.filterTo(linkedMapOf()) { entry ->
            entry.value.size > 1 || entry.key in existingModuleNames
        }

        registerUnambiguousSourceJavaModules(modulesByName, conflictingModulesByName.keys)
        warnAboutConflictingSourceJavaModules(conflictingModulesByName, existingModuleNames)

        return SourceJavaModules(modulesByKaSourceModule, conflictingModulesByName.keys)
    }

    private fun registerUnambiguousSourceJavaModules(
        modulesByName: Map<String, List<JavaModule.Explicit>>,
        conflictingModuleNames: Set<String>,
    ) {
        for (entry in modulesByName) {
            if (entry.key !in conflictingModuleNames) javaModuleFinder.addUserModule(entry.value.single())
        }
    }

    private fun warnAboutConflictingSourceJavaModules(
        conflictingModulesByName: Map<String, List<JavaModule.Explicit>>,
        existingModuleNames: Set<String>,
    ) {
        if (conflictingModulesByName.isEmpty()) return

        val conflicts = conflictingModulesByName.entries.joinToString(separator = "; ") { entry ->
            val systemModuleClash = if (entry.key in existingModuleNames) " (clashes with a JDK/system module)" else ""
            "${entry.key}: ${entry.value.joinToString { it.moduleInfoFile.path }}$systemModuleClash"
        }
        LOG.warn(
            "Java module accessibility checks between named modules are disabled because source Java modules conflict: $conflicts; " +
                    "rename the conflicting source modules to re-enable the checks"
        )
    }

    private fun isOwnedBySourceModule(file: VirtualFile): Boolean =
        psiManager.findFile(file)?.let(::findKaSourceModule) != null

    private fun findJavaModule(file: PsiFile): JavaModule.Explicit? {
        val sourceModule = findKaSourceModule(file) ?: return null
        return sourceJavaModules.modulesByKaSourceModule[sourceModule]
    }

    private fun findKaSourceModule(file: PsiFile): KaSourceModule? {
        return projectStructureProvider.getModule(file, null)
            .baseContextModuleOrSelf as? KaSourceModule
    }

    private fun createJavaModulesByKaSourceModule(): Map<KaSourceModule, JavaModule.Explicit> {
        return buildMap {
            for (sourceFile in projectStructureProvider.allSourceFiles) {
                val moduleDeclaration = sourceFile.findJavaModuleDeclaration() ?: continue
                val file = moduleDeclaration.containingFile
                val sourceModule = findKaSourceModule(file) ?: continue
                if (sourceModule in this) continue
                val moduleInfoFile = file.virtualFile

                put(
                    sourceModule,
                    JavaModule.Explicit(
                        createJavaModuleInfo(moduleDeclaration),
                        listOf(rootRegistry.moduleRoot(moduleInfoFile.parent, isBinary = false)),
                        moduleInfoFile
                    )
                )
            }
        }
    }

    private fun PsiFileSystemItem.findJavaModuleDeclaration(): PsiJavaModule? =
        (this as? PsiJavaFile)?.takeIf { name == PsiJavaModule.MODULE_INFO_FILE }?.moduleDeclaration

    private fun createJavaModuleInfo(moduleDeclaration: PsiJavaModule): JavaModuleInfo = JavaModuleInfo(
        moduleDeclaration.name,
        moduleDeclaration.requires.mapNotNull { statement ->
            statement.moduleName?.let { moduleName ->
                JavaModuleInfo.Requires(moduleName, statement.hasModifierProperty(PsiModifier.TRANSITIVE))
            }
        },
        moduleDeclaration.exports.mapNotNull { statement ->
            statement.packageName?.let { packageName ->
                JavaModuleInfo.Exports(FqName(packageName), statement.moduleNames)
            }
        },
        moduleDeclaration.annotations.convert { annotation ->
            JavaAnnotationImpl(
                JavaElementSourceFactory.getInstance(moduleDeclaration.project).createPsiSource(annotation)
            )
        }
    )

    private class SourceJavaModules(
        val modulesByKaSourceModule: Map<KaSourceModule, JavaModule.Explicit>,
        /**
         * Names shared by several source modules or already known to [CliJavaModuleFinder], such as a JDK system module. Source modules
         * with these names are intentionally not registered, so the module graph is incomplete.
         */
        val conflictingModuleNames: Set<String>
    )

    private companion object {
        val LOG = Logger.getInstance(StandaloneJavaModuleResolver::class.java)
    }
}
