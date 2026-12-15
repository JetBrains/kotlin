/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.internal.KOTLIN_MODULE_GROUP
import org.jetbrains.kotlin.gradle.internal.KOTLIN_STDLIB_MODULE_NAME
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class CoreKotlinLibrariesVersionTest {

    @Test
    fun `core libraries follow compilerVersion by default`() {
        val project = buildProjectWithJvm()
        assertNotEquals(CUSTOM_COMPILER_VERSION, project.getKotlinPluginVersion())
        project.kotlinJvmExtension.compilerVersion.set(CUSTOM_COMPILER_VERSION)
        project.evaluate()

        assertEquals(CUSTOM_COMPILER_VERSION, project.kotlinJvmExtension.coreKotlinLibrariesVersion.get())
        assertEquals(CUSTOM_COMPILER_VERSION, project.stdlibVersionOnCompileClasspath())
    }

    @Test
    fun `explicit lazy coreKotlinLibrariesVersion wins over compilerVersion`() {
        val project = buildProjectWithJvm()
        val kotlin = project.kotlinJvmExtension
        kotlin.compilerVersion.set(CUSTOM_COMPILER_VERSION)
        val coreKotlinVersion = project.objects.property(String::class.java)
        kotlin.coreKotlinLibrariesVersion.set(coreKotlinVersion)
        coreKotlinVersion.set(CUSTOM_CORE_LIBRARIES_VERSION)
        project.evaluate()

        assertEquals(CUSTOM_CORE_LIBRARIES_VERSION, kotlin.coreKotlinLibrariesVersion.get())
        assertEquals(CUSTOM_CORE_LIBRARIES_VERSION, project.stdlibVersionOnCompileClasspath())
        assertEquals(CUSTOM_COMPILER_VERSION, kotlin.compilerVersion.get())
    }

    @Test
    fun `reading deprecated coreLibrariesVersion finalizes coreKotlinLibrariesVersion`() {
        val kotlin = buildProjectWithJvm().kotlinJvmExtension
        @Suppress("DEPRECATION")
        kotlin.coreLibrariesVersion

        val error = assertFailsWith<IllegalStateException> {
            kotlin.coreKotlinLibrariesVersion.set(CUSTOM_CORE_LIBRARIES_VERSION)
        }
        assertContains(error.message.orEmpty(), "property 'coreKotlinLibrariesVersion' is final and cannot be changed")
    }

    @Test
    fun `reading coreKotlinLibrariesVersion finalizes compilerVersion`() {
        val kotlin = buildProjectWithJvm().kotlinJvmExtension
        kotlin.coreKotlinLibrariesVersion.get()

        val error = assertFailsWith<IllegalStateException> {
            kotlin.compilerVersion.set(CUSTOM_COMPILER_VERSION)
        }
        assertContains(error.message.orEmpty(), "property 'compilerVersion' is final and cannot be changed")
    }

    private fun Project.stdlibVersionOnCompileClasspath(): String? = configurations
        .getByName("compileClasspath")
        .incoming
        .dependencies
        .single { it.group == KOTLIN_MODULE_GROUP && it.name == KOTLIN_STDLIB_MODULE_NAME }
        .version

    private companion object {
        const val CUSTOM_COMPILER_VERSION = "2.4.20"
        const val CUSTOM_CORE_LIBRARIES_VERSION = "2.5.0"
    }
}
