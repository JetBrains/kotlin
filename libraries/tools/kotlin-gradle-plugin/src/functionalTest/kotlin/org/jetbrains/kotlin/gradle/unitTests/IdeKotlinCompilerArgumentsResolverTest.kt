/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.compilerRunner.btapi.KgpCompilationArguments
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.kotlinJvmExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.set
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle
import org.jetbrains.kotlin.gradle.plugin.await
import org.jetbrains.kotlin.gradle.plugin.ide.kotlinIdeCompilerArgumentsResolver
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinSharedNativeCompilation
import org.jetbrains.kotlin.gradle.util.buildProjectWithJvm
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.main
import org.jetbrains.kotlin.gradle.util.runLifecycleAwareTest
import org.jetbrains.kotlin.gradle.utils.defaultKotlinVersion
import org.jetbrains.kotlin.gradle.utils.nextKotlinVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.fail

class IdeCompilerArgumentsResolverTest {

    @Test
    fun `test - compilation and compile task resolve same arguments`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        kotlin.linuxX64()
        kotlin.linuxArm64()
        kotlin.jvm()
        KotlinPluginLifecycle.Stage.ReadyForExecution.await()

        kotlin.targets.flatMap { it.compilations }.forEach { compilation ->
            val compileTask = compilation.compileTaskProvider.get()
            val byCompilation = project.kotlinIdeCompilerArgumentsResolver.resolveCompilerArguments(compilation)
            val byCompileTask = project.kotlinIdeCompilerArgumentsResolver.resolveCompilerArguments(compileTask)

            if (byCompilation.isNullOrEmpty()) fail("Failed resolving arguments for compilation $compilation")
            if (byCompileTask.isNullOrEmpty()) fail("Failed resolving arguments for compileTask: ${compileTask.path}")

            if (byCompilation != byCompileTask) {
                fail("Arguments resolved from compileTask do not match arguments resolved for compilation ($compilation)")
            }
        }
    }

    @Test
    fun `test - resolved arguments can be correctly parsed`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        kotlin.linuxX64()
        kotlin.linuxArm64()
        kotlin.jvm()
        KotlinPluginLifecycle.Stage.ReadyForExecution.await()

        kotlin.targets.flatMap { it.compilations }.forEach { compilation ->
            val argumentsList = project.kotlinIdeCompilerArgumentsResolver.resolveCompilerArguments(compilation)
                ?: fail("Missing arguments for $compilation")

            val parsedArguments = parseCompilerArguments(compilation, argumentsList)

            val parsedArgumentsList = parsedArguments.toArgumentStrings(shortArgumentKeys = true, compactArgumentValues = false)
            if (argumentsList != parsedArgumentsList) {
                /* Mismatch might indicate that something was not correctly parsed */
                fail("$compilation: Expected parsed arguments list to match origin arguments list")
            }
        }
    }

    @Test
    fun `test - arguments failing to convert are not resolved instead of failing the import`() {
        val producer = object : KotlinCompilerArgumentsProducer {
            override fun createCompilerArguments(
                context: KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext,
            ): CommonToolArguments = fail("The BTA arguments must be preferred")

            override fun createKgpCompilationArguments(
                context: KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext,
            ): KgpCompilationArguments = object : KgpCompilationArguments {
                override fun toCompilerArguments(): CommonToolArguments = throw IllegalArgumentException("Cannot be converted")
            }
        }

        assertNull(buildProjectWithJvm().kotlinIdeCompilerArgumentsResolver.resolveCompilerArguments(producer))
    }

    @Test
    fun `test - language and api version follow compilerVersion`() {
        assertEquals(
            mapOf("languageVersion" to "2.3", "apiVersion" to "2.3"),
            jvmLanguageAndApiVersions { compilerVersion.set("2.3.0") },
        )
    }

    @Test
    fun `test - explicit api version wins over compilerVersion`() {
        val versions = jvmLanguageAndApiVersions {
            compilerVersion.set("2.4.0")
            compilerOptions.apiVersion.set(KotlinVersion.V2_3)
        }
        assertEquals(mapOf("languageVersion" to "2.4", "apiVersion" to "2.3"), versions)
    }

    @Test
    fun `test - explicit language version wins and caps api version`() {
        val versions = jvmLanguageAndApiVersions {
            compilerVersion.set("2.4.0")
            compilerOptions.languageVersion.set(KotlinVersion.V2_3)
        }
        assertEquals(mapOf("languageVersion" to "2.3", "apiVersion" to "2.3"), versions)
    }

    @Test
    fun `test - api version follows language version newer than plugin level`() {
        val nextVersion = nextKotlinVersion
        val versions = jvmLanguageAndApiVersions {
            compilerOptions.languageVersion.set(nextVersion)
        }
        assertEquals(mapOf("languageVersion" to nextVersion.stringValue, "apiVersion" to nextVersion.stringValue), versions)
    }

    @Test
    fun `test - language and api version default to plugin level without compilerVersion`() {
        val defaultVersion = defaultKotlinVersion.stringValue
        assertEquals(mapOf("languageVersion" to defaultVersion, "apiVersion" to defaultVersion), jvmLanguageAndApiVersions { })
    }

    @Test
    fun `test - multiplatform compilations default to plugin level without compilerVersion except native ones`() {
        val project = buildProjectWithMPP {
            kotlin {
                jvm()
                js()
                linuxX64()
            }
        }.evaluate()

        val defaultVersion = defaultKotlinVersion.stringValue
        val defaultVersions = mapOf("languageVersion" to defaultVersion, "apiVersion" to defaultVersion)
        assertEquals(
            mapOf(
                "metadata" to defaultVersions,
                "jvm" to defaultVersions,
                "js" to defaultVersions,
                "linuxX64" to mapOf("languageVersion" to null, "apiVersion" to null),
            ),
            project.languageAndApiVersionsByTarget(),
        )
    }

    @Test
    fun `test - multiplatform compilations follow compilerVersion except native ones`() {
        val project = buildProjectWithMPP {
            kotlin {
                jvm()
                js()
                linuxX64()
                compilerVersion.set("2.4.0")
            }
        }.evaluate()

        val versionsFromCompilerVersion =
            mapOf("languageVersion" to KotlinVersion.V2_4.stringValue, "apiVersion" to KotlinVersion.V2_4.stringValue)
        assertEquals(
            mapOf(
                "metadata" to versionsFromCompilerVersion,
                "jvm" to versionsFromCompilerVersion,
                "js" to versionsFromCompilerVersion,
                // Native targets are always compiled with the compiler of the plugin's version
                "linuxX64" to mapOf("languageVersion" to null, "apiVersion" to null),
            ),
            project.languageAndApiVersionsByTarget(),
        )
    }

    private fun Project.languageAndApiVersionsByTarget(): Map<String, Map<String, String?>> =
        multiplatformExtension.targets.associate { target -> target.name to languageAndApiVersions(target.compilations.main) }

    private fun jvmLanguageAndApiVersions(configure: KotlinJvmProjectExtension.() -> Unit): Map<String, String?> {
        val project = buildProjectWithJvm()
        project.kotlinJvmExtension.configure()
        project.evaluate()
        return project.languageAndApiVersions(project.kotlinJvmExtension.target.compilations.main)
    }

    private fun Project.languageAndApiVersions(compilation: KotlinCompilation<*>): Map<String, String?> {
        val argumentsList = kotlinIdeCompilerArgumentsResolver.resolveCompilerArguments(compilation)
            ?: fail("Missing arguments for $compilation")
        val arguments = parseCompilerArguments(compilation, argumentsList)
        return mapOf("languageVersion" to arguments.languageVersion, "apiVersion" to arguments.apiVersion)
    }

    private fun parseCompilerArguments(compilation: KotlinCompilation<*>, argumentsList: List<String>): CommonCompilerArguments =
        when (compilation.platformType) {
            KotlinPlatformType.common -> if (compilation is KotlinSharedNativeCompilation)
                parseCommandLineArguments<K2NativeCompilerArguments>(argumentsList)
            else parseCommandLineArguments<K2MetadataCompilerArguments>(argumentsList)
            KotlinPlatformType.jvm, KotlinPlatformType.androidJvm -> parseCommandLineArguments<K2JVMCompilerArguments>(argumentsList)
            KotlinPlatformType.js, KotlinPlatformType.wasm -> parseCommandLineArguments<K2JSCompilerArguments>(argumentsList)
            KotlinPlatformType.native -> parseCommandLineArguments<K2NativeCompilerArguments>(argumentsList)
        }
}
