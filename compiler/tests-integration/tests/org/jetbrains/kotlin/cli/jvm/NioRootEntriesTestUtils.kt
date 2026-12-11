/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream

internal fun assumeJdk11OrNewer() {
    val specificationVersion = System.getProperty("java.specification.version") // "1.8" on JDK 8, "11"+ on JDK 9+
    val featureVersion = specificationVersion.removePrefix("1.").substringBefore('.').toInt()
    assumeTrue(featureVersion >= 11, "the test JVM must be JDK 11 or newer: $specificationVersion")
}

internal fun javac(vararg args: String) {
    val exitCode = ToolProvider.getSystemJavaCompiler().run(null, null, null, *args)
    assertEquals(0, exitCode, "javac failed: ${args.joinToString(" ")}")
}

internal fun zipDir(dir: Path, target: Path, manifest: Manifest? = null): Path {
    target.parent.createDirectories()
    val stream = if (manifest != null) JarOutputStream(target.outputStream(), manifest) else ZipOutputStream(target.outputStream())
    stream.use { out ->
        Files.walk(dir).use { paths ->
            paths.filter { Files.isRegularFile(it) }.sorted().forEach { file ->
                out.putNextEntry(ZipEntry(dir.relativize(file).toString().replace(File.separatorChar, '/')))
                Files.newInputStream(file).use { it.copyTo(out) }
                out.closeEntry()
            }
        }
    }
    return target
}
