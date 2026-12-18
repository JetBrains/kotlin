/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.impl.ZipHandler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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

/**
 * `lib.jar` of [dir], spelled behind a nonexistent directory. Windows resolves `..` before it looks at the disk, so there the path is a
 * file for `File.isFile` too; elsewhere it is not.
 */
internal fun jarBehindMissingDirectory(dir: Path): File =
    File(dir.toFile(), "missing/../lib.jar").also { if (!SystemInfo.isWindows) assertFalse(it.isFile) }

/** `CoreJarFileSystem` keeps the archives it opened; on Windows an open archive cannot be deleted with its `TempDir`. */
internal fun clearJarHandleCaches() {
    ZipHandler.clearFileAccessorCache()
}
