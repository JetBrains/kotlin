/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.modules

import com.intellij.ide.highlighter.JavaClassFileType
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver

/**
 * Handles system modules and common accessibility checks for Java module resolvers.
 *
 * [findSourceModule] and [findBinaryModule] resolve non-system files. JRT and `.sig` files are handled before these hooks
 * are called.
 */
abstract class AbstractJavaModuleResolver(
    private val moduleGraph: JavaModuleGraph,
    private val systemModules: List<JavaModule.Explicit>,
    protected val rootRegistry: JavaRootRegistry,
    private val access: JavaModuleAccess = JavaModuleAccess.EMPTY,
) : JavaModuleResolver {
    protected abstract fun findSourceModule(file: VirtualFile): JavaModule?

    protected abstract fun findBinaryModule(file: VirtualFile): JavaModule?

    protected fun findJavaModule(file: VirtualFile): JavaModule? {
        findSystemModule(file)?.let { return it }

        return when (file.fileType) {
            KotlinFileType.INSTANCE, JavaFileType.INSTANCE -> findSourceModule(file)
            JavaClassFileType.INSTANCE -> findBinaryModule(file)
            else -> null
        }
    }

    protected fun findSystemModule(file: VirtualFile): JavaModule.Explicit? {
        if (!isSystemModuleFile(file)) return null
        return systemModules.firstOrNull { module -> file in module }
    }

    protected fun findSystemModule(rootId: JvmClasspathRootId): JavaModule.Explicit? =
        systemModules.firstOrNull { module -> module.moduleRoots.any { root -> root.isBinary && root.id == rootId } }

    protected fun isSystemModuleFile(file: VirtualFile): Boolean =
        file.fileSystem.protocol == StandardFileSystems.JRT_PROTOCOL || file.extension == "sig"

    protected operator fun JavaModule.contains(file: VirtualFile): Boolean =
        moduleRoots.any { root ->
            root.isBinary && rootRegistry.findVirtualFile(root.id)?.let { VfsUtilCore.isAncestor(it, file, false) } == true
        }

    override fun checkAccessibility(
        fileFromOurModule: VirtualFile?, referencedFile: VirtualFile, referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? = checkAccessibility(
        fileFromOurModule != null,
        fileFromOurModule?.let(this::findJavaModule),
        findJavaModule(referencedFile),
        referencedPackage,
    )

    protected fun checkAccessibility(
        hasFileFromOurModule: Boolean,
        ourModule: JavaModule?,
        theirModule: JavaModule?,
        referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? {
        if (ourModule?.name == theirModule?.name) return null

        if (theirModule == null) {
            // An automatic module reads the unnamed module, which matters for an automatic module patched with sources.
            if (ourModule is JavaModule.Automatic) return null
            if (ourModule != null && moduleGraph.readsAdditionally(access, ourModule.name, ALL_UNNAMED)) return null
            return JavaModuleResolver.AccessError.ModuleDoesNotReadUnnamedModule
        }

        // For javac, a module read from the classpath is in the unnamed module, which exports all its packages.
        if (ourModule != null && theirModule.name in access.modulesFromClasspath &&
            moduleGraph.readsAdditionally(access, ourModule.name, ALL_UNNAMED)
        ) {
            return null
        }

        if (ourModule != null && !moduleGraph.reads(ourModule.name, theirModule.name) &&
            !moduleGraph.readsAdditionally(access, ourModule.name, theirModule.name)
        ) {
            return JavaModuleResolver.AccessError.ModuleDoesNotReadModule(theirModule.name)
        }

        val fqName = referencedPackage ?: return null
        // Without a file from our module, it's unknown whether our module is named, so ALL-UNNAMED is not applied.
        val ourModuleName = ourModule?.name ?: ALL_UNNAMED.takeIf { hasFileFromOurModule }
        if (!theirModule.exports(fqName) && (ourModule == null || !theirModule.exportsTo(fqName, ourModule.name)) &&
            (ourModuleName == null || ourModuleName !in access.additionalExports["${theirModule.name}/${fqName.asString()}"].orEmpty())
        ) {
            return JavaModuleResolver.AccessError.ModuleDoesNotExportPackage(theirModule.name)
        }

        return null
    }
}
