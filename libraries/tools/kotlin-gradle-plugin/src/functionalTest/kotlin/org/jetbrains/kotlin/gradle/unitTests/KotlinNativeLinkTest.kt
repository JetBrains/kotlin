/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.internal.tasks.DefaultTaskContainer
import org.gradle.api.tasks.TaskInstantiationException
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.mavenCentralCacheRedirector
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.kotlinBuildDeps
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_LINK_MAX_WORKERS
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.tasks.ResolvedDependenciesSupport
import org.jetbrains.kotlin.gradle.util.assertDependsOn
import org.jetbrains.kotlin.gradle.util.assertNotDependsOn
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.isParallelismLimitServiceRegistered
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.maxParallelUsagesOf
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.util.assertThrows
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.fail

class KotlinNativeLinkTest {

    @Test
    fun `apiFiles - contain api dependencies - when KotlinNativeLink task is configured before compilation's api dependencies`() {
        val parent = buildProject()
        val apiInCommon = buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("apiInCommon") }
        ) { kotlin { linuxArm64() } }.evaluate()

        val apiInLinux = buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("apiInLinux") }
        ) { kotlin { linuxArm64() } }.evaluate()

        buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("apiInIos") }
        ) { kotlin { linuxArm64() } }.evaluate()

        val exportingProject = buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("exportingProject") }
        ) {
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
            kotlin {
                iosArm64()
                linuxArm64 {
                    binaries.staticLib {
                        export(project(":apiInCommon"))
                        export(project(":apiInLinux"))
                    }
                }

                sourceSets.commonMain.dependencies { api(project(":apiInCommon")) }
                sourceSets.linuxMain.dependencies { api(project(":apiInLinux")) }
                sourceSets.iosMain.dependencies { api(project(":apiInIos")) }
            }
        }

        // 1. Configure KotlinNativeLink's apiFiles before compilation's apiConfiguration is wired. Using apiFilesConfiguration directly here because apiFiles is filtered by File.exists check
        val apiFiles = (exportingProject.tasks.getByName("linkReleaseStaticLinuxArm64") as KotlinNativeLink).apiFiles

        // 2. Set up the compilations
        exportingProject.evaluate()

        assertEquals(
            hashSetOf(
                apiInCommon.layout.buildDirectory.file("classes/kotlin/linuxArm64/main/klib/apiInCommon").get().asFile,
                apiInLinux.layout.buildDirectory.file("classes/kotlin/linuxArm64/main/klib/apiInLinux").get().asFile,
            ),
            apiFiles.files,
        )
    }

    @Test
    fun `KT-92850 - externalDependencies - contain external dependencies of project dependencies but not the projects`() {
        val parent = buildProject()
        buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("library") }
        ) {
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
            kotlin {
                linuxArm64()
                sourceSets.commonMain.dependencies { implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.2") }
            }
        }.evaluate()

        val program = buildProjectWithMPP(
            projectBuilder = { withParent(parent).withName("program") }
        ) {
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
            kotlin {
                linuxArm64 { binaries.executable() }
                sourceSets.commonMain.dependencies { implementation(project(":library")) }
            }
        }.evaluate()

        val linkTask = program.tasks.getByName("linkDebugExecutableLinuxArm64") as KotlinNativeLink
        val externalDependencies = ResolvedDependenciesSupport.deserialize(linkTask.externalDependencies.get()) { lineNo, line ->
            fail("Malformed line $lineNo: $line")
        }
        val externalLibraries = externalDependencies.modules
            .flatMap { module -> module.artifactPaths.map { File(it.path) } }
            .filter { it in linkTask.libraries.files && it.extension != "jar" } // The jars are not passed to the compiler.
            .map { it.nameWithoutExtension }
            .toSet()

        assertEquals(setOf("kotlinx-coroutines-core", "atomicfu", "atomicfu-cinterop-interop"), externalLibraries)
    }

    @Test
    fun `KT-72112 - eager KotlinNativeLink task instantiation - doesn't fail configuration`() {
        buildProjectWithMPP {
            // Force all tasks to instantiate eagerly
            tasks.all { }
            kotlin {
                iosSimulatorArm64().binaries.framework { }
            }
        }.evaluate()
    }

    @Test
    fun `KT-74564 - eager KotlinNativeLink task instantiation - links the compilation assigned to the binary`() {
        val project = buildProjectWithMPP {
            // Instantiate the link task before the binary gets its compilation
            tasks.withType(KotlinNativeLink::class.java).all { }
            kotlin {
                linuxX64 {
                    val foo = compilations.create("foo")
                    binaries.executable { compilation = foo }
                }
            }
        }.evaluate()

        val linkTask = project.tasks.getByName("linkDebugExecutableLinuxX64") as KotlinNativeLink
        val compileMain = project.tasks.getByName("compileKotlinLinuxX64") as KotlinNativeCompile
        val compileFoo = project.tasks.getByName("compileFooKotlinLinuxX64") as KotlinNativeCompile
        linkTask.assertDependsOn(compileFoo)
        linkTask.assertNotDependsOn(compileMain)

        // `sources` skips files that don't exist, so put one into each klib
        val klibFiles = listOf(compileMain, compileFoo).map { compile ->
            compile.outputFile.get().resolve("manifest").also {
                it.parentFile.mkdirs()
                it.createNewFile()
            }
        }
        assertEquals(setOf(klibFiles.last()), linkTask.sources.files)
    }

    @Test
    fun `KT-74564 - eager KotlinNativeLink task instantiation - apiFiles come from the compilation assigned to the binary`() {
        val project = buildProjectWithMPP {
            // The api configuration of the main compilation resolves the stdlib
            repositories.kotlinBuildDeps()
            repositories.mavenCentralCacheRedirector()
            tasks.withType(KotlinNativeLink::class.java).all { }
            kotlin {
                linuxX64 {
                    val foo = compilations.create("foo")
                    foo.defaultSourceSet.dependencies { api(files("api.klib")) }
                    binaries.executable { compilation = foo }
                }
            }
        }.evaluate()

        val linkTask = project.tasks.getByName("linkDebugExecutableLinuxX64") as KotlinNativeLink
        assertEquals(setOf(project.file("api.klib")), linkTask.apiFiles.files)
    }

    @Test
    fun `KT-74564 - link task takes freeCompilerArgs from the compilation assigned to the binary`() {
        val project = buildProjectWithMPP {
            kotlin {
                linuxX64 {
                    val foo = compilations.create("foo")
                    @Suppress("DEPRECATION")
                    foo.compilerOptions.options.freeCompilerArgs.add("-Xfoo")
                    binaries.executable { compilation = foo }
                }
            }
        }.evaluate()

        val linkTask = project.tasks.getByName("linkDebugExecutableLinuxX64") as KotlinNativeLink
        assertEquals(listOf("-Xfoo"), linkTask.toolOptions.freeCompilerArgs.get())
    }

    @Test
    fun `KotlinNativeLink task configures the parallelism limit service using the KOTLIN_NATIVE_LINK_MAX_WORKERS property, when set`() {
        val project = buildProjectWithMPP(
            preApplyCode = { propertiesExtension.set(KOTLIN_NATIVE_LINK_MAX_WORKERS, "3") }
        ) {
            // Force all tasks to instantiate eagerly, so the KotlinNativeLink's configureEach actions run
            tasks.all { }
            kotlin {
                iosSimulatorArm64().binaries.framework { }
            }
        }
        project.evaluate()

        assertEquals(3, project.maxParallelUsagesOf<KotlinNativeLink>())
    }

    @Test
    fun `KotlinNativeLink task does not register the parallelism limit service when the KOTLIN_NATIVE_LINK_MAX_WORKERS property is not set`() {
        val project = buildProjectWithMPP {
            // Force all tasks to instantiate eagerly, so the KotlinNativeLink's configureEach actions run
            tasks.all { }
            kotlin {
                iosSimulatorArm64().binaries.framework { }
            }
        }
        project.evaluate()

        assertFalse(project.isParallelismLimitServiceRegistered<KotlinNativeLink>())
    }

    @Test
    fun `KT-89241 - outputFile carries a dependency on the link task`() {
        val project = buildProjectWithMPP {
            kotlin { linuxX64().binaries.executable() }
        }.evaluate()
        val linkTask = project.tasks.named("linkDebugExecutableLinuxX64", KotlinNativeLink::class.java)

        val outputFile = linkTask.flatMap { it.outputFile }
        val builtBy = project.files(outputFile).buildDependencies.getDependencies(null).map { it.name }
        assertEquals(listOf("linkDebugExecutableLinuxX64"), builtBy)
        // Still readable at configuration time
        assertEquals("test.kexe", outputFile.get().name)
    }

    @Test
    fun `KT-89241 - link task declares produced files as outputs - not the whole destination directory`() {
        val project = buildProjectWithMPP {
            kotlin {
                linuxX64 {
                    binaries.executable()
                    binaries.staticLib()
                    binaries.sharedLib()
                }
                mingwX64 { binaries.sharedLib() }
                iosSimulatorArm64 {
                    binaries.executable()
                    binaries.sharedLib()
                    binaries.staticLib()
                    binaries.framework()
                    binaries.framework("static") { isStatic = true }
                    binaries.framework("staticArg") { freeCompilerArgs += "-Xstatic-framework" }
                    binaries.executable("noLightDebug") { freeCompilerArgs += "-Xadd-light-debug=disable" }
                }
            }
        }.evaluate()

        fun outputsOf(taskName: String): Set<File> = (project.tasks.getByName(taskName) as KotlinNativeLink).outputs.files.files
        fun bin(target: String, binary: String, vararg names: String): Set<File> {
            val dir = project.layout.buildDirectory.dir("bin/$target/$binary").get().asFile
            return names.map { dir.resolve(it) }.toSet()
        }

        assertEquals(bin("linuxX64", "debugExecutable", "test.kexe"), outputsOf("linkDebugExecutableLinuxX64"))
        assertEquals(bin("linuxX64", "debugTest", "test.kexe"), outputsOf("linkDebugTestLinuxX64"))
        assertEquals(bin("linuxX64", "debugStatic", "libtest.a", "libtest_api.h"), outputsOf("linkDebugStaticLinuxX64"))
        assertEquals(bin("linuxX64", "debugShared", "libtest.so", "libtest_api.h"), outputsOf("linkDebugSharedLinuxX64"))
        assertEquals(bin("mingwX64", "debugShared", "test.dll", "test_api.h", "test.def"), outputsOf("linkDebugSharedMingwX64"))

        // Apple binaries get a dSYM, release ones too because light debug info is on by default.
        // Static archives don't.
        assertEquals(
            bin("iosSimulatorArm64", "debugExecutable", "test.kexe", "test.kexe.dSYM"),
            outputsOf("linkDebugExecutableIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "releaseExecutable", "test.kexe", "test.kexe.dSYM"),
            outputsOf("linkReleaseExecutableIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "debugShared", "libtest.dylib", "libtest_api.h", "libtest.dylib.dSYM"),
            outputsOf("linkDebugSharedIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "debugStatic", "libtest.a", "libtest_api.h"),
            outputsOf("linkDebugStaticIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "debugFramework", "test.framework", "test.framework.dSYM"),
            outputsOf("linkDebugFrameworkIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "releaseFramework", "test.framework", "test.framework.dSYM"),
            outputsOf("linkReleaseFrameworkIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "staticDebugFramework", "static.framework"),
            outputsOf("linkStaticDebugFrameworkIosSimulatorArm64")
        )

        // Free compiler args change what the compiler writes
        assertEquals(
            bin("iosSimulatorArm64", "staticArgDebugFramework", "staticArg.framework"),
            outputsOf("linkStaticArgDebugFrameworkIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "noLightDebugReleaseExecutable", "noLightDebug.kexe"),
            outputsOf("linkNoLightDebugReleaseExecutableIosSimulatorArm64")
        )
        assertEquals(
            bin("iosSimulatorArm64", "noLightDebugDebugExecutable", "noLightDebug.kexe", "noLightDebug.kexe.dSYM"),
            outputsOf("linkNoLightDebugDebugExecutableIosSimulatorArm64")
        )
    }
}
