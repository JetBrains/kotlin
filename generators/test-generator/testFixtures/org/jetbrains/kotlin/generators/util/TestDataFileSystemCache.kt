/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.generators.util

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap

/**
 * Caches the structure of the test data directories for the lifetime of the test generator process.
 *
 * Generating tests queries the same directories many times: every test class covering a directory traverses it,
 * and every level of a directory tree checks whether its subdirectories have any files inside.
 * Each [File.isDirectory] or [File.isFile] call is a file system call, which is slow, especially on Windows.
 * This cache reads each directory once, together with the attributes of its entries,
 * which on Windows come with the directory listing itself.
 *
 * The cache is never invalidated, as each test generator runs in its own process, and the test data doesn't change while it runs.
 * It is thread-safe, as test classes are generated in parallel.
 */
internal object TestDataFileSystemCache {
    private enum class Kind { DIRECTORY, FILE, OTHER, MISSING }

    private val kinds = ConcurrentHashMap<String, Kind>()
    private val listings = ConcurrentHashMap<String, List<String>>()
    private val filesInside = ConcurrentHashMap<String, Boolean>()

    fun exists(file: File): Boolean = kindOf(file) != Kind.MISSING

    fun isDirectory(file: File): Boolean = kindOf(file) == Kind.DIRECTORY

    fun isFile(file: File): Boolean = kindOf(file) == Kind.FILE

    fun listFiles(dir: File): List<File> = listing(dir).map { File(dir, it) }

    fun hasFilesInside(file: File): Boolean {
        if (!isDirectory(file)) return true
        val key = file.absolutePath
        filesInside[key]?.let { return it }
        // Not `computeIfAbsent`, as the computation is recursive
        val result = listFiles(file).any { hasFilesInside(it) }
        filesInside[key] = result
        return result
    }

    private fun kindOf(file: File): Kind {
        val key = file.absolutePath
        kinds[key]?.let { return it }
        val parentKey = file.absoluteFile.parent
        if (parentKey != null && listings.containsKey(parentKey)) return Kind.MISSING
        return kinds.computeIfAbsent(key) { readKind(file) }
    }

    private fun listing(dir: File): List<String> {
        val key = dir.absolutePath
        listings[key]?.let { return it }
        if (kindOf(dir) != Kind.DIRECTORY) return emptyList()

        val names = mutableListOf<String>()
        // With `maxDepth = 1`, all entries of `dir` are passed to `visitFile` with the attributes read along with the listing
        Files.walkFileTree(dir.toPath(), emptySet(), 1, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                addEntry(file, attrs)
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                if (file != dir.toPath()) addEntry(file, attrs = null)
                return FileVisitResult.CONTINUE
            }

            private fun addEntry(path: Path, attrs: BasicFileAttributes?) {
                val name = path.fileName.toString()
                names += name
                val child = File(dir, name)
                val kind = attrs?.takeUnless { it.isSymbolicLink }?.toKind() ?: readKind(child)
                kinds.putIfAbsent(child.absolutePath, kind)
            }
        })
        return listings.putIfAbsent(key, names) ?: names
    }

    private fun readKind(file: File): Kind =
        try {
            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).toKind()
        } catch (_: IOException) {
            Kind.MISSING
        }

    private fun BasicFileAttributes.toKind(): Kind = when {
        isDirectory -> Kind.DIRECTORY
        isRegularFile -> Kind.FILE
        else -> Kind.OTHER
    }
}
