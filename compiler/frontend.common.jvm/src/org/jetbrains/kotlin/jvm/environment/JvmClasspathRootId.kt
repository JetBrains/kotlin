/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.jvm.environment

import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.io.URLUtil.JAR_SEPARATOR
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/**
 * The identity of one JVM classpath root — a directory or a `.jar`/`.jmod` file, as it is spelled on the
 * compiler's classpath.
 *
 * [id] is the path of the root as a virtual file system spells it: absolute (see [toAbsoluteRootPath]), `/`-separated,
 * without a trailing separator and without the archive separator `!/`. A root which shares its path with other roots
 * (the JDK `ct.sym` roots of `-Xjdk-release`) gets a synthetic id instead, which may contain `!/`; such a root
 * never appears on a user's classpath, so it only ever has to be unique.
 */
@JvmInline
value class JvmClasspathRootId(val id: String) {
    override fun toString(): String = id

    companion object {
        fun of(root: Path): JvmClasspathRootId =
            JvmClasspathRootId(root.toAbsoluteRootPath().invariantSeparatorsPathString.trimEnd('/'))
    }
}

/**
 * This path made absolute, and normalized unless it contains `..`: the file system resolves `..` after following a symbolic link,
 * so removing `link/..` from the text could name another directory.
 */
fun Path.toAbsoluteRootPath(): Path {
    val absolute = toAbsolutePath()
    return if (absolute.any { it.toString() == ".." }) absolute else absolute.normalize()
}

/** The [VirtualFile] must itself be a classpath root, not a file or directory nested under one. */
fun VirtualFile.asJvmClasspathRootId(): JvmClasspathRootId =
    JvmClasspathRootId(path.removeSuffix(JAR_SEPARATOR).trimEnd('/'))
