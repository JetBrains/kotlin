/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.khint

import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.util.zip.ZipFile

/**
 * The classes and packages of the classpath, by name.
 *
 * The symbol providers answer "what is `a.b.C`" and not "which packages have a `C`", which is the question behind a missing
 * import. The index is built from the file names in the classpath when the first hint needs it: a compilation without
 * resolution errors never reads it.
 *
 * @param jdkHome the JDK whose `java.base` classes can be imported, or `null` when the JDK classes are in [roots] or absent
 */
class ClasspathIndex(private val roots: List<File>, private val jdkHome: File?) {
    private val classesByName = HashMap<String, MutableSet<String>>()
    private val packageNames = sortedSetOf<String>()

    private val loaded: Unit by lazy {
        for (root in roots) {
            when {
                root.isDirectory -> root.walk().filter { it.isFile }.forEach { add(it.relativeTo(root).invariantSeparatorsPath) }
                root.isFile -> try {
                    ZipFile(root).use { zip -> zip.entries().asSequence().forEach { add(it.name) } }
                } catch (_: IOException) {
                    // Not an archive: the compiler reports what it cannot read, and there is nothing to index.
                }
            }
        }
        if (jdkHome != null) addJdk(jdkHome)
    }

    val packages: Set<String>
        get() = loaded.let { packageNames }

    /** The qualified names of the top-level classes called [name]. */
    fun classesNamed(name: String): Set<String> = loaded.let { classesByName[name].orEmpty() }

    /** The top-level classes of [pkg]. File facades such as `UtilsKt` are left out: nobody imports them. */
    fun classesIn(pkg: String): List<String> = loaded.let {
        classesByName.filter { !it.key.endsWith("Kt") && "$pkg.${it.key}" in it.value }.keys.sorted()
    }

    /** `java.base` only: the other modules are large, and their classes are rarely the missing import. */
    private fun addJdk(home: File) {
        try {
            FileSystems.newFileSystem(URI.create("jrt:/"), mapOf("java.home" to home.path)).use { jrt ->
                val base = jrt.getPath("/modules/java.base")
                Files.walk(base.resolve("java")).use { files -> files.forEach { add(base.relativize(it).toString()) } }
            }
        } catch (_: Exception) {
            // A JDK without a runtime image (8 and older), or one this JVM cannot open: no hints for its classes.
        }
    }

    private fun add(path: String) {
        if (!path.endsWith(".class") || path.startsWith("META-INF/")) return
        val pkg = path.substringBeforeLast('/', "").replace('/', '.')
        val name = path.substringAfterLast('/').removeSuffix(".class")
        packageNames += pkg
        // Nested and local classes have '$' in the file name; so do a few top-level ones, which lose their hint.
        if ('$' !in name && name != "module-info" && name != "package-info") {
            classesByName.getOrPut(name) { sortedSetOf() } += if (pkg.isEmpty()) name else "$pkg.$name"
        }
    }
}
