/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.toBooleanLenient
import org.jetbrains.kotlin.cli.jvm.compiler.CompilerRuntimeHandle
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.applicationEnvironment
import org.jetbrains.kotlin.cli.jvm.config.addJvmClasspathRoot
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmCompilerEnvironmentFactory
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.File

/**
 * A [CompilerRuntimeHandle] keeps the shared compiler runtime for the compilations which run while it is open, and a
 * [JvmCompilerEnvironmentFactory] releases what it created when it is closed.
 */
@OptIn(CoreEnvironmentDeprecation::class)
class CompilerRuntimeHandleTest {
    @Test
    fun handleKeepsRuntimeBetweenCompilations() {
        val handle = CompilerRuntimeHandle.acquire("handleKeepsRuntimeBetweenCompilations")
        try {
            val environment = handle.applicationEnvironment
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "the runtime is created by acquire")

            JvmCompilerEnvironmentFactory(newConfiguration()).use { factory ->
                factory.projectEnvironment
            }
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "the handle keeps the runtime after the compilation")

            JvmCompilerEnvironmentFactory(newConfiguration(), runtime = handle).use { factory ->
                factory.projectEnvironment
            }
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "a factory does not release a runtime it was given")

            CompilerRuntimeHandle.releaseOpenLibraries()
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "releasing the open libraries keeps the runtime")

            handle.close()
            handle.close()
            assertThrows<IllegalStateException> { handle.applicationEnvironment }
            if (!isKeepalive()) {
                assertNull(KotlinCoreApplicationEnvironment.instance, "the environment is disposed with its last holder")
            }
        } finally {
            handle.close()
        }
    }

    /** Closing one of two handles releases the open libraries, while the other handle keeps the runtime. */
    @Test
    fun closingOneHandleReleasesOpenLibrariesWhileAnotherHoldsRuntime() {
        val handle1 = CompilerRuntimeHandle.acquire("closingOneHandleReleasesOpenLibrariesWhileAnotherHoldsRuntime")
        val handle2 = CompilerRuntimeHandle.acquire("closingOneHandleReleasesOpenLibrariesWhileAnotherHoldsRuntime")
        try {
            val environment = handle2.applicationEnvironment
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "both handles hold the same runtime")

            val stdlib = ForTestCompileRuntime.runtimeJarForTests()
            val configuration = newConfiguration().apply {
                addJvmClasspathRoot(stdlib)
            }
            JvmCompilerEnvironmentFactory(configuration, runtime = handle2).use { factory ->
                val unit = ClassId.topLevel(FqName("kotlin.Unit"))
                val classFinder = factory.classpathEnvironment.getKotlinClassFinder(JvmClasspath.ProjectLibraries())
                assertNotNull(classFinder.findKotlinClassOrContent(unit, MetadataVersion.INSTANCE))
            }

            val archives = checkNotNull(environment.fastJarFileSystem?.archives) {
                "the compilation read the standard library through the FastJar file system of the runtime"
            }
            assertTrue(archives.cachedArchivePaths.any { it.fileName.toString() == stdlib.name }, "${archives.cachedArchivePaths}")

            handle1.close()
            assertSame(environment, KotlinCoreApplicationEnvironment.instance, "the second handle keeps the runtime")
            assertTrue(archives.cachedArchivePaths.isEmpty(), "closing the first handle releases the open archives, not only the runtime")
        } finally {
            handle1.close()
            handle2.close()
        }
    }

    @Test
    fun factoryReleasesWhatItCreated() {
        JvmCompilerEnvironmentFactory(newConfiguration()).use { factory ->
            assertFalse(factory.isProjectEnvironmentCreated)
            factory.projectEnvironment
            assertNotNull(KotlinCoreApplicationEnvironment.instance)
            assertTrue(factory.isProjectEnvironmentCreated)
        }
        if (!isKeepalive()) {
            assertNull(KotlinCoreApplicationEnvironment.instance, "closing the factory releases the environment")
        }
    }

    /**
     * A factory closed directly or through its parent rejects every request, whether the environment was created before (warm) or not
     * (cold), without creating the runtime; the next factory still releases the runtime on close.
     */
    @Test
    fun closedFactoryRejectsRequests() {
        val warm = JvmCompilerEnvironmentFactory(newConfiguration())
        warm.classpathEnvironment
        warm.close()
        assertThrows<IllegalStateException> { warm.classpathEnvironment }
        assertThrows<IllegalStateException> { warm.projectEnvironment }

        val warmParent = Disposer.newDisposable("closedFactoryRejectsRequests.warm")
        val warmByParent = JvmCompilerEnvironmentFactory(newConfiguration(), warmParent)
        warmByParent.coreProjectEnvironment
        Disposer.dispose(warmParent)
        assertThrows<IllegalStateException> { warmByParent.coreProjectEnvironment }
        assertThrows<IllegalStateException> { warmByParent.classpathEnvironment }

        val parent = Disposer.newDisposable("closedFactoryRejectsRequests")
        val cold = JvmCompilerEnvironmentFactory(newConfiguration(), parent)
        Disposer.dispose(parent)
        assertThrows<IllegalStateException> { cold.coreProjectEnvironment }
        assertThrows<IllegalStateException> { cold.classpathEnvironment }
        if (!isKeepalive()) {
            assertNull(KotlinCoreApplicationEnvironment.instance, "a closed factory does not create the runtime")
        }

        JvmCompilerEnvironmentFactory(newConfiguration()).use { factory ->
            factory.projectEnvironment
        }
        if (!isKeepalive()) {
            assertNull(KotlinCoreApplicationEnvironment.instance, "the next factory releases the runtime on close")
        }
    }

    private fun newConfiguration() = KotlinTestUtils.newConfiguration().apply {
        put(JVMConfigurationKeys.JDK_HOME, File(System.getProperty("java.home")))
    }

    private fun isKeepalive(): Boolean =
        CompilerSystemProperties.KOTLIN_COMPILER_ENVIRONMENT_KEEPALIVE_PROPERTY.value.toBooleanLenient() == true
}
