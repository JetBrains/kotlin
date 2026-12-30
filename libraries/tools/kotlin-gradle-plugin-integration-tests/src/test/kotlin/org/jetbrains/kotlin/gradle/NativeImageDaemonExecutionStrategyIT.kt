/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.LogLevel
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.wasm.WasmCompilationMode
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.util.checkedReplace
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.absolutePathString
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

@DisplayName("Kotlin compile via native image daemon execution strategy")
@MustRunOnChangesInBuildToolsApi
@OptIn(ExperimentalKotlinGradlePluginApi::class)
class NativeImageDaemonExecutionStrategyIT : KGPDaemonsBaseTest() {

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Falls back to in-process compilation when the native image distribution is invalid")
    @GradleTest
    fun testFallbackWithInvalidDist(gradleVersion: GradleVersion) {
        nativeDaemonProject(gradleVersion, useFallbackStrategy = true) {
            build("build", invalidDistArgument()) {
                assertExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.IN_PROCESS)
                assertNoExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed,
                    withSubstring = "Using fallback strategy (kotlin.daemon.useFallbackStrategy=true): Compile without Kotlin daemon",
                )
                assertHasDiagnostic(KotlinToolingDiagnostics.ExperimentalFeatureWarning, withSubstring = "Native image daemon")
                assertClassesCompiled()
            }
        }
    }

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Fails the build when the native image distribution is invalid and the fallback strategy is disabled")
    @GradleTest
    fun testNoFallbackWithInvalidDist(gradleVersion: GradleVersion) {
        nativeDaemonProject(gradleVersion, useFallbackStrategy = false) {
            buildAndFail("build", invalidDistArgument()) {
                assertNoExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.IN_PROCESS)
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed,
                    withSubstring = "Fallback strategy (kotlin.daemon.useFallbackStrategy=false, compiling without Kotlin daemon) is turned off.",
                )
            }
        }
    }

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Fails the build when the native image distribution path is not specified, even with the fallback strategy")
    @GradleTest
    fun testMissingDistPathFailsBuild(gradleVersion: GradleVersion) {
        nativeDaemonProject(gradleVersion, useFallbackStrategy = true) {
            buildAndFail("build") {
                assertTasksFailed(":app:compileKotlin")
                assertOutputLineContains(
                    "Can't start Kotlin native image daemon, because the path to the native image distribution is not specified"
                )
                assertNoExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.IN_PROCESS)
            }
        }
    }

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Fails the build when the compiler version does not support the native image daemon, even with the fallback strategy")
    @GradleTest
    fun testUnsupportedCompilerVersionFailsBuild(gradleVersion: GradleVersion) {
        nativeDaemonProject(
            gradleVersion,
            useFallbackStrategy = true,
            compilerVersion = COMPILER_WITHOUT_NATIVE_IMAGE_DAEMON,
        ) {
            buildAndFail("build", invalidDistArgument()) {
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.NativeImageDaemonUnsupportedCompilerVersion,
                    withSubstring = "Kotlin compiler version '$COMPILER_WITHOUT_NATIVE_IMAGE_DAEMON' does not support the native image daemon",
                )
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                assertNoExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.IN_PROCESS)
                assertTasksFailed(":app:compileKotlin")
            }
        }
    }

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Compiles in the native image daemon, including an incremental rebuild")
    @GradleTest
    fun testNativeDaemonCompilation(gradleVersion: GradleVersion) {
        val nativeImageDistPath = System.getProperty(NATIVE_IMAGE_DIST_PATH_PROPERTY)
        assumeTrue(nativeImageDistPath != null) {
            "The native image distribution is not available, build with 'kotlin.build.native-image.kotlin-daemon=true'"
        }
        val distArgument = "-P$NATIVE_IMAGE_DIST_PATH_GRADLE_PROPERTY=$nativeImageDistPath"

        nativeDaemonProject(gradleVersion, useFallbackStrategy = false) {
            build("build", distArgument) {
                assertExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                assertClassesCompiled()
            }

            subProject("app").kotlinSourcesDir().resolve("classes.kt").modify {
                it.checkedReplace("class B", "//class B")
            }

            build("build", distArgument) {
                assertExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                val classesDir = subProject("app").kotlinClassesDir().resolve("foo")
                assertFileExists(classesDir.resolve("A.class"))
                assertFileNotExists(classesDir.resolve("B.class"))
            }
        }
    }

    @TestMetadata("empty")
    @DisplayName("Compiles an open-world Wasm build with a published dependency in the native image daemon")
    @GradleTest
    fun testNativeDaemonOpenWorldWasmDependency(gradleVersion: GradleVersion) {
        val nativeImageDistPath = System.getProperty(NATIVE_IMAGE_DIST_PATH_PROPERTY)
        assumeTrue(nativeImageDistPath != null) {
            "The native image distribution is not available, build with 'kotlin.build.native-image.kotlin-daemon=true'"
        }
        val distArgument = "-P$NATIVE_IMAGE_DIST_PATH_GRADLE_PROPERTY=$nativeImageDistPath"

        project(
            projectName = "empty",
            gradleVersion = gradleVersion,
            addHeapDumpOptions = false,
            enableKotlinDaemonMemoryLimitInMb = null,
            buildOptions = defaultBuildOptions
                .disableIsolatedProjectsBecauseOfJsAndWasmKT75899()
                .copy(
                    wasmOptions = BuildOptions.WasmOptions(
                        compilationMode = WasmCompilationMode.MULTIMODULE_OPEN_WORLD,
                    ),
                    compilerExecutionStrategy = KotlinCompilerExecutionStrategy.NATIVE_DAEMON,
                    useDaemonFallbackStrategy = false,
                ),
        ) {
            plugins {
                kotlin("multiplatform")
            }

            buildScriptInjection {
                project.applyMultiplatform {
                    wasmJs {
                        binaries.executable()
                        d8()
                    }
                }

                kotlinMultiplatform.sourceSets.getByName("wasmJsMain").dependencies {
                    implementation(PUBLISHED_KLIB_DEPENDENCY)
                }
            }

            projectPath.resolve("src/wasmJsMain/kotlin/main.kt")
                .also { it.parent.createDirectories() }
                .writeText(
                    """
                    import kotlinx.collections.immutable.persistentListOf

                    fun main() {
                        println(persistentListOf("$PUBLISHED_KLIB_MESSAGE").toString())
                    }
                    """.trimIndent()
                )

            build(":wasmJsD8ProductionRun", distArgument) {
                assertTasksExecuted(":wasmJsD8ProductionRun")
                assertExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                assertOutputLineContains(PUBLISHED_KLIB_OUTPUT)
            }
        }
    }

    @TestMetadata("kotlinBuiltins")
    @DisplayName("Uses the heap limit configured in Gradle for the native image daemon")
    @GradleTest
    fun testNativeDaemonHeapLimit(gradleVersion: GradleVersion) {
        val nativeImageDistPath = System.getProperty(NATIVE_IMAGE_DIST_PATH_PROPERTY)
        assumeTrue(nativeImageDistPath != null) {
            "The native image distribution is not available, build with 'kotlin.build.native-image.kotlin-daemon=true'"
        }
        val distArgument = "-P$NATIVE_IMAGE_DIST_PATH_GRADLE_PROPERTY=$nativeImageDistPath"

        nativeDaemonProject(gradleVersion, useFallbackStrategy = false) {
            build(
                "build",
                distArgument,
                "-Pkotlin.daemon.jvmargs=$NATIVE_DAEMON_MAX_HEAP_SIZE_ARGUMENT",
                buildOptions = buildOptions.copy(logLevel = LogLevel.DEBUG),
            ) {
                assertExecutionStrategyFinishLog(KotlinCompilerExecutionStrategy.NATIVE_DAEMON)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                assertKotlinDaemonJvmOptions(listOf(NATIVE_DAEMON_MAX_HEAP_SIZE_ARGUMENT))
                assertClassesCompiled()
            }
        }
    }

    private fun nativeDaemonProject(
        gradleVersion: GradleVersion,
        useFallbackStrategy: Boolean,
        compilerVersion: String? = null,
        test: TestProject.() -> Unit,
    ) {
        project(
            projectName = "kotlinBuiltins",
            gradleVersion = gradleVersion,
            addHeapDumpOptions = false,
            enableKotlinDaemonMemoryLimitInMb = null,
            compilerVersion = compilerVersion,
            buildOptions = defaultBuildOptions.copy(
                useDaemonFallbackStrategy = useFallbackStrategy,
                compilerExecutionStrategy = KotlinCompilerExecutionStrategy.NATIVE_DAEMON,
            ),
        ) {
            gradleProperties.appendText(
                """
                |
                |kotlin.jvm.target.validation.mode=ignore
                """.trimMargin()
            )
            test()
        }
    }

    private fun TestProject.invalidDistArgument(): String {
        val emptyDist = projectPath.resolve("invalid-native-image-dist").createDirectories()
        return "-P$NATIVE_IMAGE_DIST_PATH_GRADLE_PROPERTY=${emptyDist.absolutePathString()}"
    }

    private fun TestProject.assertClassesCompiled() {
        val classesDir = subProject("app").kotlinClassesDir().resolve("foo")
        assertFileExists(classesDir.resolve("MainKt.class"))
        assertFileExists(classesDir.resolve("A.class"))
        assertFileExists(classesDir.resolve("B.class"))
    }

    private companion object {
        const val NATIVE_IMAGE_DIST_PATH_PROPERTY = "kotlin.native-image.dist.path"
        const val NATIVE_IMAGE_DIST_PATH_GRADLE_PROPERTY = "kotlin.internal.nativeImage.distPath"
        const val COMPILER_WITHOUT_NATIVE_IMAGE_DAEMON = TestVersions.Kotlin.STABLE_RELEASE
        const val PUBLISHED_KLIB_DEPENDENCY = "org.jetbrains.kotlinx:kotlinx-collections-immutable:0.4.0"
        const val PUBLISHED_KLIB_MESSAGE = "Hello from published KLIB"
        const val PUBLISHED_KLIB_OUTPUT = "[$PUBLISHED_KLIB_MESSAGE]"
        const val NATIVE_DAEMON_MAX_HEAP_SIZE = "768m"
        const val NATIVE_DAEMON_MAX_HEAP_SIZE_ARGUMENT = "-Xmx$NATIVE_DAEMON_MAX_HEAP_SIZE"
    }
}
