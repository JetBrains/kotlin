/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.regressionTests

import com.sun.management.ThreadMXBean
import org.gradle.api.DefaultTask
import org.gradle.api.InvalidUserDataException
import org.gradle.api.tasks.bundling.Jar
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.tasks.locateTask
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KT91416LocateTaskLookupCostTest {

    private val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean

    private fun bytesPerAccess(compilation: KotlinCompilation<*>): Long {
        repeat(100) { compilation.compileTaskProvider }
        val before = threads.currentThreadAllocatedBytes
        repeat(1_000) { compilation.compileTaskProvider }
        return (threads.currentThreadAllocatedBytes - before) / 1_000
    }

    @Test
    fun `test - compileTaskProvider lookup cost does not grow with pending tasks - KT-91416`() {
        val project = buildProjectWithMPP {
            kotlin { jvm() }
        }
        val compilation = project.multiplatformExtension.jvm().compilations.getByName("main")

        val withFewTasks = bytesPerAccess(compilation)
        repeat(10_000) { project.tasks.register("pending$it") }
        val withManyTasks = bytesPerAccess(compilation)

        assertTrue(
            withManyTasks - withFewTasks < 1_000,
            "compileTaskProvider allocates $withFewTasks bytes per access before and $withManyTasks bytes after " +
                    "registering 10000 tasks: each access copies the task names"
        )
    }

    @Test
    fun `test - locateTask finds a task registered after a miss - KT-91416`() {
        val project = buildProject()

        assertNull(project.tasks.locateTask<DefaultTask>("later"))
        project.tasks.register("later")
        assertNotNull(project.tasks.locateTask<DefaultTask>("later"))
    }

    @Test
    fun `test - locateTask still checks the type of a remembered task - KT-91416`() {
        val project = buildProject()
        project.tasks.register("plain")

        assertNotNull(project.tasks.locateTask<DefaultTask>("plain"))
        assertFailsWith<InvalidUserDataException> { project.tasks.locateTask<Jar>("plain") }
    }
}
