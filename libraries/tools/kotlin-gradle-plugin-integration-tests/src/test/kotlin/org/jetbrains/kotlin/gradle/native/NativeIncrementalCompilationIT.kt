/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.utils.normalizedAbsolutePath
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInNative
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.appendText
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OsCondition(
    // Disabled on Windows for now.
    supportedOn = [OS.LINUX, OS.MAC],
    enabledOnCI = [OS.LINUX, OS.MAC]
)
@DisplayName("Tests for K/N incremental compilation")
@NativeGradlePluginTests
@MustRunOnChangesInNative
class NativeIncrementalCompilationIT : KGPBaseTest() {

    override val defaultBuildOptions = super.defaultBuildOptions.copy(
        nativeOptions = BuildOptions.NativeOptions(
            incremental = true
        )
    )

    @TestMetadata("native-incremental-simple")
    @DisplayName("KT-63742: Check that kotlinNativeLink task passes all required args for cache orchestration and ic")
    @GradleTest
    fun checkArgumentsForIncrementalCache(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-simple", gradleVersion) {

            val compilerCacheOrchestrationArgs = arrayOf(
                "-Xauto-cache-from=${getGradleUserHome()}",
                "-Xbackend-threads=4"
            )

            val icCacheDir = projectPath.toRealPath().resolve("build").resolve("kotlin-native-ic-cache").resolve("debugExecutable")
            val incrementalCacheArgs = arrayOf(
                "-Xenable-incremental-compilation",
                "-Xic-cache-dir=${icCacheDir.toFile().normalizedAbsolutePath().toString()}"
            )

            // disabled incremental cache parameter
            val withoutIncrementalCacheBuildOptions = defaultBuildOptions.copy(
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = false
                )
            )
            build("linkDebugExecutableHost", buildOptions = withoutIncrementalCacheBuildOptions) {
                extractNativeTasksCommandLineArgumentsFromOutput(":linkDebugExecutableHost") {
                    assertCommandLineArgumentsContain(*compilerCacheOrchestrationArgs)
                    assertCommandLineArgumentsDoNotContain(*incrementalCacheArgs)
                }
            }


