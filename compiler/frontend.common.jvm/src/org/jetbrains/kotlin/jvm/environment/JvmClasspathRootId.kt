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
 * (the JDK `ct.sym` roots of `-Xjdk-release`, an in-memory root of a host at the path of another root) gets a synthetic
 * id instead, which may contain `!/`; such a root is never named by a path on a user's classpath, so its id only ever
 * has to be unique.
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
 * This path made absolute and normalized. `..` is removed from the text, as by the other components that spell classpath roots
 * (e.g. the virtual file systems and the scripting module data), so that all of them spell a root the same way.
 */
fun Path.toAbsoluteRootPath(): Path = toAbsolutePath().normalize()

/** The [VirtualFile] must itself be a classpath root, not a file or directory nested under one. */
fun VirtualFile.asJvmClasspathRootId(): JvmClasspathRootId =
    JvmClasspathRootId(path.removeSuffix(JAR_SEPARATOR).trimEnd('/'))
