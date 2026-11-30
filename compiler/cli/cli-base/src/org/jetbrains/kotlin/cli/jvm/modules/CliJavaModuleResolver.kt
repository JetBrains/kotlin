/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.cli.jvm.modules

import com.intellij.ide.highlighter.JavaClassFileType
import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.index.JvmIndexKotlinClassFinder
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.java.structure.JavaAnnotation
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver

/**
 * @param classpathFinder Finds the file declaring a class anywhere on the classpath, to tell which module owns the class.
 */
class CliJavaModuleResolver(
    private val moduleGraph: JavaModuleGraph,
    private val userModules: List<JavaModule>,
    private val systemModules: List<JavaModule.Explicit>,
    private val classpathFinder: JvmIndexKotlinClassFinder,
    private val rootRegistry: JavaRootRegistry,
    private val access: JavaModuleAccess = JavaModuleAccess.EMPTY,
) : JavaModuleResolver {

    // JDK modules by their roots given with -Xpatch-module, which are the roots outside the runtime image and ct.sym. Like javac, the
    // classes in such a root are members of the JDK module, even when the root is also a user module.
    private val systemModulesByPatchRoot: Map<JvmClasspathRootId, JavaModule.Explicit> = buildMap {
        for (module in systemModules) {
            for (root in module.moduleRoots) {
                if (!root.isBinarySignature && rootRegistry.location(root.id) !is JvmRootLocation.JrtModule) {
                    putIfAbsent(root.id, module)
                }
            }
        }
    }

    init {
        assert(userModules.count(JavaModule::isSourceModule) <= 1) {
            "Modules computed by ClasspathRootsResolver cannot have more than one source module: $userModules"
        }
        // `findJavaModule(rootId)` takes the first module owning a root, which is only correct if the modules sharing a root have
        // the same name: one module which is both a system and a user module. The patch roots of a system module are left out, since they
        // are looked up in that module first.
        val systemModuleNames = systemModules.flatMap { module -> module.moduleRoots.map { root -> root.id to module.name } }.toMap() -
                systemModulesByPatchRoot.keys
        for (module in userModules) {
            for (root in module.moduleRoots) {
                val systemModuleName = systemModuleNames[root.id] ?: continue
                check(systemModuleName == module.name) {
                    "The classpath root ${root.id.id} belongs to the system module $systemModuleName and the user module ${module.name}"
                }
            }
        }
    }

    override fun getAnnotationsForModuleOwnerOfClass(classId: ClassId): List<JavaAnnotation>? {
        val classFile = classpathFinder.findSourceOrBinaryClassFile(classId) ?: return null
        // Every Java source root being compiled belongs to the source module, whichever of them holds `module-info.java`.
        val module = if (classFile.extension == JavaFileType.DEFAULT_EXTENSION) sourceModule else findJavaModule(classFile.rootId)

        return (module as? JavaModule.Explicit)?.moduleInfo?.annotations
    }

    private val sourceModule: JavaModule? = userModules.firstOrNull(JavaModule::isSourceModule)

    private fun findJavaModule(file: VirtualFile): JavaModule? {
        if (file.fileSystem.protocol == StandardFileSystems.JRT_PROTOCOL || file.extension == "sig") {
            return systemModules.firstOrNull { module -> file in module }
        }

        return when (file.fileType) {
            KotlinFileType.INSTANCE, JavaFileType.INSTANCE -> sourceModule
            JavaClassFileType.INSTANCE ->
                systemModulesByPatchRoot.values.firstOrNull { module -> file in module }
                    ?: userModules.firstOrNull { module -> file in module }
            else -> null
        }
    }

    private operator fun JavaModule.contains(file: VirtualFile): Boolean =
        moduleRoots.any { root ->
            root.isBinary && rootRegistry.findVirtualFile(root.id)?.let { VfsUtilCore.isAncestor(it, file, false) } == true
        }

    /** The module that the binary classpath root [rootId] belongs to, looked up in the patched system modules first. */
    private fun findJavaModule(rootId: JvmClasspathRootId): JavaModule? =
        systemModulesByPatchRoot[rootId]
            ?: userModules.firstOrNull { module -> rootId in module }
            ?: systemModules.firstOrNull { module -> rootId in module }

    private operator fun JavaModule.contains(rootId: JvmClasspathRootId): Boolean =
        moduleRoots.any { root -> root.isBinary && root.id == rootId }

    override fun checkAccessibility(
        fileFromOurModule: VirtualFile?, referencedFile: VirtualFile, referencedPackage: FqName?
    ): JavaModuleResolver.AccessError? =
        checkAccessibility(fileFromOurModule, findJavaModule(referencedFile), referencedPackage)

    override fun checkAccessibility(
        fileFromOurModule: VirtualFile?, referencedClassFile: BinaryClassFileHandle, referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? =
        checkAccessibility(fileFromOurModule, findJavaModule(referencedClassFile.rootId), referencedPackage)

    private fun checkAccessibility(
        fileFromOurModule: VirtualFile?, theirModule: JavaModule?, referencedPackage: FqName?,
    ): JavaModuleResolver.AccessError? {
        val ourModule = fileFromOurModule?.let(this::findJavaModule)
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
        val ourModuleName = ourModule?.name ?: ALL_UNNAMED.takeIf { fileFromOurModule != null }
        if (!theirModule.exports(fqName) && (ourModule == null || !theirModule.exportsTo(fqName, ourModule.name)) &&
            (ourModuleName == null || ourModuleName !in access.additionalExports["${theirModule.name}/${fqName.asString()}"].orEmpty())
        ) {
            return JavaModuleResolver.AccessError.ModuleDoesNotExportPackage(theirModule.name)
        }

        return null
    }
}
