/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index.nio

import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchive
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.index.EmptyRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootEntryFactory
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import java.util.concurrent.ConcurrentHashMap

/**
 * Creates NIO entries for the roots which have a NIO implementation, and VFS entries for the others, by the [JvmRootLocation] of the root
 * in [rootRegistry]:
 *
 * - `ct.sym` module roots of `-Xjdk-release`: [CtSymRootEntry] over [JarRootEntry]s of `ct.sym`;
 * - JDK modules of a `jrt:` file system: [PathRootEntry] over the module directory;
 * - jar archives on disk (and directories in them) of the [FastJarFileSystem] or the [CoreJarFileSystem]: [JarRootEntry] of the
 *   FastJar [jarArchives], which read the archive at the same path;
 * - directories of any other file system which maps them to a NIO path, whatever its protocol (e.g. local directories):
 *   [PathRootEntry] over that path.
 *
 * Without [jarArchives] (jars are not read with FastJar, e.g. if mapped buffers cannot be unmapped on this JVM), roots in jar archives
 * on disk and `ct.sym` roots get VFS entries. So do [JvmRootLocation.VirtualOnly] roots, e.g. directories of other file systems without
 * NIO paths: [JvmRootLocation.of] chooses the location by the file system of the root.
 */
class NioRootEntryFactory(private val jarArchives: JarArchiveCache?, private val rootRegistry: JavaRootRegistry) : JvmRootEntryFactory {
    /** The entry trees of the archives, built once for each archive, as FastJar builds its virtual file tree once for each handler. */
    private val jarRoots = ConcurrentHashMap<JarArchive, JarRootEntry>()

    /** The entry of each root, created once, so the index and the other readers of the root (e.g. module mappings) share its listings. */
    private val rootEntries = ConcurrentHashMap<JvmClasspathRootId, JvmRootEntry>()

    override fun createRootEntry(root: JavaRoot): JvmRootEntry = rootEntries.computeIfAbsent(root.id) {
        nioRootEntry(rootRegistry.location(root.id)) ?: rootRegistry.vfsEntries.createRootEntry(root)
    }

    private fun nioRootEntry(location: JvmRootLocation): JvmRootEntry? = when (location) {
        is JvmRootLocation.LocalDirectory -> PathRootEntry.root(location.path, location.pathForDiagnostics)
        is JvmRootLocation.JrtModule -> PathRootEntry.root(location.path, location.pathForDiagnostics)
        is JvmRootLocation.ArchiveDirectory -> jarEntry(location)
        is JvmRootLocation.CtSym -> {
            val parts = location.parts.map { part ->
                when (val entry = jarEntry(part)) {
                    is JarRootEntry -> entry
                    null -> return null
                    else -> return entry
                }
            }
            CtSymRootEntry.root(parts, location.packages, location.skipPackageCheck)
        }
        is JvmRootLocation.LocalFile, JvmRootLocation.VirtualOnly -> null
    }

    /** The entry of the directory in the archive, or [EmptyRootEntry] if the archive cannot be read, like an archive the VFS cannot open. */
    private fun jarEntry(location: JvmRootLocation.ArchiveDirectory): JvmRootEntry? {
        val archives = jarArchives ?: return null
        // The key of the archive in FastJarFileSystem.
        val archivePath = location.archive.toAbsoluteRootPath().toString()
        val archive = archives[archivePath]
        if (!archive.isReadable) return EmptyRootEntry
        val root = jarRoots.computeIfAbsent(archive, JarRootEntry::build)
        return root.findByRelativePath(location.pathInArchive)?.takeIf { it.isDirectory }
    }
}
