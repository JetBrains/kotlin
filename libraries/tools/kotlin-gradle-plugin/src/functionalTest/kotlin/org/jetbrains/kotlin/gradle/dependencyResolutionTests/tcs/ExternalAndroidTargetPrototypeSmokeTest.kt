/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.dependencyResolutionTests.tcs

import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.publish.maven.plugins.MavenPublishPlugin
import org.jetbrains.kotlin.gradle.android.androidTargetPrototype
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.mavenCentralCacheRedirector
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.kotlinBuildDeps
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.anyDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.assertMatches
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.binaryCoordinates
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.default
import org.jetbrains.kotlin.gradle.plugin.ide.kotlinIdeMultiplatformImport
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.gradle.util.*
import org.jetbrains.kotlin.gradle.utils.getByType
import org.jetbrains.kotlin.util.assertDoesNotThrow
import kotlin.test.Test
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.fail
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.KotlinBuildRepositoryTest

@KotlinBuildRepositoryTest
class ExternalAndroidTargetPrototypeSmokeTest {

    @BeforeTest
    fun checkSdk() {
        assertAndroidSdkAvailable()
    }

    @Test
    fun `apply prototype - evaluate - compilations exist`() {
        val project = buildProjectWithMPP()
        project.androidLibrary { compileSdk = 31 }
        val androidTargetPrototype = project.multiplatformExtension.androidTargetPrototype()
        project.evaluate()

        assertEquals(
            setOf("main", "unitTest", "instrumentedTest"),
            androidTargetPrototype.compilations.map { it.name }.toSet()
        )
    }

    @Test
    fun `apply prototype - evaluate - configurations can be resolved`() {
        val project = buildProjectWithMPP()
        setAndroidSdkDirProperty(project)
        project.androidLibrary { compileSdk = 31 }

        val androidTargetPrototype = project.multiplatformExtension.androidTargetPrototype()
        project.repositories.kotlinBuildDeps()
        project.repositories.mavenCentralCacheRedirector()
        project.evaluate()

        androidTargetPrototype.compilations.all { compilation ->
            compilation.compileDependencyFiles.files
            compilation.runtimeDependencyFiles?.files
        }
    }

    @Test
    fun `apply prototype - with maven publish plugin - publication exists`() {
        val project = buildProjectWithMPP()
        project.androidLibrary { compileSdk = 31 }
        project.plugins.apply(MavenPublishPlugin::class.java)
        project.multiplatformExtension.androidTargetPrototype()
        project.evaluate()

        val publishing = project.extensions.getByType<PublishingExtension>()
        val androidPublication = publishing.publications.getByName("android") as MavenPublication
        if (androidPublication.artifacts.size != 1) fail("Expected one artifact. Found ${androidPublication.artifacts}")
        val aarArtifact = androidPublication.artifacts.first()
        assertEquals("aar", aarArtifact.extension)
    }

    @Test
    fun `apply prototype - resolve androidPrototypeMain dependencies - contains android bootstrap classpath`() {
        val project = buildProject {
            enableDefaultStdlibDependency(false)
            enableDependencyVerification(false)
            applyMultiplatformPlugin()
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
        }
        setAndroidSdkDirProperty(project)
        project.androidLibrary { compileSdk = 31 }
        project.multiplatformExtension.androidTargetPrototype()
        project.evaluate()

        val androidPrototypeMain = project.multiplatformExtension.sourceSets.getByName("prototypeAndroidMain")

        project.kotlinIdeMultiplatformImport.resolveDependencies(androidPrototypeMain).assertMatches(
            binaryCoordinates(Regex("com\\.android:sdk:.*")),
            anyDependency()
        )
    }

    @Test
    fun `test compile task arguments created without failures`() {
        val project = buildProject {
            enableDefaultStdlibDependency(false)
            enableDependencyVerification(false)
            applyMultiplatformPlugin()
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
        }
        setAndroidSdkDirProperty(project)
        project.androidLibrary { compileSdk = 31 }
        val androidTargetPrototype = project.multiplatformExtension.androidTargetPrototype()
        project.evaluate()

        androidTargetPrototype.compilations.forEach { compilation ->
            val compileTask = compilation.compileTaskProvider.get() as KotlinCompile
            assertDoesNotThrow { compileTask.createCompilerArguments(default) }
        }
    }

    @Test
    fun `test extra friend-path is added correctly to compiler args`() {
        val project = buildProject {
            enableDefaultStdlibDependency(false)
            enableDependencyVerification(false)
            applyMultiplatformPlugin()
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
        }
        setAndroidSdkDirProperty(project)
        project.androidLibrary { compileSdk = 31 }
        val androidTargetPrototype = project.multiplatformExtension.androidTargetPrototype()
        project.evaluate()

        val unitTest = androidTargetPrototype.compilations.getByName("unitTest")
        val file = project.file("foo.jar")
        unitTest.extraFriendPaths.from(file)

        val compileTask = unitTest.compileTaskProvider.get() as KotlinCompile
        val args = compileTask.createCompilerArguments(default)
        if (file.absolutePath !in args.friendPaths) fail("File $file was not found int the friend paths ${args.friendPaths.toList()}")
    }
}
