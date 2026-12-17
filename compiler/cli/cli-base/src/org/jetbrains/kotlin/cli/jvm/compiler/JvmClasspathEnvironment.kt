/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.mock.MockProject
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileSystem
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.config.KotlinSourceRoot
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.JarArchiveCache
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.index.JavaRoot
import org.jetbrains.kotlin.cli.jvm.index.JvmClasspathIndexes
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleResolver
import org.jetbrains.kotlin.cli.jvm.modules.parseJavaModulePatch
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import org.jetbrains.kotlin.jvm.environment.toAbsoluteRootPath
import org.jetbrains.kotlin.load.java.structure.JavaClass
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassFileIndex
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryClassSignatureParser
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryJavaClasses
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.readBinaryJavaClass
import org.jetbrains.kotlin.load.kotlin.KotlinClassFinder
import org.jetbrains.kotlin.load.kotlin.MetadataFinderFactory
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinderFactory
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleResolver
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

/**
 * The classpath of a JVM compilation: its indexes, the Java module finder and resolver, and the Kotlin class finder factory, built
 * from the configuration's content roots.
 *
 * It does not own the jar archives opened through its index: they belong to [jarArchives].
 */
class JvmClasspathEnvironment(
    private val configuration: CompilerConfiguration,
    jarFileSystem: VirtualFileSystem? = null,
    locationToVirtualFile: ((JvmRootLocation) -> VirtualFile?)? = null,
    jarArchives: JarArchiveCache? = (jarFileSystem as? FastJarFileSystem)?.archives,
) : JvmCompilationEnvironment {
    private val useNioEntries = configuration.useNioJvmDependenciesIndex && configuration.useJavaDirect

    private val readsArchives = (useNioEntries && jarArchives != null) || locationToVirtualFile != null

    val classpathIndexes = JvmClasspathIndexes(useNioEntries, jarArchives, configuration.languageVersionSettings)

    val javaModuleFinder = CliJavaModuleFinder(
        configuration.jdkHome, configuration, ::findClassOnClasspath, configuration.jdkRelease,
        classpathIndexes.rootRegistry, classpathIndexes.rootEntryFactory,
    )

    val classpathRootsResolver = ClasspathRootsResolver(
        configuration,
        additionalModules = configuration.additionalJavaModules,
        locationToVirtualFile ?: { null },
        javaModuleFinder,
        requireStdlibModule = !configuration.allowKotlinPackage,
        outputDirectory(configuration)?.let { JvmClasspathRootId.of(Paths.get(it)) },
        ::findClassOnClasspath,
        configuration.jdkRelease,
        hasKotlinSources = configuration.contentRoots.any { it is KotlinSourceRoot },
        rootRegistry = classpathIndexes.rootRegistry,
        rootEntries = classpathIndexes.rootEntryFactory,
    )

    val initialRoots: List<JavaRoot>
    val singleJavaFileRoots: List<JavaRoot>

    val kotlinClassFinderFactory: CliVirtualFileFinderFactory
    val javaModuleResolver: CliJavaModuleResolver

    val binaryClassFileIndex: BinaryClassFileIndex

    private val currentRoots = ArrayList<JavaRoot>()

    val packagePartProviders: List<JvmPackagePartProvider>
        field = ArrayList<JvmPackagePartProvider>()

    private val rootsAddedHooks = ArrayList<(List<JvmClasspathRootId>) -> Unit>()

    private val classesOnClasspath = BinaryJavaClasses()
    private val signatureParser = BinaryClassSignatureParser()

    init {
        checkArchivesReadable(configuration.contentRoots, atCreation = true)
        val [roots, javaModules, singleFileRoots] = classpathRootsResolver.convertClasspathRoots(configuration.contentRoots)
        initialRoots = roots
        singleJavaFileRoots = singleFileRoots
        currentRoots.addAll(roots)

        classpathIndexes.addRoots(roots)

        kotlinClassFinderFactory = CliVirtualFileFinderFactory(
            classpathIndexes.classFinderIndex,
            enableSearchInCtSym = configuration.jdkRelease != null,
            configuration.perfManager,
            vfsIndex = classpathIndexes.javaFileManagerIndex,
        )
        binaryClassFileIndex = kotlinClassFinderFactory.binaryClassFileIndex()
        javaModuleResolver = CliJavaModuleResolver(
            classpathRootsResolver.javaModuleGraph, javaModules, javaModuleFinder.systemModules.toList(),
            kotlinClassFinderFactory.create(JvmClasspath.ProjectLibraries()),
            classpathIndexes.rootRegistry,
            classpathRootsResolver.javaModuleAccess,
        )
    }

    override fun getKotlinClassFinder(classpath: JvmClasspath): KotlinClassFinder = kotlinClassFinderFactory.create(classpath)

    override fun getJavaModuleResolver(): JavaModuleResolver = javaModuleResolver

    /**
     * Adds the roots of [contentRoots] which are not on the classpath yet: indexes them, adds them to the package part providers and adds
     * [contentRoots] to the configuration. Used for the classpath which grows during a compilation, e.g. by the dependencies of scripts.
     *
     * It does not update the Java module graph: [javaModuleResolver] does not see the modules of the added roots.
     *
     * @return the ids of the added roots, in classpath order; `null` if all roots were on the classpath already.
     */
    fun updateClasspath(contentRoots: List<ContentRoot>): List<JvmClasspathRootId>? {
        if (contentRoots.isEmpty()) return null
        checkArchivesReadable(contentRoots, atCreation = false)
        val convertedRoots = classpathRootsResolver.convertClasspathRoots(contentRoots).roots
        if (convertedRoots.isEmpty()) return null
        val newRoots = convertedRoots - currentRoots.toSet()
        if (newRoots.isEmpty()) return null

        val unindexedRoots = classpathIndexes.javaFileManagerIndex.getUnindexedRoots(newRoots)
        if (unindexedRoots.isEmpty()) return null

        val newIndex = classpathIndexes.addRoots(unindexedRoots)
        currentRoots.addAll(newRoots)
        for (packagePartProvider in packagePartProviders) {
            packagePartProvider.addRoots(newRoots, configuration)
        }
        configuration.addAll(CLIConfigurationKeys.CONTENT_ROOTS, contentRoots - configuration.contentRoots.toSet())

        val rootIds = newIndex.indexedRoots.map(JavaRoot::id).toList()
        for (hook in rootsAddedHooks) {
            hook(rootIds)
        }
        return rootIds
    }

    fun onRootsAdded(hook: (List<JvmClasspathRootId>) -> Unit) {
        rootsAddedHooks += hook
    }

    private class IndexedRootIds(val version: Int, val ids: Set<JvmClasspathRootId>)

    @Volatile
    private var indexedRootIds: IndexedRootIds? = null

    /** Whether [rootId] is a root of the classpath now, including the roots added by [updateClasspath]. */
    fun isIndexedRoot(rootId: JvmClasspathRootId): Boolean {
        val index = classpathIndexes.javaFileManagerIndex
        val version = index.version
        val ids = indexedRootIds?.takeIf { it.version == version }?.ids
            ?: index.indexedRoots.mapTo(HashSet(), JavaRoot::id).also { indexedRootIds = IndexedRootIds(version, it) }
        return rootId in ids
    }

    override fun getPackagePartProvider(classpath: JvmClasspath): JvmPackagePartProvider =
        JvmPackagePartProvider(classpathIndexes.moduleMappings, classpath).apply {
            addRoots(currentRoots, configuration)
            packagePartProviders += this
        }

    private fun checkArchivesReadable(contentRoots: List<ContentRoot>, atCreation: Boolean) {
        if (readsArchives) return
        fun reject(archive: String): Nothing = error(
            "The archive $archive is on the classpath, but this environment cannot read archives: " +
                    "it needs jarArchives (with NIO entries) or locationToVirtualFile"
        )

        for (root in contentRoots) {
            // A VirtualJvmClasspathRoot is read through its own file; a Java source root is not an archive.
            val file = when (root) {
                is JvmClasspathRoot -> root.file
                is JvmModulePathRoot -> root.file
                else -> continue
            }
            // The roots resolver reads the normalized path, which may be a file even when the path is not (`missing/../lib.jar`).
            if (Files.isRegularFile(file.toPath().toAbsoluteRootPath())) reject("'$file'")
        }
        if (!atCreation) return
        if (configuration.jdkRelease != null) reject("'ct.sym' of -Xjdk-release=${configuration.jdkRelease}")
        // Unlike the roots, the paths of -Xpatch-module are left out unless they exist as given (see JavaModuleOptionsResolver).
        for (patch in configuration.getList(JVMConfigurationKeys.JAVA_MODULE_PATCHES)) {
            parseJavaModulePatch(patch)?.second?.map(::File)?.firstOrNull(File::isFile)?.let { reject("'$it' of -Xpatch-module") }
        }
    }

    private fun findClassOnClasspath(classId: ClassId): JavaClass? {
        val classFile = binaryClassFileIndex.findTopLevelClassFiles(classId.outermostClassId).firstOrNull() ?: return null
        return readBinaryJavaClass(
            classId, classFile, classFileContent = null, outerClassFromRequest = null, classesOnClasspath, signatureParser,
            findOuterClass = ::findClassOnClasspath,
            resolveCrossReference = ::findClassOnClasspath,
        )
    }

    /** Registers the objects as the project services read by the PSI Java view and the code shared with the Analysis API. */
    fun registerProjectServices(project: MockProject) {
        project.registerService(JvmClasspathEnvironment::class.java, this)
        project.registerService(JavaModuleResolver::class.java, javaModuleResolver)
        project.registerService(VirtualFileFinderFactory::class.java, kotlinClassFinderFactory)
        project.registerService(MetadataFinderFactory::class.java, CliMetadataFinderFactory(kotlinClassFinderFactory))
    }
}

private fun outputDirectory(configuration: CompilerConfiguration): String? =
    configuration.modules.singleOrNull()?.getOutputDirectory() ?: configuration.outputDirectory?.absolutePath
