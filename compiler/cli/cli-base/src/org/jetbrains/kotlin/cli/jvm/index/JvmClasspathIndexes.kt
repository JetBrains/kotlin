/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.index

import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.JvmModuleMappings
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.index.nio.NioRootEntryFactory
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.config.useNioJvmDependenciesIndex

/**
 * The classpath indexes of a compiler environment, extended together when roots are added during a compilation (e.g. by scripting).
 *
 * [javaFileManagerIndex] serves the PSI Java view and always has VFS entries. With NIO entries enabled, [classFinderIndex] is a separate
 * index over the same roots whose roots get NIO entries where available ([NioRootEntryFactory]); otherwise it is [javaFileManagerIndex].
 * The roots of both are registered in [rootRegistry]. The NIO entries of jars read the archives owned by the FastJar file system
 * ([jarArchives]).
 */
class JvmClasspathIndexes(
    useNioEntries: Boolean,
    jarArchives: JarArchiveCache?,
    languageVersionSettings: LanguageVersionSettings,
) {

    constructor(configuration: CompilerConfiguration, jarFileSystem: VirtualFileSystem?) : this(
        configuration.useNioJvmDependenciesIndex && configuration.useJavaDirect,
        (jarFileSystem as? FastJarFileSystem)?.archives,
        configuration.languageVersionSettings,
    )

    /** What the roots of the indexes point to; the code creating a root registers it here. */
    val rootRegistry = JavaRootRegistry()

    val javaFileManagerIndex = JvmDependenciesDynamicCompoundIndex(shouldOnlyFindFirstClass = true)

    val classFinderIndex: JvmDependenciesDynamicCompoundIndex =
        if (useNioEntries) JvmDependenciesDynamicCompoundIndex(shouldOnlyFindFirstClass = true) else javaFileManagerIndex

    private val nioRootEntryFactory = NioRootEntryFactory(jarArchives, rootRegistry)

    /**
     * Whether the roots are added to the PSI Java view only on its first request (see [PsiClasspathRoots]): with NIO entries and FastJar,
     * so that jars read through NIO entries are not opened through the VFS as well. Until that request, PSI scopes of the project see no
     * library roots; hosts reading them directly call `ensurePsiClasspathRootsRegistered` of `KotlinCoreEnvironment` or of
     * `VfsBasedProjectEnvironment` first.
     */
    val defersPsiClasspath: Boolean = useNioEntries && jarArchives != null

    /** The entries of the roots of [classFinderIndex], also for reading root content outside the index (e.g. module descriptors). */
    val rootEntryFactory: JvmRootEntryFactory = if (useNioEntries) nioRootEntryFactory else rootRegistry.vfsEntries

    /** The `.kotlin_module` mappings of the roots, read through [rootEntryFactory]. */
    val moduleMappings = JvmModuleMappings(languageVersionSettings, rootEntryFactory)

    fun addRoots(roots: List<JavaRoot>): JvmDependenciesIndex {
        val index = JvmDependenciesIndexImpl(roots, rootRegistry.vfsEntries)
        javaFileManagerIndex.addIndex(index)
        if (classFinderIndex !== javaFileManagerIndex) classFinderIndex.addIndex(JvmDependenciesIndexImpl(roots, nioRootEntryFactory))
        return index
    }
}
