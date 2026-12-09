/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.resolve.jvm.modules

import com.intellij.ide.highlighter.JavaFileType
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.name.FqName

interface JavaModule {
    /**
     * The name of the module. For explicit modules, this is the name specified in the module-info file.
     * For automatic modules, this is the name in the Automatic-Module-Name attribute in the manifest,
     * or an automatically inferred name in case of absence of such attribute.
     */
    val name: String

    /**
     * A non-empty list of directories or roots of .jar files on the module path. Can also contain the path to the `module-info.java` file
     * if that path was passed as an explicit argument to the compiler.
     * In case of an explicit module, module-info.class or module-info.java file must exist in at least one of these roots (the first wins).
     */
    val moduleRoots: List<Root>

    /**
     * A module-info.class or module-info.java file where this module was loaded from.
     */
    val moduleInfoFile: VirtualFile?

    /**
     * `true` if this module is an explicit module loaded from module-info.java, or a module that the sources being compiled were added to
     * with `-Xpatch-module`, `false` otherwise. This usually corresponds to the module currently being compiled.
     * Note that in case of partial/incremental compilation, the source module may contain both binary roots and non-binary roots.
     */
    val isSourceModule: Boolean

    /**
     * `true` if this module exports the package with the given FQ name to all dependent modules.
     * For explicit modules, this means that there's an _unqualified_ (without the 'to' clause) exports statement in the module-info file.
     * For automatic modules, this is always `true`.
     *
     * Note that it's assumed that the module contains this package.
     */
    fun exports(packageFqName: FqName): Boolean

    /**
     * `true` if this module exports the package with the given FQ name to a module with the given name.
     * For explicit modules, this means that there's either an unqualified exports statement (without the 'to' clause)
     * in the module-info file, or a _qualified_ statement (with the 'to' clause) with the given module name at the right hand side.
     * For automatic modules, this is always `true`.
     *
     * Note that it's assumed that the module contains this package.
     */
    fun exportsTo(packageFqName: FqName, moduleName: String): Boolean

    /**
     * A root of a module; what it points to is registered by the code creating the module (`JavaRootRegistry` in the CLI).
     *
     * @param id The identity of this root in the classpath index: a binary class belongs to this module iff it was found in a root with
     *  this id. Derived from the path of the root unless several roots share a path (the `ct.sym` roots of `-Xjdk-release`),
     *  see `JavaRoot.id`.
     */
    data class Root(
        val id: JvmClasspathRootId,
        val isBinary: Boolean,
        val isBinarySignature: Boolean = false,
    )

    class Automatic(
        override val name: String,
        override val moduleRoots: List<Root>,
        override val isSourceModule: Boolean = false,
    ) : JavaModule {
        override val moduleInfoFile: VirtualFile? get() = null

        override fun exports(packageFqName: FqName): Boolean = true

        override fun exportsTo(packageFqName: FqName, moduleName: String): Boolean = true

        override fun toString(): String = name
    }

    class Explicit(
        val moduleInfo: JavaModuleInfo,
        override val moduleRoots: List<Root>,
        findModuleInfoFile: () -> VirtualFile,
        override val isSourceModule: Boolean,
        val isJdkModuleFromCtSym: Boolean = false,
    ) : JavaModule {
        constructor(
            moduleInfo: JavaModuleInfo,
            moduleRoots: List<Root>,
            moduleInfoFile: VirtualFile,
            isJdkModuleFromCtSym: Boolean = false,
            hasPatchedSources: Boolean = false,
        ) : this(
            moduleInfo,
            moduleRoots,
            { moduleInfoFile },
            isSourceModule = hasPatchedSources ||
                    moduleInfoFile.extension == JavaFileType.DEFAULT_EXTENSION || moduleInfoFile.fileType == JavaFileType.INSTANCE,
            isJdkModuleFromCtSym,
        )

        override val moduleInfoFile: VirtualFile by lazy(LazyThreadSafetyMode.PUBLICATION, findModuleInfoFile)

        override val name: String
            get() = moduleInfo.moduleName

        override fun exports(packageFqName: FqName): Boolean {
            return moduleInfo.exports.any { (val fqName = packageFqName, val toModules) ->
                fqName == packageFqName && toModules.isEmpty()
            }
        }

        override fun exportsTo(packageFqName: FqName, moduleName: String): Boolean {
            return moduleInfo.exports.any { (val fqName = packageFqName, val toModules) ->
                fqName == packageFqName && (toModules.isEmpty() || moduleName in toModules)
            }
        }

        override fun toString(): String = name
    }
}

const val KOTLIN_STDLIB_MODULE_NAME = "kotlin.stdlib"
