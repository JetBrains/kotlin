/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.KaptFlag
import org.jetbrains.kotlin.kapt.base.KaptOptions
import org.jetbrains.kotlin.kapt.base.util.KaptLogger
import org.jetbrains.kotlin.kapt.base.util.info
import java.io.File
import java.net.URI
import java.net.URLClassLoader
import java.util.zip.ZipFile

/**
 * Whether a processor needs javac, so that annotation processing over classfiles falls back to KAPT3 (Java stubs and javac). A
 * processor needs javac if a class of the classpath entry (jar or directory) that defines it references javac's own API
 * (`com.sun.source`, `com.sun.tools.javac`). The entry is found through the processors' class loader; no class is loaded. Only the
 * defining entries are read, not what the processors reach: Dagger reaches google-java-format, which uses javac's parser.
 */
internal object ClsJavacCheck {
    private const val SERVICE_FILE = "META-INF/services/javax.annotation.processing.Processor"
    private val JAVAC_PACKAGES = listOf("com/sun/source/", "com/sun/tools/javac/")

    /** In the incremental data directory: the last run's result for each jar, so that a run reads only the jars that changed. */
    private const val CACHE_FILE = "kapt-javac-check"

    /**
     * The stub task's check: returns true if a processor needs javac, logging each such processor and the check's time. Fails (returns
     * null after logging an error) if the stubs directory holds the outputs of a previous run that decided otherwise: an incremental run
     * would write Java stubs or origin files for the recompiled classes only.
     */
    fun needsJavacInStubTask(options: KaptOptions, logger: KaptLogger): Boolean? {
        val result = check(options)
        for (flagged in result.flagged) {
            logger.info { "Classfile annotation processing: falling back to stubs and javac: $flagged" }
        }
        logger.info {
            "Classfile annotation processing: javac check took ${result.millis} ms " +
                    "(${result.processors} processors, ${result.classes} classes)"
        }
        val needsJavac = result.flagged.isNotEmpty()
        val stubsDir = options.stubsOutputDir
        if (stubsDir.isDirectory && stubsDir.walkTopDown().any { it.isFile } && hasJavaStubs(stubsDir) != needsJavac) {
            val now = result.flagged.firstOrNull()?.let { "stubs and javac, $it" } ?: "classfiles"
            logger.error(
                "Classfile annotation processing: the processors' need for javac changed since the last build (now: $now); " +
                        "run a clean build"
            )
            return null
        }
        return needsJavac
    }

    /** [flagged] describes each processor that needs javac: the first javac class its entry references, and the class that does. */
    private class Result(val flagged: List<String>, val millis: Long, val processors: Int, val classes: Int)

    private class JavacReference(val javacClass: String, val fromClass: String)

