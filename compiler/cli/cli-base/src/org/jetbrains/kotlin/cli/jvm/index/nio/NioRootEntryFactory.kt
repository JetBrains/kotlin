/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchive
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.VfsRootEntry
import org.jetbrains.kotlin.cli.jvm.modules.CoreJrtVirtualFile
import org.jetbrains.kotlin.cli.jvm.modules.CtSymDirectoryContainer
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import java.util.concurrent.ConcurrentHashMap

/**
 * Creates NIO entries for the roots which have a NIO implementation, and VFS entries for the others.
 *
 * - `ct.sym` module roots of `-Xjdk-release`: [CtSymRootEntry] over [JarRootEntry]s of `ct.sym`;
 * - JDK modules of a `jrt:` file system: [PathRootEntry] over the module directory;
 * - jar archives on disk (and directories in them) of the [FastJarFileSystem] or the [CoreJarFileSystem]: [JarRootEntry] of the
 *   FastJar [jarArchives], which read the archive at the same path;
 * - directories of any other file system which maps them to a NIO path, whatever its protocol (e.g. local directories):
 *   [PathRootEntry] over that path.
 *
 * Without [jarArchives] (jars are not read with FastJar, e.g. if mapped buffers cannot be unmapped on this JVM), roots in jar archives
 * on disk and `ct.sym` roots get VFS entries. Directories of other file systems without NIO paths get VFS entries too, e.g. the
 * in-memory output of the IntelliJ build (the `jar` protocol) and overlays with the `file` protocol: the backend is chosen by the file
 * system of the root.
 */
class NioRootEntryFactory(private val jarArchives: JarArchiveCache?) : JvmRootEntryFactory {
    private val jarRoots = ConcurrentHashMap<JarArchive, JarRootEntry>()

    /** The entry of each root, created once, so the index and the other readers of the root (e.g. module mappings) share its listings. */
    private val rootEntries = ConcurrentHashMap<JvmClasspathRootId, JvmRootEntry>()

    override fun createRootEntry(root: JavaRoot): JvmRootEntry = rootEntries.computeIfAbsent(root.id) {
        nioRootEntry(root.file) ?: VfsRootEntry(root.file)
    }

    private fun nioRootEntry(file: VirtualFile): JvmRootEntry? = when {
        file is CtSymDirectoryContainer -> ctSymRootEntry(file)
        file is CoreJrtVirtualFile -> PathRootEntry.root(file.jrtPath, file.path)
        file.isInArchiveOnDisk -> jarEntry(file)
        file.isDirectory -> file.fileSystem.getNioPath(file)?.let { PathRootEntry.root(it, file.path) }
        else -> null
    }

    /** The entry of a FastJar [file] at `<archive>!/<path in archive>`. */
    private fun jarEntry(file: VirtualFile): JarRootEntry? {
        val archives = jarArchives ?: return null
        if (!file.isInArchiveOnDisk) return null
        val split = FastJarFileSystem.splitPath(file.path)
        val root = jarRoots.computeIfAbsent(archives[split.first], JarRootEntry::build)
        return root.findByRelativePath(split.second)?.takeIf { it.isDirectory }
    }

    private fun ctSymRootEntry(container: CtSymDirectoryContainer): JvmRootEntry? {
        if (container.currentPackage.isNotEmpty()) return null
        val parts = container.rootOrPackageParts.map { jarEntry(it) ?: return null }
        return CtSymRootEntry.root(parts, container.packages, container.skipPackageCheck)
    }

    private val VirtualFile.isInArchiveOnDisk: Boolean
        get() = fileSystem.let { it is FastJarFileSystem || it is CoreJarFileSystem }
}
