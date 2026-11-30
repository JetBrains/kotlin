/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.utils

import com.intellij.util.containers.CollectionFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.walk

internal object JavaSdkUtil {
    fun getJdkClassesRoots(home: Path, isJre: Boolean): MutableList<Path> {
        val fileName = home.fileName
        val jarDirs: Array<Path> = when {
            fileName != null && "Home" == fileName.toString() && Files.exists(home.resolve("../Classes/classes.jar")) -> {
                val libDir = home.resolve("lib")
                val classesDir = home.resolveSibling("Classes")
                val libExtDir = libDir.resolve("ext")
                val libEndorsedDir = libDir.resolve("endorsed")
                arrayOf(libEndorsedDir, libDir, classesDir, libExtDir)
            }
            Files.exists(home.resolve("lib/jrt-fs.jar")) -> {
                emptyArray()
            }
            else -> {
                val libDir = home.resolve(if (isJre) "lib" else "jre/lib")
                val libExtDir = libDir.resolve("ext")
                val libEndorsedDir = libDir.resolve("endorsed")
                arrayOf(libEndorsedDir, libDir, libExtDir)
            }
        }

        val rootFiles = mutableListOf<Path>()

        val pathFilter = CollectionFactory.createFilePathSet()
        for (jarDir in jarDirs) {
            if (jarDir.isDirectory()) {
                try {
                    Files.newDirectoryStream(jarDir, "*.jar").use { stream ->
                        for (jarFile in stream) {
                            val jarFileName = jarFile.fileName.toString()
                            if (jarFileName == "alt-rt.jar" || jarFileName == "alt-string.jar") {
                                continue  // filter out alternative implementations
                            }
                            val canonicalPath = getCanonicalPath(jarFile)
                            if (canonicalPath == null || !pathFilter.add(canonicalPath)) {
                                continue  // filter out duplicate (symbolically linked) .jar files commonly found in OS X JDK distributions
                            }
                            rootFiles.add(jarFile)
                        }
                    }
                } catch (_: IOException) {}
            }
        }

        if (rootFiles.any { it.fileName.toString().startsWith("ibm") }) {
            // ancient IBM JDKs split JRE classes between `rt.jar` and `vm.jar`, and the latter might be anywhere
            try {
                val root = if (isJre) home else home.resolve("jre")
                root.walk()
                    .firstOrNull { it.fileName.toString() == "vm.jar" }
                    ?.let { rootFiles.add(it) }
            } catch (_: IOException) {}
        }

        val classesZip = home.resolve("lib/classes.zip")
        if (Files.isRegularFile(classesZip)) {
            rootFiles.add(classesZip)
        }

        if (rootFiles.isEmpty()) {
            val classesDir = home.resolve("classes")
            if (Files.isDirectory(classesDir)) {
                rootFiles.add(classesDir)
            }
        }

        return rootFiles
    }

    private fun getCanonicalPath(file: Path): String? {
        return try {
            file.toRealPath().toString()
        } catch (_: IOException) {
            null
        }
    }
}
