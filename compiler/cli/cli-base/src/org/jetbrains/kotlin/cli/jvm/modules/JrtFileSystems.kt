/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.modules

import com.intellij.util.containers.ConcurrentFactoryMap
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import java.net.URI
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.exists
import kotlin.io.path.invariantSeparatorsPathString

/** The `jrt` file systems of the JDK images, cached per JDK home and shared by the NIO entries and [CoreJrtFileSystem]. */
object JrtFileSystems {
    private fun loadJrtFsJar(jdkHome: Path): Path? =
        jdkHome.resolve("lib/jrt-fs.jar").takeIf { it.exists() }

    fun isModularJdk(jdkHome: Path): Boolean =
        loadJrtFsJar(jdkHome) != null

    /**
     * The spelling of [jdkHome] in the paths of the `jrt` roots: absolute and normalized (see [toAbsoluteRootPath]),
     * `/`-separated. The file systems are cached by this string, so every component that looks up the modules of one JDK
     * must spell its home this way to share them.
     */
    fun jdkHomePath(jdkHome: Path): String = jdkHome.toAbsoluteRootPath().invariantSeparatorsPathString

    fun fileSystem(jdkHomePath: String): FileSystem? = cache[jdkHomePath]

    fun imageRoot(jdkHomePath: String): Path? = fileSystem(jdkHomePath)?.getPath("")

    private val cache = ConcurrentFactoryMap.createMap<String, FileSystem?> { jdkHomePath ->
        val jdkHome = Paths.get(jdkHomePath)
        if (!isModularJdk(jdkHome)) return@createMap null
        // To load the jrt-fs of jdkHome rather than of the runtime JDK, its "java.home" path should be provided
        FileSystems.newFileSystem(URI.create("jrt:/"), mapOf("java.home" to jdkHome.toAbsolutePath().toString()))
    }
}
