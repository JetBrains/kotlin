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
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.cli.jvm.index.JvmIndexKotlinClassFinder
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.load.java.structure.JavaAnnotation
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileHandle
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.isValidJavaFqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import java.io.File


internal const val ALL_UNNAMED = "ALL-UNNAMED"

/**
 * A value of `-Xadd-reads` (`<module>=<other-module>(,<other-module>)*`) or `-Xadd-exports`
 * (`<module>/<package>=<other-module>(,<other-module>)*`). Names that are not valid Java names are in [badNames] and left out of
 * [otherModules]. If the left-hand side contains such a name, [source] is `null` and [otherModules] is empty.
 */
class JavaModuleAccessOption(val source: String?, val otherModules: List<String>, val badNames: List<String>)

private val ADD_READS_VALUE = Regex("([^=]+)=(,*[^,].*)")
private val ADD_EXPORTS_VALUE = Regex("([^/]+)/([^=]+)=(,*[^,].*)")
private val TARGET_SEPARATORS = Regex("[ ,]+")

/**
 * Parses a value of `-Xadd-reads` or `-Xadd-exports` the way javac parses `--add-reads` and `--add-exports`, or returns `null` if the
 * value is malformed.
 */
fun parseJavaModuleAccessOption(value: String, isExports: Boolean): JavaModuleAccessOption? {
    val groups = (if (isExports) ADD_EXPORTS_VALUE else ADD_READS_VALUE).matchEntire(value)?.groupValues?.drop(1) ?: return null
    val sourceParts = groups.dropLast(1)
    val targets = groups.last()
    val badSourceParts = sourceParts.filterNot(::isValidJavaFqName)
    // Like javac, names are checked split on commas, but applied split on spaces and commas.
    val badNames = badSourceParts + targets.split(',').filterNot { it.isEmpty() || isValidTarget(it) }
    if (badSourceParts.isNotEmpty()) return JavaModuleAccessOption(null, emptyList(), badNames)
    return JavaModuleAccessOption(sourceParts.joinToString("/"), targets.split(TARGET_SEPARATORS).filter(::isValidTarget), badNames)
}

private fun isValidTarget(name: String): Boolean = name == ALL_UNNAMED || isValidJavaFqName(name)

private val PATCH_MODULE_VALUE = Regex("([^/]+)=(,*[^,].*)")

/**
 * Parses a value of `-Xpatch-module` (`<module>=<path>(<path-separator><path>)*`) the way javac parses `--patch-module` into the module
 * name and the paths, or returns `null` if the value is malformed.
 */
fun parseJavaModulePatch(value: String): Pair<String, List<String>>? {
    if (!PATCH_MODULE_VALUE.matches(value)) return null
    return value.substringBefore('=') to value.substringAfter('=').split(File.pathSeparatorChar).filter(String::isNotEmpty)
}

/**
 * A predicate for whether a source is in one of the [patchPaths] given with `-Xpatch-module` for a module, comparing normalized absolute
 * paths.
 */
fun isInJavaModulePatchPaths(patchPaths: List<File>): (File) -> Boolean {
    val normalizedPatchPaths = patchPaths.map { it.absoluteFile.normalize() }
    return { source ->
        val file = source.absoluteFile.normalize()
        normalizedPatchPaths.any { FileUtil.isAncestor(it, file, true) }
    }
}

/**
 * @param classpathFinder Finds the file declaring a class anywhere on the classpath, to tell which module owns the class.
 */
class CliJavaModuleResolver(
    private val moduleGraph: JavaModuleGraph,
    private val userModules: List<JavaModule>,
    private val systemModules: List<JavaModule.Explicit>,
    private val classpathFinder: JvmIndexKotlinClassFinder,
    // Values of -Xadd-reads and -Xadd-exports, see ClasspathRootsResolver.additionalJavaModuleReads.
    private val additionalReads: Map<String, Set<String>> = emptyMap(),
    private val additionalExports: Map<String, Set<String>> = emptyMap(),
    // See ClasspathRootsResolver.javaModulesFromClasspath.
    private val javaModulesFromClasspath: Set<String> = emptySet(),
) : JavaModuleResolver {

    // JDK modules by their roots given with -Xpatch-module, which are the roots outside the runtime image and ct.sym. Like javac, the
    // classes in such a root are members of the JDK module, even when the root is also a user module.
    private val systemModulesByPatchRoot: Map<JvmClasspathRootId, JavaModule.Explicit> = buildMap {
        for (module in systemModules) {
            for (root in module.moduleRoots) {
                if (!root.isBinarySignature && root.file.fileSystem.protocol != StandardFileSystems.JRT_PROTOCOL) {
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
                    "The classpath root ${root.file} belongs to the system module $systemModuleName and the user module ${module.name}"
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
        moduleRoots.any { (val root = file, val isBinary) -> isBinary && VfsUtilCore.isAncestor(root, file, false) }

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
            if (ourModule != null && moduleGraph.readsAdditionally(additionalReads, ourModule.name, ALL_UNNAMED)) return null
            return JavaModuleResolver.AccessError.ModuleDoesNotReadUnnamedModule
        }

        // For javac, a module read from the classpath is in the unnamed module, which exports all its packages.
        if (ourModule != null && theirModule.name in javaModulesFromClasspath &&
            moduleGraph.readsAdditionally(additionalReads, ourModule.name, ALL_UNNAMED)
        ) {
            return null
        }

        if (ourModule != null && !moduleGraph.reads(ourModule.name, theirModule.name) &&
            !moduleGraph.readsAdditionally(additionalReads, ourModule.name, theirModule.name, javaModulesFromClasspath)
        ) {
            return JavaModuleResolver.AccessError.ModuleDoesNotReadModule(theirModule.name)
        }

        val fqName = referencedPackage ?: return null
        // Without a file from our module, it's unknown whether our module is named, so ALL-UNNAMED is not applied.
        val ourModuleName = ourModule?.name ?: ALL_UNNAMED.takeIf { fileFromOurModule != null }
        if (!theirModule.exports(fqName) && (ourModule == null || !theirModule.exportsTo(fqName, ourModule.name)) &&
            (ourModuleName == null || ourModuleName !in additionalExports["${theirModule.name}/${fqName.asString()}"].orEmpty())
        ) {
            return JavaModuleResolver.AccessError.ModuleDoesNotExportPackage(theirModule.name)
        }

        return null
    }
}
