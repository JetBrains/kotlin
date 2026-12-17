/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir.util

import com.intellij.openapi.vfs.StandardFileSystems
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals
import org.jetbrains.kotlin.library.KlibConstants.KLIB_FILE_EXTENSION
import java.nio.file.Path
import kotlin.io.path.extension

/**
 * Returns the path from which the KLib with this binary root can be loaded, since KLibs can only be loaded from paths:
 *
 * - For the root of a KLib archive in the JAR file system, the path of the archive.
 * - For a directory, its path, as it might be an unpacked KLib.
 *
 * Returns `null` for other roots, and for roots without a path, such as in-memory ones.
 */
@LLFirInternals
fun VirtualFile.toKlibPathOrNull(): Path? {
    if (fileSystem.protocol == StandardFileSystems.JAR_PROTOCOL) {
        val archivePath = VfsUtilCore.getVirtualFileForJar(this)?.nioPathOrNull() ?: return null
        return archivePath.takeIf { it.extension.lowercase() == KLIB_FILE_EXTENSION }
    }
    return if (isDirectory) nioPathOrNull() else null
}

/**
 * The same as the platform's `toNioPathOrNull`, which ProGuard strips from `kotlin-compiler-embeddable`, while it keeps the members of
 * [VirtualFile].
 */
private fun VirtualFile.nioPathOrNull(): Path? = runCatching { toNioPath() }.getOrNull()
