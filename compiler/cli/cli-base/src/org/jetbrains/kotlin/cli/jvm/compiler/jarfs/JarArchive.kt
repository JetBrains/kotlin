/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.cli.jvm.compiler.jarfs

import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * The archive [path] with its parsed central directory and manifest.
 */
class JarArchive(
    /**
     * The path of the archive in the default file system, as only its files can be mapped.
     * Read outside this class only by the jar entries: the virtual files [FastJarVirtualFile] and the NIO index entries `JarRootEntry`.
     */
    internal val path: Path,
    unmapBuffer: MappedByteBuffer.() -> Unit,
    onInvalidArchive: (Path, Exception) -> Unit,
    private val readContents: (Path, ZipEntryDescription) -> ByteArray,
) {
    /** The entries of the central directory, in its order. */
    private val entries: List<ZipEntryDescription>

    private val cachedManifest: ByteArray?

    /** Whether the archive could be opened and its central directory parsed; an archive which cannot is read as one without entries. */
    val isReadable: Boolean

    init {
        val openedChannel = try {
            FileChannel.open(path, StandardOpenOption.READ)
        } catch (e: IOException) {
            onInvalidArchive(path, e)
            null
        }
        if (openedChannel == null) {
            isReadable = false
            entries = emptyList()
            cachedManifest = null
        } else openedChannel.use { channel ->
            val largeBuffer =
                LargeDynamicMappedBuffer(
                    channel.size(),
                    { offset, size -> channel.map(FileChannel.MapMode.READ_ONLY, offset, size) },
                    unmapBuffer,
                    defaultByteOrder = ByteOrder.LITTLE_ENDIAN,
                )
            try {
                val parsedEntries = try {
                    largeBuffer.parseCentralDirectory()
                } catch (e: Exception) {
                    onInvalidArchive(path, e)
                    null
                }
                isReadable = parsedEntries != null
                entries = parsedEntries.orEmpty()
                cachedManifest =
                    entries.singleOrNull { it.relativePath.contentEquals(MANIFEST_PATH) }
                        ?.let(largeBuffer::contentsToByteArray)
            } finally {
                largeBuffer.unmap()
            }
        }
    }

    /**
     * Builds the tree of the entries of this archive with [factory] and returns its root.
     * Every parent of an entry is a directory, whether the archive lists it or not; each call builds a new tree.
     */
    fun <N : Any> buildTree(factory: JarTreeFactory<N>): N {
        val root = factory.createRoot()
        TreeBuilder(root, factory).apply {
            for (entryDescription in entries) {
                if (!entryDescription.isDirectory) {
                    createFile(entryDescription)
                } else {
                    getOrCreateDirectory(entryDescription.relativePath)
                }
            }
            initChildren()
        }
        return root
    }

    fun contentsToByteArray(entry: ZipEntryDescription): ByteArray {
        val relativePath = entry.relativePath
        if (relativePath.contentEquals(MANIFEST_PATH)) return cachedManifest ?: throw FileNotFoundException("$path!/$relativePath")
        return readContents(path, entry)
    }

    private class TreeBuilder<N : Any>(root: N, private val factory: JarTreeFactory<N>) {
        class Directory<N : Any>(val node: N) {
            val children = ArrayList<N>()
        }

        private val rootDirectory = Directory(root)

        private val directories = hashMapOf(ZipArchiveFileNameRef.EMPTY to rootDirectory)

        // Entries of one directory usually follow each other in the central directory.
        private var lastDirectoryPath: ZipArchiveFileNameRef = ZipArchiveFileNameRef.EMPTY
        private var lastDirectory: Directory<N> = rootDirectory

        fun createFile(entry: ZipEntryDescription) {
            val [parentName, shortName] = entry.relativePath.splitPath()

            val parentDirectory = getOrCreateDirectory(parentName)
            if (shortName.contentEquals(".")) {
                return
            }

            parentDirectory.children += factory.createFile(shortName.asCharSequence(), parentDirectory.node, entry)
        }

        fun getOrCreateDirectory(entryName: ZipArchiveFileNameRef): Directory<N> {
            if (entryName == lastDirectoryPath) return lastDirectory
            val directory = directories.getOrPut(entryName) {
                val [parentPath, shortName] = entryName.splitPath()
                val parentDirectory = getOrCreateDirectory(parentPath)

                Directory(factory.createDirectory(shortName.asCharSequence(), parentDirectory.node)).also { parentDirectory.children += it.node }
            }
            lastDirectoryPath = entryName
            lastDirectory = directory
            return directory
        }

        fun initChildren() {
            for (directory in directories.values) {
                factory.setChildren(directory.node, directory.children)
            }
        }
    }
}

interface JarTreeFactory<N : Any> {
    fun createRoot(): N

    fun createDirectory(name: CharSequence, parent: N): N

    fun createFile(name: CharSequence, parent: N, entry: ZipEntryDescription): N

    /** Called once for each directory after all nodes are created, with its [children] in the order of the central directory. */
    fun setChildren(directory: N, children: List<N>)
}

private const val MANIFEST_PATH = "META-INF/MANIFEST.MF"
