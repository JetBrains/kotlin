/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import java.io.File
import java.nio.file.FileVisitOption
import java.nio.file.Files
import java.security.MessageDigest

/** SHA-256 of the names and contents of files. It doesn't depend on their absolute location. */
internal class SdkDigest {
    private val digest = MessageDigest.getInstance("SHA-256")

    fun field(value: String) {
        digest.update(value.toByteArray())
        digest.update(0)
    }

    /** Adds the files in [directory] whose relative path matches the [filter]. The directory can be absent. */
    fun directory(name: String, directory: File, filter: (String) -> Boolean = { true }) {
        if (!directory.isDirectory) return
        val root = directory.toPath()
        val paths = Files.walk(root, FileVisitOption.FOLLOW_LINKS).use { paths ->
            paths.filter { !Files.isDirectory(it) }.map { root.relativize(it).toFile().invariantSeparatorsPath }.sorted().toList()
        }
        for (path in paths.filter(filter)) {
            val file = directory.resolve(path)
            field("$name/$path")
            if (file.exists()) {
                val content = file.readBytes()
                field(content.size.toString())
                digest.update(content)
            } else {
                // A sysroot can contain links to files present only on the target.
                field(Files.readSymbolicLink(file.toPath()).toString())
            }
        }
    }

    fun finish(): String = digest.digest().joinToString("") { "%02x".format(it) }
}
