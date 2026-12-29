/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.toVfsBasedProjectEnvironment
import org.jetbrains.kotlin.test.ConfigurationKind
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestJdkKind
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.ref.WeakReference
import java.nio.file.Path
import kotlin.io.path.createDirectories

/**
 * A [VfsBasedProjectEnvironment] made by [toVfsBasedProjectEnvironment] is a view of its [KotlinCoreEnvironment]: it is not retained by
 * the environment after its last use, though the environment lives on, e.g. compiling more scripts
 * (see `ScriptJvmK2CompilerWithEnvironmentFactory`).
 */
class VfsBasedProjectEnvironmentRetentionTest {
    private val disposable = Disposer.newDisposable("VfsBasedProjectEnvironmentRetentionTest")

    @AfterEach
    fun dispose() {
        Disposer.dispose(disposable)
    }

    @Test
    fun viewIsNotRetainedByTheEnvironment(@TempDir tmp: Path) {
        val environment = environment(tmp.resolve("classes").createDirectories().toFile())

        val view = WeakReference(environment.toVfsBasedProjectEnvironment())

        assertCollected(view)
    }

    @Test
    fun viewsAreNotRetainedAcrossClasspathGrowth(@TempDir tmp: Path) {
        val environment = environment(tmp.resolve("classes").createDirectories().toFile())

        val views = (1..10).map { WeakReference(environment.toVfsBasedProjectEnvironment()) }
        environment.toVfsBasedProjectEnvironment().updateClasspath(listOf(tmp.resolve("added").createDirectories().toFile()))

        for (view in views) assertCollected(view)
    }

    private fun environment(classes: File): KotlinCoreEnvironment {
        val configuration = KotlinTestUtils.newConfiguration(ConfigurationKind.JDK_ONLY, TestJdkKind.MOCK_JDK, listOf(classes), emptyList())
        @OptIn(CoreEnvironmentDeprecation::class)
        return KotlinCoreEnvironment.create(disposable, configuration)
    }

    private fun assertCollected(reference: WeakReference<*>) {
        repeat(20) {
            if (reference.get() == null) return
            System.gc()
            @Suppress("UNUSED_VARIABLE") val pressure = ByteArray(1 shl 20)
            Thread.sleep(10)
        }
        assertNull(reference.get(), "the VfsBasedProjectEnvironment is still reachable after its last use")
    }
}
