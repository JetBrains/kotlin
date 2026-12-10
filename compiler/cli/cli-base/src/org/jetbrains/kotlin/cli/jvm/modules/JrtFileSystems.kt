/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.modules

import com.intellij.util.containers.ConcurrentFactoryMap
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import java.io.File
import java.net.URI
import java.net.URLClassLoader
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

/** The `jrt` file systems of the JDK images, cached per JDK home and shared by the NIO entries and [CoreJrtFileSystem]. */
object JrtFileSystems {
    private fun loadJrtFsJar(jdkHome: File): File? =
        File(jdkHome, "lib/jrt-fs.jar").takeIf(File::exists)

    fun isModularJdk(jdkHome: File): Boolean =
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
        val jdkHome = File(jdkHomePath)
        val jrtFsJar = loadJrtFsJar(jdkHome) ?: return@createMap null
        val rootUri = URI.create("jrt:/")
        /*
          The ClassLoader, that was used to load JRT FS Provider actually lives as long as current thread due to ThreadLocal leak in jrt-fs,
          See https://bugs.openjdk.java.net/browse/JDK-8260621
          So that cache allows us to avoid creating too many classloaders for same JDK and reduce severity of that leak
        */
        if (isAtLeastJava9()) {
            // If the runtime JDK is set to 9+ it has JrtFileSystemProvider,
            // but to load proper jrt-fs (one that is pointed by jdkHome) we should provide "java.home" path
            FileSystems.newFileSystem(rootUri, mapOf("java.home" to jdkHome.absolutePath))
        } else {
            val classLoader = URLClassLoader(arrayOf(jrtFsJar.toURI().toURL()), null)
            // If the runtime JDK is set to <9, there are no JrtFileSystemProvider,
            // we should create classloader with jrt-fs.jar, and DO NOT NEED to pass "java.home" path,
            // as otherwise it will incur additional classloader creation
            FileSystems.newFileSystem(rootUri, emptyMap<String, Nothing>(), classLoader)
        }
    }
}
