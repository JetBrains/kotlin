/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import groovy.lang.GroovyObject
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BtaKotlinVersionTest {

    @Test
    fun `test - Gradle and BTA Kotlin versions are the same`() {
        @Suppress("DEPRECATION")
        val gradleVersions = org.jetbrains.kotlin.gradle.dsl.KotlinVersion.entries

        assertEquals(KotlinVersion.entries.map { it.stringValue }, gradleVersions.map { it.version })
        assertEquals(KotlinVersion.entries, gradleVersions.map { it.toBtaKotlinVersion() })
        assertEquals(gradleVersions, KotlinVersion.entries.map { it.toGradleKotlinVersion() })
    }

    @Test
    fun `test - set with a value`() = assertVersionsConfiguredWith {
        languageVersion.set(KotlinVersion.V2_4)
        apiVersion.set(KotlinVersion.V2_3)
    }

    @Test
    fun `test - assign with a value`() = assertVersionsConfiguredWith {
        languageVersion.assign(KotlinVersion.V2_4)
        apiVersion.assign(KotlinVersion.V2_3)
    }

    @Test
    fun `test - set with a provider`() = assertVersionsConfiguredWith {
        languageVersion.set(project.provider { KotlinVersion.V2_4 })
        apiVersion.set(project.provider { KotlinVersion.V2_3 })
    }

    @Test
    fun `test - assign with a provider`() = assertVersionsConfiguredWith {
        languageVersion.assign(project.provider { KotlinVersion.V2_4 })
        apiVersion.assign(project.provider { KotlinVersion.V2_3 })
    }

    @Test
    fun `test - convention with a value and a provider`() = assertVersionsConfiguredWith {
        languageVersion.convention(KotlinVersion.V2_4)
        apiVersion.convention(project.provider { KotlinVersion.V2_3 })
    }

    @Test
    fun `test - outside of the compiler options block`() {
        val options = project.kotlinJvmExtension.compilerOptions
        options.languageVersion.set(KotlinVersion.V2_4)
        options.apiVersion.set(project.provider { KotlinVersion.V2_3 })

        assertEquals(KotlinVersion.V2_4, options.languageVersion.get().toBtaKotlinVersion())
        assertEquals(KotlinVersion.V2_3, options.apiVersion.get().toBtaKotlinVersion())
    }

    @Test
    fun `test - Groovy assignment of a value`() = assertVersionsConfiguredWith {
        groovyAssign("languageVersion", KotlinVersion.V2_4)
        groovyAssign("apiVersion", KotlinVersion.V2_3)
    }

    @Test
    fun `test - Groovy assignment of a provider`() = assertVersionsConfiguredWith {
        groovyAssign("languageVersion", project.provider { KotlinVersion.V2_4 })
        groovyAssign("apiVersion", project.provider { KotlinVersion.V2_3 })
    }

    @Test
    fun `test - Groovy assignment of a provider of the deprecated type`() = assertVersionsConfiguredWith {
        @Suppress("DEPRECATION")
        groovyAssign("languageVersion", project.provider { org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4 })
        @Suppress("DEPRECATION")
        groovyAssign("apiVersion", project.provider { org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_3 })
    }

    @Test
    fun `test - Groovy assignment of a provider of an entry name`() = assertVersionsConfiguredWith {
        groovyAssign("languageVersion", project.provider { "KOTLIN_2_4" })
        groovyAssign("apiVersion", project.provider { "kotlin_2_3" })
    }

    @Test
    fun `test - Groovy assignment of null clears the value`() {
        val options = project.kotlinJvmExtension.compilerOptions
        options.languageVersion.set(KotlinVersion.V2_4)
        options.apiVersion.set(KotlinVersion.V2_3)

        options.groovyAssign("languageVersion", null)
        options.groovyAssign("apiVersion", null)

        assertFalse(options.languageVersion.isPresent)
        assertFalse(options.apiVersion.isPresent)
    }

    @Test
    fun `test - Gradle can still instantiate the compiler options interfaces`() {
        val options = project.objects.newInstance(KotlinJvmCompilerOptions::class.java)
        with(options) { languageVersion.set(KotlinVersion.V2_4) }

        assertEquals(KotlinVersion.V2_4, options.languageVersion.get().toBtaKotlinVersion())
    }

    private val project by lazy { buildProjectWithJvm() }

    /**
     * Assigns the way `name = value` does in a Groovy build script.
     */
    private fun KotlinCommonCompilerOptions.groovyAssign(name: String, value: Any?) {
        (this as GroovyObject).setProperty(name, value)
    }

    private fun assertVersionsConfiguredWith(configure: KotlinCommonCompilerOptions.() -> Unit) {
        val options = project.kotlinJvmExtension.compilerOptions
        options.configure()

        assertEquals(KotlinVersion.V2_4, options.languageVersion.get().toBtaKotlinVersion())
        assertEquals(KotlinVersion.V2_3, options.apiVersion.get().toBtaKotlinVersion())
    }
}
