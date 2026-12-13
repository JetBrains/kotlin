/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * Returns the paths of [files], each followed by its real path if it is a symbolic link.
 *
 * Checking each file with [Files.isSymbolicLink] costs a file system call per file:
 * for the tens of thousands of test data files of a test task, that's most of a second on Windows.
 * So this lists each parent directory once instead: on Windows, the listing already holds the attributes of its entries.
 */
internal fun expandSymlinks(files: Iterable<File>): Set<String> {
    val symlinksByDirectory = HashMap<Path, Set<Path>?>()
    return buildSet {
        for (file in files) {
            add(file.path)
            val path = file.toPath()
            val directory = path.parent
            val isSymlink = if (directory == null) {
                Files.isSymbolicLink(path)
            } else {
                val symlinks = symlinksByDirectory.getOrPut(directory) { directory.listSymlinks() }
                symlinks?.contains(path) ?: Files.isSymbolicLink(path)
            }
            if (isSymlink) {
                try {
                    add(path.toRealPath().toString())
                } catch (_: IOException) {
                    // dangling symlink
                }
            }
        }
    }
}

/**
 * Returns the symbolic links among the entries of this directory,
 * or `null` if it can't be listed this way: it can't be read, or it's a symbolic link itself.
 */
private fun Path.listSymlinks(): Set<Path>? {
    val directory = this
    val symlinks = HashSet<Path>()
    var isListed = true
    try {
        Files.walkFileTree(directory, emptySet(), 1, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                // Without following links, a symbolic link to a directory is visited as a file and not entered
                if (file == directory) {
                    isListed = false
                    return FileVisitResult.TERMINATE
                }
                if (attrs.isSymbolicLink) symlinks.add(file)
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
        })
    } catch (_: IOException) {
        return null
    }
    return symlinks.takeIf { isListed }
}