            // enabled incremental cache parameter, disabled configuration cache
            val withIncrementalCacheBuildOptions = defaultBuildOptions.copy(
                configurationCache = BuildOptions.ConfigurationCacheValue.DISABLED,
                isolatedProjects = BuildOptions.IsolatedProjectsMode.DISABLED,
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = true,
                )
            )
            build("clean", "linkDebugExecutableHost", buildOptions = withIncrementalCacheBuildOptions) {
                extractNativeTasksCommandLineArgumentsFromOutput(":linkDebugExecutableHost") {
                    assertCommandLineArgumentsContain(*(compilerCacheOrchestrationArgs + incrementalCacheArgs))
                }
            }

            // enabled incremental cache and configuration cache parameters
            val withIncrementalCacheAndConfigurationCacheBuildOptions = defaultBuildOptions.copy(
                nativeOptions = defaultBuildOptions.nativeOptions.copy(
                    incremental = true
                )
            )
            build("clean", "linkDebugExecutableHost", buildOptions = withIncrementalCacheAndConfigurationCacheBuildOptions) {
                extractNativeTasksCommandLineArgumentsFromOutput(":linkDebugExecutableHost") {
                    assertCommandLineArgumentsContain(*(compilerCacheOrchestrationArgs + incrementalCacheArgs))
                }
            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("Smoke test")
    @GradleTest
    fun checkIncrementalCacheIsCreated(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-simple", gradleVersion) {
            build("linkDebugExecutableHost") {
                assertDirectoryExists(
                    getFileCache("native-incremental-simple", "src/hostMain/kotlin/main.kt")
                )
            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("Custom binary option")
    @GradleTest
    fun customBinaryOption(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-simple", gradleVersion) {
            buildGradleKts.appendText(
                """
                |
                |kotlin {
                |    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile>().configureEach {
                |        compilerOptions {
                |            freeCompilerArgs.add("-Xbinary=gc=noop")
                |        }
                |    }
                |}
                """.trimMargin())
            build("linkDebugExecutableHost") {
                assertDirectoryExists(
                    getFileCache("native-incremental-simple", "src/hostMain/kotlin/main.kt")
                )
            }
        }
    }

    @TestMetadata("native-incremental-multifile")
    @DisplayName("IC works after compilation error (test 1)")
    @GradleTest
    fun compilationError1(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-multifile", gradleVersion) {
            var mainKtCacheModified = 0L
            var fooKtCacheModified = 0L
            val mainKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/main.kt")
            val fooKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/foo.kt")
            build("linkDebugExecutableHost") {
                assertDirectoryExists(mainKtCache)
                assertDirectoryExists(fooKtCache)
                mainKtCacheModified = mainKtCache.toFile().lastModified()
                fooKtCacheModified = fooKtCache.toFile().lastModified()
            }

            val fooKt = kotlinSourcesDir("hostMain").resolve("foo.kt")
            fooKt.writeText("fun foo(): Int = \"zzz\"")

            buildAndFail("linkDebugExecutableHost") {
                assertTasksFailed(":compileKotlinHost")
            }

            fooKt.writeText("fun foo(): Int = 42")

            build("linkDebugExecutableHost") {
                assertDirectoryExists(mainKtCache)
                assertDirectoryExists(fooKtCache)
                assertEquals(mainKtCacheModified, mainKtCache.toFile().lastModified())
                assertEquals(fooKtCacheModified, fooKtCache.toFile().lastModified())
            }
        }
    }

    @TestMetadata("native-incremental-multifile")
    @DisplayName("IC works after compilation error (test 2)")
    @GradleTest
    fun compilationError2(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-multifile", gradleVersion) {
            var mainKtCacheModified = 0L
            var fooKtCacheModified = 0L
            val mainKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/main.kt")
            val fooKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/foo.kt")
            build("linkDebugExecutableHost") {
                assertDirectoryExists(mainKtCache)
                assertDirectoryExists(fooKtCache)
                mainKtCacheModified = mainKtCache.toFile().lastModified()
                fooKtCacheModified = fooKtCache.toFile().lastModified()
            }

            val fooKt = kotlinSourcesDir("hostMain").resolve("foo.kt")
            fooKt.writeText("fun foo(): Int = \"zzz\"")

            buildAndFail("linkDebugExecutableHost") {
                assertTasksFailed(":compileKotlinHost")
            }

            fooKt.writeText("fun foo(): String = \"zzz\"")

            build("linkDebugExecutableHost") {
                assertDirectoryExists(mainKtCache)
                assertDirectoryExists(fooKtCache)
                assertNotEquals(mainKtCacheModified, mainKtCache.toFile().lastModified())
                assertNotEquals(fooKtCacheModified, fooKtCache.toFile().lastModified())
            }
        }
    }

    @TestMetadata("native-incremental-multifile")
    @DisplayName("KT-86798: stale IC cache from a different compiler version is invalidated")
    @GradleTest
    fun staleCacheInvalidatedOnCompilerFingerprintMismatch(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-multifile", gradleVersion) {
            val mainKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/main.kt")
            val fooKtCache = getFileCache("native-incremental-multifile", "src/hostMain/kotlin/foo.kt")
            build("linkDebugExecutableHost") {
                assertDirectoryExists(mainKtCache)
                assertDirectoryExists(fooKtCache)
            }

            // Simulate switching to a different Kotlin/Native version without running `clean`:
            // rewrite the recorded compilerFingerprint in every cached file's metadata to a bogus value.
            val bogusFingerprint = "stale-compiler-fingerprint-4242"
            val icCacheRoot = projectPath.resolve("build").resolve("kotlin-native-ic-cache").toFile()
            val tamperedMetadataFiles = icCacheRoot.walkTopDown().filter { it.name == "metadata.properties" }.toList()
            assert(tamperedMetadataFiles.isNotEmpty()) { "No cache metadata.properties found under $icCacheRoot" }
            tamperedMetadataFiles.forEach { metadata ->
                val patched = metadata.readText().lines().joinToString("\n") { line ->
                    if (line.startsWith("compilerFingerprint=")) "compilerFingerprint=$bogusFingerprint" else line
                }
                metadata.writeText(patched)
            }

            // A real version switch makes the compile task non-up-to-date, so the compiler re-runs
            // and re-reads the IC cache. Reproduce that by touching a source file.
            kotlinSourcesDir("hostMain").resolve("main.kt").appendText("\n// force recompile\n")

            build("linkDebugExecutableHost") {
                // foo.kt is otherwise unchanged, so its content hash still matches. Before the fix its
                // cache is reused as-is and the bogus fingerprint survives; after the fix the mismatch is
                // detected, the stale cache is dropped and rebuilt with the real compiler fingerprint.
                assertFileDoesNotContain(fooKtCache.resolve("metadata.properties"), bogusFingerprint)
            }
        }
    }

    @TestMetadata("native-incremental-multi-project")
    @DisplayName("Check dependencies on project level")
    @GradleTest
    fun inProjectDependencies(gradleVersion: GradleVersion) {
        nativeProject("native-incremental-multi-project", gradleVersion, configureSubProjects = true) {
            var fooKtCacheModified = 0L
            var barKtCacheModified = 0L
            var mainKtCacheModified = 0L
            val fooKtCache = getFileCache(
                "MultiProject:library", "library/src/hostMain/kotlin/foo.kt",
                executableProjectName = "program"
            )
            val barKtCache = getFileCache(
                "MultiProject:program", "program/src/hostMain/kotlin/bar.kt",
                executableProjectName = "program"
            )
            val mainKtCache = getFileCache(
                "MultiProject:program", "program/src/hostMain/kotlin/main.kt",
                executableProjectName = "program"
            )
            build("linkDebugExecutableHost") {
                assertDirectoryExists(fooKtCache)
                assertDirectoryExists(barKtCache)
                assertDirectoryExists(mainKtCache)
                fooKtCacheModified = fooKtCache.toFile().lastModified()
                barKtCacheModified = barKtCache.toFile().lastModified()
                mainKtCacheModified = mainKtCache.toFile().lastModified()
            }

            val fooKt = projectPath.resolve("library/src/hostMain/kotlin").resolve("foo.kt")
            fooKt.writeText("fun foo(): Int = 41")

            build("linkDebugExecutableHost") {
                assertDirectoryExists(fooKtCache)
                assertDirectoryExists(barKtCache)
                assertDirectoryExists(mainKtCache)
                assertNotEquals(fooKtCacheModified, fooKtCache.toFile().lastModified())
                assertEquals(barKtCacheModified, barKtCache.toFile().lastModified())
                assertNotEquals(mainKtCacheModified, mainKtCache.toFile().lastModified())
            }
        }
    }

    @TestMetadata("native-incremental-simple")
    @DisplayName("KT-92850: external library residing outside of the Gradle user home is not compiled incrementally")
    @GradleTest
    fun externalLibraryOutsideOfGradleUserHome(gradleVersion: GradleVersion) {
        // Gradle uses the artifacts from a local Maven repository in place, without copying them to the Gradle user home.
        val externalLibrary = nativeProject("native-incremental-simple", gradleVersion, projectPathAdditionalSuffix = "external") {
            settingsBuildScriptInjection { settings.rootProject.name = "externalLibrary" }
            kotlinSourcesDir("hostMain").resolve("main.kt").writeText("fun external(): Int = 42")
        }.publish()

        nativeProject("native-incremental-simple", gradleVersion) {
            addPublishedProjectToRepositories(externalLibrary)
            val externalLibraryCoordinate = externalLibrary.rootCoordinate
            buildScriptInjection {
                kotlinMultiplatform.sourceSets.getByName("commonMain").dependencies {
                    implementation(externalLibraryCoordinate)
                }
            }
            val mainKt = kotlinSourcesDir("hostMain").resolve("main.kt")
            mainKt.writeText("fun main() = println(external())")

            val mainKtCache = getFileCache("native-incremental-simple", "src/hostMain/kotlin/main.kt")
            fun assertOnlyProjectIsCompiledIncrementally() {
                assertDirectoryExists(mainKtCache)
                assertEquals(
                    listOf(mainKtCache.parent.name),
                    mainKtCache.parent.parent.listDirectoryEntries().filter { it.isDirectory() }.map { it.name }
                )
            }

            build("linkDebugExecutableHost") {
                assertOnlyProjectIsCompiledIncrementally()
            }

            // The file with external dependencies has to be available when the configuration is restored from the cache as well.
            projectPath.resolve("build/tmp").toFile().deleteRecursively()
            mainKt.writeText("fun main() = println(external() + 1)")
            build("linkDebugExecutableHost") {
                assertConfigurationCacheReused()
                assertFileExists(projectPath.resolve("build/tmp/linkDebugExecutableHost/external-dependencies.deps"))
                assertOnlyProjectIsCompiledIncrementally()
            }
        }
    }
}
