/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.Disposable
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.index.JavaRootRegistry
import org.jetbrains.kotlin.cli.jvm.index.JvmRootLocation
import org.jetbrains.kotlin.cli.jvm.modules.CliJavaModuleFinder
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.jvm.environment.JvmClasspathRootId
import org.jetbrains.kotlin.jvm.environment.asJvmClasspathRootId
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.testFramework.disposeRootDisposable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The JDK module roots are registered with the locations and ids their virtual files have. */
class CliJavaModuleFinderRootsTest {
    private val testRootDisposable: Disposable = Disposer.newDisposable()

    @AfterEach
    fun tearDown() = disposeRootDisposable(testRootDisposable)

    @Test
    fun testJrtModuleRoots() {
        val [registry, roots] = systemModuleRoots(jdkRelease = null)

        assertTrue(roots.isNotEmpty())
        for (root in roots) {
            val file = registry.virtualFile(root)
            assertTrue(registry.location(root) is JvmRootLocation.JrtModule, "$root")
            assertEquals(JvmRootLocation.of(file), registry.location(root))
            assertEquals(file.asJvmClasspathRootId(), root)
        }
    }

    @Test
    fun testCtSymModuleRoots() {
        val [registry, roots] = systemModuleRoots(jdkRelease = 11)

        assertTrue(roots.size > 1)
        for (root in roots) {
            val location = registry.location(root)
            assertTrue(location is JvmRootLocation.CtSym && location.parts.isNotEmpty(), "$root: $location")
            assertEquals(JvmRootLocation.of(registry.virtualFile(root)), location)
        }
    }

    private fun systemModuleRoots(jdkRelease: Int?): Pair<JavaRootRegistry, List<JvmClasspathRootId>> {
        val jdkHome = File(System.getProperty("java.home"))
        assumeTrue(File(jdkHome, "lib/modules").isFile, "the test JVM must be a full modular JDK")
        val configuration = KotlinTestUtils.newConfiguration().apply {
            put(JVMConfigurationKeys.JDK_HOME, jdkHome)
        }
        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreEnvironment.create(testRootDisposable, configuration)

        val registry = JavaRootRegistry()
        val finder = CliJavaModuleFinder(jdkHome, configuration, javaFileManager = null, jdkRelease, registry)
        return registry to finder.systemModules.flatMap { it.moduleRoots }.map { it.id }.toList()
    }
}
