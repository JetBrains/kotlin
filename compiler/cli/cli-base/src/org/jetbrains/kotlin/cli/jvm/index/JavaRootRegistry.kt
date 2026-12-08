/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.io.URLUtil.JAR_SEPARATOR
import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.asJvmClasspathRootId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import java.util.concurrent.ConcurrentHashMap

/**
 * Maps the id of each classpath root to its location and its [VirtualFile]. [JavaRoot] and [JavaModule.Root] carry only the id; the
 * code creating a root registers it here.
 */
class JavaRootRegistry {
    private class RegisteredRoot(val file: Lazy<VirtualFile?>, val location: Lazy<JvmRootLocation>)

    private val roots = ConcurrentHashMap<JvmClasspathRootId, RegisteredRoot>()

    /**
     * Registers [file] as the root [id], by default the path of the file, and returns the id of the root.
     *
     * A root at a location on disk is read through one [VirtualFile]: registering the file of an already registered root returns the
     * id of that root, and registering another file at the path of a root whose file is already found is an error. Only files without
     * a location ([JvmRootLocation.VirtualOnly]) may share a path; each of them gets its own id.
     */
    fun register(file: VirtualFile, id: JvmClasspathRootId? = null): JvmClasspathRootId {
        val root = RegisteredRoot(lazyOf(file), lazy { JvmRootLocation.of(file) })
        if (id != null) {
            roots.putIfAbsent(id, root)
            return id
        }
        val pathId = file.asJvmClasspathRootId()
        var rootId = pathId
        var rootsAtPath = 1
        while (true) {
            val registered = roots.putIfAbsent(rootId, root) ?: return rootId
            val registeredFile = if (registered.file.isInitialized()) registered.file.value else null
            if (registeredFile == file) return rootId
            if (root.location.value != JvmRootLocation.VirtualOnly) {
                // A root registered by its location whose file is not looked up yet is not checked, so as not to look it up.
                check(registeredFile == null) {
                    "The classpath root '${rootId.id}' is already registered with $registeredFile, which is not $file"
                }
                return rootId
            }
            rootId = JvmClasspathRootId("${pathId.id}$JAR_SEPARATOR#${++rootsAtPath}")
        }
    }

    fun register(id: JvmClasspathRootId, location: JvmRootLocation, findFile: () -> VirtualFile?): JvmClasspathRootId {
        roots.putIfAbsent(id, RegisteredRoot(lazy(findFile), lazyOf(location)))
        return id
    }

    fun javaRoot(
        file: VirtualFile,
        type: JavaRoot.RootType,
        prefixFqName: FqName? = null,
        id: JvmClasspathRootId? = null,
    ): JavaRoot = JavaRoot(register(file, id), type, prefixFqName)

    fun moduleRoot(
        file: VirtualFile,
        isBinary: Boolean,
        isBinarySignature: Boolean = false,
        id: JvmClasspathRootId? = null,
    ): JavaModule.Root = JavaModule.Root(register(file, id), isBinary, isBinarySignature)

    private fun registered(id: JvmClasspathRootId): RegisteredRoot =
        roots[id] ?: error("The classpath root '${id.id}' is not registered")

    fun findVirtualFile(id: JvmClasspathRootId): VirtualFile? = registered(id).file.value

    fun virtualFile(id: JvmClasspathRootId): VirtualFile {
        val root = registered(id)
        return root.file.value ?: error("The classpath root '${id.id}' at ${root.location.value} has no virtual file")
    }

    fun virtualFile(root: JavaRoot): VirtualFile = virtualFile(root.id)

    fun virtualFile(root: JavaModule.Root): VirtualFile = virtualFile(root.id)

    fun location(id: JvmClasspathRootId): JvmRootLocation = registered(id).location.value

    @get:TestOnly
    val rootsWithResolvedFiles: Set<JvmClasspathRootId>
        get() = roots.filterValues { it.file.isInitialized() }.keys

    val vfsEntries: JvmRootEntryFactory = JvmRootEntryFactory { root -> findVirtualFile(root.id)?.let(::VfsRootEntry) ?: EmptyRootEntry }
}
