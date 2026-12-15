/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.cli.jvm.compiler.JvmClasspathEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.javaInterop
import org.jetbrains.kotlin.cli.jvm.compiler.jarfs.FastJarFileSystem
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoot
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.FirSourceModuleData
import org.jetbrains.kotlin.fir.PrivateSessionConstructor
import org.jetbrains.kotlin.fir.SessionConfiguration
import org.jetbrains.kotlin.fir.caches.FirCachesFactory
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.session.firCachesFactoryForCliMode
import org.jetbrains.kotlin.fir.session.registerModuleData
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * [javaInterop] builds the binary Java view of java-direct over the classpath without a project environment; the PSI Java view of
 * `-Xjava-direct=false` is the only one which needs a project.
 */
class JavaInteropWithoutProjectTest {
    /** The binary Java view of java-direct looks up a class of a jar on the classpath without resolving a virtual file. */
    @Test
    fun binaryJavaViewLooksUpAClassOfTheClasspathWithoutAProject(@TempDir tmp: Path) {
        val sources = tmp.resolve("src").createDirectories()
        sources.resolve("lib").createDirectories().resolve("A.java").writeText("package lib; public class A {}")
        val classes = tmp.resolve("classes")
        javac("-d", classes.toString(), sources.resolve("lib/A.java").toString())
        val jar = zipDir(classes, tmp.resolve("lib.jar"))

        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
            addJvmClasspathRoot(jar.toFile())
        }
        val jarArchives = checkNotNull(FastJarFileSystem.createArchiveCacheIfUnmappingPossible())
        try {
            val environment = JvmClasspathEnvironment(configuration, jarArchives = jarArchives)

            val interop = javaInterop(configuration, environment, projectEnvironment = null)
            assertNotNull(interop, "java-direct builds its Java view without a project environment")

            val session = createLookupSession()
            val binaryFacade = interop.createBinaryJavaFacade(session, session.moduleData, JvmClasspath.ProjectLibraries())
            val libA = binaryFacade.findClass(ClassId(FqName("lib"), Name.identifier("A")))
            assertNotNull(libA, "lib.A is found through the binary Java view of the interop")
            assertEquals(FqName("lib.A"), libA?.fqName)
            assertEquals(emptySet<Any>(), environment.classpathIndexes.rootRegistry.rootsWithResolvedFiles)
            assertTrue(jarArchives.cachedArchivePaths.any { it.fileName.toString() == "lib.jar" }, "${jarArchives.cachedArchivePaths}")
        } finally {
            jarArchives.clear()
        }
    }

    /** The PSI Java view of `-Xjava-direct=false` is the only one which needs a project environment. */
    @Test
    fun psiJavaViewNeedsAProjectEnvironment() {
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
        }
        // The classpath itself is built with NIO entries: without java-direct, it would read the JDK through the VFS.
        val environment = JvmClasspathEnvironment(configuration)
        val psiConfiguration = configuration.copy().apply { useJavaDirect = false }

        val error = assertThrows<IllegalStateException> {
            javaInterop(psiConfiguration, environment, projectEnvironment = null)
        }
        assertTrue("needs a project environment" in error.message!!, error.message)
    }
}

/**
 * A minimal [FirSession] for a lookup through the binary Java view: `FirJavaFacade.findClass` does not touch the session, but the
 * facade's constructor reads the caches factory of the session, and the module data of the session goes into the facade.
 */
@OptIn(PrivateSessionConstructor::class, SessionConfiguration::class)
private fun createLookupSession(): FirSession =
    object : FirSession(FirSession.Kind.Source) {}.apply {
        val moduleData = FirSourceModuleData(
            Name.identifier("<binary Java lookup>"),
            dependencies = emptyList(),
            dependsOnDependencies = emptyList(),
            friendDependencies = emptyList(),
            platform = JvmPlatforms.unspecifiedJvmPlatform,
        )
        registerModuleData(moduleData)
        moduleData.bindSession(this)
        register(FirCachesFactory::class, firCachesFactoryForCliMode)
    }