    private fun check(options: KaptOptions): Result {
        val start = System.currentTimeMillis()
        val classpath = LinkedHashSet<File>(options.processingClasspath).apply {
            if (options[KaptFlag.INCLUDE_COMPILE_CLASSPATH]) addAll(options.compileClasspath)
        }.toList()
        val names = options.processors.ifEmpty { serviceNames(classpath) }
        // Lines `size lastModified path<TAB>javacClass fromClass`, with nothing after the tab for a jar without javac references.
        // Directories are not cached: their time does not change with their files.
        val cacheFile = options.incrementalDataOutputDir?.resolve(CACHE_FILE)
        val cache = cacheFile?.takeIf { it.isFile }?.readLines().orEmpty().associate { it.substringBefore('\t') to it.substringAfter('\t') }
        val newCache = LinkedHashMap<String, String>()
        val entries = LinkedHashMap<File, JavacReference?>()
        var classes = 0
        val flagged = ArrayList<String>()
        URLClassLoader(classpath.map { it.toURI().toURL() }.toTypedArray(), null).use { loader ->
            for (name in names) {
                val path = name.replace('.', '/') + ".class"
                val entry = loader.getResource(path)?.let { entryOf(it.toURI(), path) } ?: continue
                // Not getOrPut: it would read an entry with no javac reference again for every processor it defines.
                val reference = if (entry in entries) entries[entry] else {
                    val key = if (entry.isFile) "${entry.length()} ${entry.lastModified()} $entry" else null
                    val cached = key?.let { cache[it] }
                    val found = if (cached != null) {
                        cached.takeIf { it.isNotEmpty() }?.split(' ')?.let { JavacReference(it[0], it[1]) }
                    } else {
                        val [count, found] = javacReference(entry)
                        classes += count
                        found
                    }
                    if (key != null) newCache[key] = found?.let { "${it.javacClass} ${it.fromClass}" }.orEmpty()
                    entries[entry] = found
                    found
                }
                if (reference == null) continue
                val inClass = if (reference.fromClass != name) " (in ${reference.fromClass})" else ""
                flagged += "$name references ${reference.javacClass}$inClass"
            }
        }
        cacheFile?.apply { parentFile.mkdirs() }?.writeText(newCache.entries.joinToString("") { "${it.key}\t${it.value}\n" })
        return Result(flagged, System.currentTimeMillis() - start, names.size, classes)
    }

    /** Whether the stubs directory has Java stubs: the stubs mode fell back to KAPT3 (it always writes `NonExistentClass.java`). */
    fun hasJavaStubs(stubsDir: File): Boolean =
        stubsDir.isDirectory && stubsDir.walkTopDown().any { it.isFile && it.name.endsWith(".java") }

    private fun serviceNames(classpath: List<File>): List<String> {
        val names = LinkedHashSet<String>()
        fun add(text: String) = text.lineSequence().map { it.substringBefore('#').trim() }.filterTo(names) { it.isNotEmpty() }
        for (file in classpath) {
            when {
                file.isDirectory -> file.resolve(SERVICE_FILE).takeIf { it.isFile }?.let { add(it.readText()) }
                file.isFile && file.extension.equals("jar", ignoreCase = true) -> ZipFile(file).use { zip ->
                    zip.getEntry(SERVICE_FILE)?.let { add(zip.getInputStream(it).bufferedReader().readText()) }
                }
            }
        }
        return names.toList()
    }

    /** The jar or the directory of a class resource. */
    private fun entryOf(uri: URI, path: String): File? = when (uri.scheme) {
        "jar" -> File(URI(uri.rawSchemeSpecificPart.substringBefore("!/")))
        "file" -> File(uri).path.removeSuffix(path.replace('/', File.separatorChar)).let(::File)
        else -> null
    }

    /** The number of classes read and the first reference to javac's API in the entry's classes, if any. */
    private fun javacReference(entry: File): Pair<Int, JavacReference?> {
        var count = 0
        fun check(bytes: ByteArray, path: String): JavacReference? {
            count++
            val text = String(bytes, Charsets.ISO_8859_1)
            val start = JAVAC_PACKAGES.map { text.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: return null
            // The internal name runs to the end of the constant (`;` of a descriptor, `<` of a signature, or the next constant's bytes).
            var end = start
            while (end < text.length && text[end].let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "/\$_" }) end++
            return JavacReference(text.substring(start, end).replace('/', '.'), path.removeSuffix(".class").replace('/', '.'))
        }
        if (entry.isDirectory) {
            for (file in entry.walkTopDown()) {
                if (!file.isFile || !file.name.endsWith(".class")) continue
                check(file.readBytes(), file.relativeTo(entry).invariantSeparatorsPath)?.let { return count to it }
            }
        } else if (entry.isFile) {
            ZipFile(entry).use { zip ->
                for (zipEntry in zip.entries()) {
                    if (!zipEntry.name.endsWith(".class")) continue
                    check(zip.getInputStream(zipEntry).use { it.readBytes() }, zipEntry.name)?.let { return count to it }
                }
            }
        }
        return count to null
    }
}
