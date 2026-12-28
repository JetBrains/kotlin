/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.impl.jar.CoreJarFileSystem
import com.intellij.psi.search.ProjectScope
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.config.ContentRoot
import org.jetbrains.kotlin.cli.common.contentRoots
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.JvmClasspathEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.jvm.config.VirtualJvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoot
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.useFastJarFileSystem
import org.jetbrains.kotlin.extensions.CompilerConfigurationExtension
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModule
import org.jetbrains.kotlin.resolve.jvm.modules.JavaModuleInfo
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.writeText

/**
 * A [JvmClasspathEnvironment] is built without a project: with NIO entries over archives of its own, it reads the classpath and the
 * module path without asking for a virtual file, and resolves the annotations of a compiled `module-info` through its binary classes.
 */
class JvmClasspathEnvironmentWithoutProjectTest {
    @AfterEach
    fun releaseJarHandles() {
        clearJarHandleCaches()
    }

    @Test
    fun classpathAndModulesAreReadWithoutVirtualFiles(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("module-info.java").writeText("@Deprecated module lib { exports lib; }")
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("module-info.java").toString(), sources.resolve("lib/A.java").toString())
        val jar = zipDir(classes, tmp.resolve("lib.jar"))

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(jar.toFile()))
            put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, listOf("lib"))
            addJvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
        }
        val jarArchives = checkNotNull(FastJarFileSystem.createArchiveCacheIfUnmappingPossible())
        try {
            val environment = JvmClasspathEnvironment(configuration, jarArchives = jarArchives)

            val module = environment.javaModuleFinder.findModule("lib") as JavaModule.Explicit
            val annotation = module.moduleInfo.annotations.single()
            assertEquals(ClassId.topLevel(FqName("java.lang.Deprecated")), annotation.classId)
            assertEquals(FqName("java.lang.Deprecated"), annotation.resolve()?.fqName)

            val unit = ClassId.topLevel(FqName("kotlin.Unit"))
            val classFinder = environment.getKotlinClassFinder(JvmClasspath.ProjectLibraries())
            assertNotNull(classFinder.findKotlinClassOrContent(unit, MetadataVersion.INSTANCE))
            assertSame(environment.javaModuleResolver, environment.getJavaModuleResolver())

            assertEquals(emptySet<Any>(), environment.classpathIndexes.rootRegistry.rootsWithResolvedFiles)
            assertTrue(jarArchives.cachedArchivePaths.any { it.fileName.toString() == "lib.jar" }, "${jarArchives.cachedArchivePaths}")
        } finally {
            jarArchives.clear()
        }
    }

    /** Without archives of its own and without a virtual file lookup, a jar on the classpath is an error, not an empty root. */
    @Test
    fun jarWithoutReaderIsRejected() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            addJvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
        }
        val error = assertThrows<IllegalStateException> { JvmClasspathEnvironment(configuration) }
        assertTrue(error.message!!.contains("cannot read"), error.message)
    }

    /** The same holds for a jar added during the compilation; an empty update changes nothing. */
    @Test
    fun addedJarWithoutReaderIsRejected() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val versionBefore = environment.binaryClassFileIndex.classpathVersion
        assertEquals(null, environment.updateClasspath(emptyList()))
        assertEquals(versionBefore, environment.binaryClassFileIndex.classpathVersion)

        val error = assertThrows<IllegalStateException> {
            environment.updateClasspath(listOf(JvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())))
        }
        assertTrue(error.message!!.contains("cannot read"), error.message)
    }

    /** A modular jar on the module path is an archive root like a jar on the classpath, and is rejected before its module is read. */
    @Test
    fun modularJarOnModulePathWithoutReaderIsRejected(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("module-info.java").writeText("module lib { exports lib; }")
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("module-info.java").toString(), sources.resolve("lib/A.java").toString())
        val jar = zipDir(classes, tmp.resolve("lib.jar"))

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(jar.toFile()))
            put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, listOf("ALL-MODULE-PATH"))
        }
        val error = assertThrows<IllegalStateException> { JvmClasspathEnvironment(configuration) }
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
        assertTrue(error.message!!.contains("lib.jar"), error.message)
    }

    /** The same holds for a modular jar added to the module path during the compilation. */
    @Test
    fun addedModularJarWithoutReaderIsRejected(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("module-info.java").writeText("module lib { exports lib; }")
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("module-info.java").toString(), sources.resolve("lib/A.java").toString())
        val jar = zipDir(classes, tmp.resolve("lib.jar"))

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val error = assertThrows<IllegalStateException> {
            environment.updateClasspath(listOf(JvmModulePathRoot(jar.toFile())))
        }
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
        assertTrue(error.message!!.contains("lib.jar"), error.message)
    }

    /** A jar behind a nonexistent directory is not a file for `File.isFile`, but the resolver normalizes the path and reads it as an archive. */
    @Test
    fun jarBehindNonexistentDirectoryWithoutReaderIsRejected(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("lib/A.java").toString())
        zipDir(classes, tmp.resolve("lib.jar"))
        val jarBehindMissingDirectory = jarBehindMissingDirectory(tmp)

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            addJvmClasspathRoot(jarBehindMissingDirectory)
        }
        val error = assertThrows<IllegalStateException> { JvmClasspathEnvironment(configuration) }
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
        assertTrue(error.message!!.contains("lib.jar"), error.message)
    }

    /** The same holds for a modular jar behind a nonexistent directory on the module path. */
    @Test
    fun modularJarBehindNonexistentDirectoryWithoutReaderIsRejected(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("module-info.java").writeText("module lib { exports lib; }")
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("module-info.java").toString(), sources.resolve("lib/A.java").toString())
        zipDir(classes, tmp.resolve("lib.jar"))
        val jarBehindMissingDirectory = jarBehindMissingDirectory(tmp)

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(jarBehindMissingDirectory))
            put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, listOf("ALL-MODULE-PATH"))
        }
        val error = assertThrows<IllegalStateException> { JvmClasspathEnvironment(configuration) }
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
        assertTrue(error.message!!.contains("lib.jar"), error.message)
    }

    /** The same holds for a jar behind a nonexistent directory added to the classpath during the compilation. */
    @Test
    fun addedJarBehindNonexistentDirectoryWithoutReaderIsRejected(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("lib/A.java").toString())
        zipDir(classes, tmp.resolve("lib.jar"))
        val jarBehindMissingDirectory = jarBehindMissingDirectory(tmp)

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val error = assertThrows<IllegalStateException> {
            environment.updateClasspath(listOf(JvmClasspathRoot(jarBehindMissingDirectory)))
        }
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
        assertTrue(error.message!!.contains("lib.jar"), error.message)
    }

    /** `-Xjdk-release` needs the `ct.sym` archive too: it is rejected before `ct.sym` is read and reported missing. */
    @Test
    fun jdkReleaseWithoutReaderIsRejectedBeforeCtSymIsRead(@TempDir tmp: Path) {
        tmp.resolve("lib").createDirectories()
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, tmp.toFile())
            put(JVMConfigurationKeys.JDK_RELEASE, 11)
        }
        val error = assertThrows<IllegalStateException> { JvmClasspathEnvironment(configuration) }
        assertTrue(error.message!!.contains("ct.sym"), error.message)
        assertTrue(error.message!!.contains("cannot read archives"), error.message)
    }

    /** A root with the virtual file of its own is read through that file, without the archive readers of the environment. */
    @Test
    fun virtualJarRootWithoutReaderIsRead(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("lib/A.java").toString())
        val jar = zipDir(classes, tmp.resolve("lib.jar"))

        val jarRootPath = jar.invariantSeparatorsPathString + "!/"
        val jarRoot = checkNotNull(CoreJarFileSystem().findFileByPath(jarRootPath)) { "not in the VFS: $jarRootPath" }
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            add(CLIConfigurationKeys.CONTENT_ROOTS, VirtualJvmClasspathRoot(jarRoot, isSdkRoot = false))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val classFiles = environment.binaryClassFileIndex.findTopLevelClassFiles(ClassId.topLevel(FqName("lib.A")))
        assertTrue(classFiles.isNotEmpty(), "lib.A is not read through the virtual file of its root")
    }

    /** The annotation of a compiled `module-info` is read without its class and resolved through the binary classes of the classpath. */
    @Test
    fun moduleInfoAnnotationIsResolvedThroughBinaryClasses(@TempDir tmp: Path) {
        val annSources = tmp.resolve("ann-src").createDirectories()
        annSources.resolve("module-info.java").writeText("module ann { exports ann; }")
        annSources.resolve("ann").createDirectories().resolve("Marker.java").writeText(
            "package ann; import java.lang.annotation.*; " +
                "@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.MODULE) public @interface Marker {}",
        )
        val annClasses = tmp.resolve("ann-classes")
        javac(
            "-d", annClasses.toString(),
            annSources.resolve("module-info.java").toString(), annSources.resolve("ann/Marker.java").toString(),
        )
        // The classes of `ann` reach the classpath as a plain jar, without the `module-info.class` of their module.
        val annJarClasses = tmp.resolve("ann-jar-classes")
        Files.copy(
            annClasses.resolve("ann/Marker.class"),
            annJarClasses.resolve("ann").createDirectories().resolve("Marker.class"),
        )
        val annJar = zipDir(annJarClasses, tmp.resolve("ann.jar"))

        val libSources = tmp.resolve("lib-src").createDirectories()
        libSources.resolve("module-info.java").writeText("@ann.Marker module lib { requires static ann; exports lib; }")
        libSources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val libClasses = tmp.resolve("lib-classes")
        javac(
            "--module-path", annClasses.toString(), "-d", libClasses.toString(),
            libSources.resolve("module-info.java").toString(), libSources.resolve("lib/A.java").toString(),
        )
        val libJar = zipDir(libClasses, tmp.resolve("lib.jar"))

        val jarArchives = checkNotNull(FastJarFileSystem.createArchiveCacheIfUnmappingPossible())
        try {
            fun moduleInfoOf(annotationRoots: List<ContentRoot>): JavaModuleInfo {
                val configuration = KotlinTestUtils.newConfiguration().apply {
                    put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
                    add(CLIConfigurationKeys.CONTENT_ROOTS, JvmModulePathRoot(libJar.toFile()))
                    put(JVMConfigurationKeys.ADDITIONAL_JAVA_MODULES, listOf("lib"))
                    for (annotationRoot in annotationRoots) add(CLIConfigurationKeys.CONTENT_ROOTS, annotationRoot)
                    addJvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
                }
                val environment = JvmClasspathEnvironment(configuration, jarArchives = jarArchives)
                return (environment.javaModuleFinder.findModule("lib") as JavaModule.Explicit).moduleInfo
            }

            val annotation = moduleInfoOf(listOf(JvmClasspathRoot(annJar.toFile()))).annotations.single()
            assertEquals(ClassId.topLevel(FqName("ann.Marker")), annotation.classId)
            assertEquals(FqName("ann.Marker"), annotation.resolve()?.fqName)

            // The annotation as a Java source only, in a plain (non-modular) source root.
            val annPlainSources = tmp.resolve("ann-plain-src").createDirectories()
            Files.copy(annSources.resolve("ann/Marker.java"), annPlainSources.resolve("ann").createDirectories().resolve("Marker.java"))
            val unresolved = moduleInfoOf(listOf(JavaSourceRoot(annPlainSources.toFile(), null))).annotations.single()
            assertEquals(ClassId.topLevel(FqName("ann.Marker")), unresolved.classId, "the annotation is kept without its class")
            assertNull(unresolved.resolve())
        } finally {
            jarArchives.clear()
        }
    }

    /** Roots added during the compilation reach the index, the package part providers created before and the hooks. */
    @Test
    fun classpathGrowsWithoutProject(@TempDir tmp: Path) {
        // A root with the module mapping of the standard library, which has package parts in `kotlin`.
        val added = tmp.resolve("added").createDirectories()
        FileSystems.newFileSystem(ForTestCompileRuntime.runtimeJarForTests().toPath(), null as ClassLoader?).use { stdlib ->
            Files.copy(
                stdlib.getPath("META-INF/kotlin-stdlib.kotlin_module"),
                added.resolve("META-INF").createDirectories().resolve("added.kotlin_module"),
            )
        }

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val provider = environment.getPackagePartProvider(JvmClasspath.ProjectLibraries())
        val versionBefore = environment.binaryClassFileIndex.classpathVersion
        val addedRootIds = ArrayList<JvmClasspathRootId>()
        environment.onRootsAdded { addedRootIds += it }

        val rootIds = environment.updateClasspath(listOf(JvmClasspathRoot(added.toFile())))

        assertEquals(listOf(JvmClasspathRootId.of(added)), rootIds)
        assertEquals(rootIds, addedRootIds)
        assertTrue(environment.binaryClassFileIndex.classpathVersion != versionBefore)
        assertTrue(provider.findPackageParts("kotlin").isNotEmpty(), "the provider created before sees the added root")
        assertTrue(configuration.getList(CLIConfigurationKeys.CONTENT_ROOTS).any { (it as? JvmClasspathRoot)?.file == added.toFile() })

        assertEquals(null, environment.updateClasspath(listOf(JvmClasspathRoot(added.toFile()))))
        assertEquals(1, addedRootIds.size)
    }

    /** The package part providers created before and after the classpath grows see the same parts of the added root. */
    @Test
    fun providersCreatedBeforeAndAfterAClasspathUpdateSeeTheSameParts(@TempDir tmp: Path) {
        // A root with the module mapping of the standard library, which has package parts in `kotlin`.
        val added = tmp.resolve("added").createDirectories()
        FileSystems.newFileSystem(ForTestCompileRuntime.runtimeJarForTests().toPath(), null as ClassLoader?).use { stdlib ->
            Files.copy(
                stdlib.getPath("META-INF/kotlin-stdlib.kotlin_module"),
                added.resolve("META-INF").createDirectories().resolve("added.kotlin_module"),
            )
        }

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        val environment = JvmClasspathEnvironment(configuration)
        val providerCreatedBefore = environment.getPackagePartProvider(JvmClasspath.ProjectLibraries())
        environment.updateClasspath(listOf(JvmClasspathRoot(added.toFile())))
        val providerCreatedAfter = environment.getPackagePartProvider(JvmClasspath.ProjectLibraries())

        val partsBefore = providerCreatedBefore.findPackageParts("kotlin")
        val partsAfter = providerCreatedAfter.findPackageParts("kotlin")
        assertTrue("kotlin/ExceptionsKt__ExceptionsKt" in partsBefore, "$partsBefore")
        assertTrue("kotlin/ExceptionsKt__ExceptionsKt" in partsAfter, "$partsAfter")
        assertEquals(partsBefore, partsAfter)
    }

    /** The factory builds the classpath without a project environment, and the project environment on request over the same one. */
    @Test
    fun factoryCreatesProjectEnvironmentOnDemand() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            addJvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
        }
        val disposable = Disposer.newDisposable("factoryCreatesProjectEnvironmentOnDemand")
        try {
            val factory = JvmCompilerEnvironmentFactory(configuration, disposable)
            val classpathEnvironment = factory.classpathEnvironment
            val unit = ClassId.topLevel(FqName("kotlin.Unit"))
            val classFinder = classpathEnvironment.getKotlinClassFinder(JvmClasspath.ProjectLibraries())
            assertNotNull(classFinder.findKotlinClassOrContent(unit, MetadataVersion.INSTANCE))
            assertFalse(factory.isProjectEnvironmentCreated)

            val projectEnvironment = factory.projectEnvironment
            assertTrue(factory.isProjectEnvironmentCreated)
            assertSame(classpathEnvironment, projectEnvironment.classpathEnvironment)
            assertSame(classpathEnvironment, projectEnvironment.project.getService(JvmClasspathEnvironment::class.java))
        } finally {
            Disposer.dispose(disposable)
        }
    }

    /**
     * A root added to the classpath before the project environment is created is a library of the project, like the roots of the
     * initial configuration and those added after.
     */
    @Test
    fun rootAddedBeforeProjectIsALibraryOfTheProject() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        withFactory(configuration) { factory ->
            val classpathEnvironment = factory.classpathEnvironment
            val stdlib = JvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
            val rootId = classpathEnvironment.updateClasspath(listOf(stdlib))!!.single()
            assertFalse(factory.isProjectEnvironmentCreated)

            val projectEnvironment = factory.projectEnvironment
            projectEnvironment.ensurePsiClasspathRootsRegistered()
            val unitClass = classpathEnvironment.classpathIndexes.rootRegistry.findVirtualFile(rootId)
                ?.findFileByRelativePath("kotlin/Unit.class")
            assertNotNull(unitClass)
            assertTrue(ProjectScope.getLibrariesScope(projectEnvironment.project).contains(unitClass!!))
        }
    }

    /**
     * The content roots added by a `CompilerConfigurationExtension` reach the classpath if the project environment is requested first;
     * requesting it after the classpath is rejected instead of losing them, also on a repeated request, when the extension finds its
     * root added already.
     */
    @Test
    fun contentRootsChangedByProjectEnvironment() {
        fun newConfiguration() = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            if (extensionsStorage == null) extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
            put(TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK) { storage ->
                with(storage) { CompilerConfigurationExtension.registerExtension(AddStdlibConfigurationExtension) }
            }
        }
        val unit = ClassId.topLevel(FqName("kotlin.Unit"))

        withFactory(newConfiguration()) { factory ->
            factory.coreProjectEnvironment
            val classFinder = factory.classpathEnvironment.getKotlinClassFinder(JvmClasspath.ProjectLibraries())
            assertNotNull(classFinder.findKotlinClassOrContent(unit, MetadataVersion.INSTANCE))
        }

        withFactory(newConfiguration()) { factory ->
            factory.classpathEnvironment
            val error = assertThrows<IllegalStateException> { factory.coreProjectEnvironment }
            assertTrue(error.message!!.contains("changed the content roots"), error.message)
            for (request in listOf({ factory.coreProjectEnvironment }, { factory.projectEnvironment }, { factory.classpathEnvironment })) {
                val repeated = assertThrows<IllegalStateException> { val _ = request() }
                assertTrue(repeated.message!!.contains("changed the content roots"), repeated.message)
            }
        }
    }

    @Test
    fun jarFileSystemIsChosenAfterProjectDependentPluginUpdates() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            addJvmClasspathRoot(ForTestCompileRuntime.runtimeJarForTests())
            useFastJarFileSystem = true
            if (extensionsStorage == null) extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
            put(TEST_ONLY_PLUGIN_REGISTRATION_CALLBACK) { storage ->
                with(storage) { CompilerConfigurationExtension.registerExtension(DisableFastJarConfigurationExtension) }
            }
        }

        withFactory(configuration) { factory ->
            val jarFileSystem = factory.coreProjectEnvironment.jarFileSystem
            assertFalse(configuration.useFastJarFileSystem)
            assertTrue(jarFileSystem is CoreJarFileSystem, "$jarFileSystem")
            assertSame(jarFileSystem, factory.projectEnvironment.knownFileSystems.single { it is CoreJarFileSystem || it is FastJarFileSystem })
        }
    }

    private fun withFactory(configuration: CompilerConfiguration, block: (JvmCompilerEnvironmentFactory) -> Unit) {
        val disposable = Disposer.newDisposable("JvmClasspathEnvironmentWithoutProjectTest")
        try {
            block(JvmCompilerEnvironmentFactory(configuration, disposable))
        } finally {
            Disposer.dispose(disposable)
        }
    }

    @OptIn(K1Deprecation::class)
    private object AddStdlibConfigurationExtension : CompilerConfigurationExtension {
        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
            val stdlib = ForTestCompileRuntime.runtimeJarForTests()
            if (configuration.contentRoots.none { it is JvmClasspathRoot && it.file == stdlib }) configuration.addJvmClasspathRoot(stdlib)
        }
    }

    @OptIn(K1Deprecation::class)
    private object DisableFastJarConfigurationExtension : CompilerConfigurationExtension {
        override fun updateConfiguration(project: Project, configuration: CompilerConfiguration) {
            configuration.useFastJarFileSystem = false
        }
    }
}
