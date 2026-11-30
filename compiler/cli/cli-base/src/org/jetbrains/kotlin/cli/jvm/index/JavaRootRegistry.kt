/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.io.URLUtil.JAR_SEPARATOR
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
    private class RegisteredRoot(val file: VirtualFile) {
        val location: JvmRootLocation by lazy { JvmRootLocation.of(file) }
    }

    private val roots = ConcurrentHashMap<JvmClasspathRootId, RegisteredRoot>()

    /**
     * Registers [file] as the root [id], by default the path of the file, and returns the id of the root.
     */
    fun register(file: VirtualFile, id: JvmClasspathRootId? = null): JvmClasspathRootId {
        if (id != null) {
            roots.putIfAbsent(id, RegisteredRoot(file))
            return id
        }
        val pathId = file.asJvmClasspathRootId()
        var rootId = pathId
        var rootsAtPath = 1
        while (true) {
            val registered = roots.putIfAbsent(rootId, RegisteredRoot(file)) ?: return rootId
            if (registered.file == file || JvmRootLocation.of(file) != JvmRootLocation.VirtualOnly) return rootId
            rootId = JvmClasspathRootId("${pathId.id}$JAR_SEPARATOR#${++rootsAtPath}")
        }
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

    fun virtualFile(id: JvmClasspathRootId): VirtualFile = registered(id).file

    fun virtualFile(root: JavaRoot): VirtualFile = virtualFile(root.id)

    fun virtualFile(root: JavaModule.Root): VirtualFile = virtualFile(root.id)

    fun location(id: JvmClasspathRootId): JvmRootLocation = registered(id).location

    val vfsEntries: JvmRootEntryFactory = JvmRootEntryFactory { root -> VfsRootEntry(virtualFile(root)) }
}
