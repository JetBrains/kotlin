/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInFrontend
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import kotlin.test.assertEquals

@MppGradlePluginTests
@DisplayName("K2: custom tests")
@MustRunOnChangesInGradle
@MustRunOnChangesInFrontend
class CustomTests : KGPBaseTest() {
    @TestMetadata("k2-serialization-plugin-in-common-sourceset")
    @GradleTest
    @DisplayName("Serialization plugin in common source set. KT-56911")
    fun testHmppDependenciesInJsTests(gradleVersion: GradleVersion) {
        project(
            "k2-serialization-plugin-in-common-sourceset",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            val taskToExecute = ":compileKotlinJs"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-mpp-without-js")
    @GradleTest
    @DisplayName("HMPP compilation without JS target. KT-57376, KT-57377, KT-57635, KT-57654")
    fun testHmppCompilationWithoutJsTarget(gradleVersion: GradleVersion) {
        with(project("k2-mpp-without-js", gradleVersion)) {
            val taskToExecute = ":compileIntermediateMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-native-intermediate-metadata")
    @GradleTest
    @DisplayName("Native metadata of intermediate with reference to internal in common. KT-58219")
    fun nativeMetadataOfIntermediateWithReferenceToInternalInCommon(gradleVersion: GradleVersion) {
        with(project("k2-native-intermediate-metadata", gradleVersion)) {
            val taskToExecute = ":compileNativeMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-native-intermediate-multiple-targets")
    @GradleTest
    @DisplayName("Native metadata of intermediate with multiple targets. KT-61461")
    fun nativeMetadataOfIntermediateWithMultipleTargets(gradleVersion: GradleVersion) {
        with(project("k2-native-intermediate-multiple-targets", gradleVersion)) {
            val taskToExecute = ":compileNativeMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("kt-581450-mpp-native-shared-crash")
    @GradleTest
    @DisplayName("Compiling shared native source with FirFakeOverrideGenerator referencing a common entity. KT-58145")
    fun kt581450MppNativeSharedCrash(gradleVersion: GradleVersion) {
        with(
            project(
                "kt-581450-mpp-native-shared-crash",
                gradleVersion,
            )
        ) {
            val taskToExecute = ":compileNativeMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("kt-58444-native-shared-constant-intrinsic")
    @GradleTest
    @DisplayName("Compiling shared native source with intrinsic initializer from common source set in Native-shared source set. KT-58444")
    fun kt58444NativeSharedConstantIntrinsic(gradleVersion: GradleVersion) {
        with(
            project(
                "kt-58444-native-shared-constant-intrinsic",
                gradleVersion,
            )
        ) {
            val taskToExecute = ":compileNativeMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-java-dep-unresolved-annotation-argument")
    @GradleTest
    @DisplayName("Java binary dependency class contains unresolved annotation argument. KT-60181")
    fun kt60181JavaDependencyAnnotatedWithUnresolved(gradleVersion: GradleVersion) {
        with(
            project(
                "k2-java-dep-unresolved-annotation-argument",
                gradleVersion,
            )
        ) {
            val taskToExecute = ":compileKotlin"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-mpp-opt-in-in-platform")
    @GradleTest
    @DisplayName("All source sets have opt-in for annotation defined in platform source set. KT-60755")
    fun kt60755OptInDefinedInPlatform(gradleVersion: GradleVersion) {
        with(
            project(
                "k2-mpp-opt-in-in-platform",
                gradleVersion,
            )
        ) {
            val taskToExecute = ":compileKotlinJvm"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
                assertOutputDoesNotContain("Opt-in requirement marker foo.bar.MyOptIn is unresolved")
            }
        }
    }

    @TestMetadata("k2-serialization-plugin-in-common-sourceset")
    @GradleTest
    @DisplayName("Common metadata compilation. KT-60943")
    fun kt60943CommonMetadataCompilation(gradleVersion: GradleVersion) {
        project(
            "k2-serialization-plugin-in-common-sourceset",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            val taskToExecute = ":compileCommonMainKotlinMetadata"
            build(taskToExecute) {
                assertTasksExecuted(taskToExecute)
            }
        }
    }

    @TestMetadata("k2-kt-61540-expect-actual-discrimination")
    @GradleTest
    @DisplayName("Common metadata compilation (expect actual discrimination). KT-61540")
    fun kt60438MetadataExpectActualDiscrimination(gradleVersion: GradleVersion) {
        project(
            "k2-kt-61540-expect-actual-discrimination", gradleVersion,
        ) {
            build("assemble") {
                assertTasksExecuted(":compileCommonMainKotlinMetadata")
                assertTasksExecuted(":compileNativeMainKotlinMetadata")
                assertTasksExecuted(":compileLinuxMainKotlinMetadata")
            }
        }
    }

    @TestMetadata("k2-no-overload-resolution-ambiguity-between-expect-and-non-expect-in-native")
    @GradleTest
    @DisplayName("No overload resolution ambiguity between expect and non-expect in native")
    fun kt61778NoOverloadResolutionAmbiguityBetweenExpectAndNonExpectInNative(gradleVersion: GradleVersion) {
        project(
            "k2-no-overload-resolution-ambiguity-between-expect-and-non-expect-in-native", gradleVersion,
        ) {
            build("compileCommonMainKotlinMetadata", buildOptions = buildOptions.disableBuildCache(TEST_READS_TASK_OUTPUT)) {
                assertTasksExecuted(":compileCommonMainKotlinMetadata")
                extractNativeTasksCommandLineArgumentsFromOutput(":compileCommonMainKotlinMetadata") {
                    val stdlibCounts = args.count { it != "-nostdlib" && it.contains("stdlib") }
                    assertEquals(
                        1,
                        stdlibCounts,
                        "Expected a single stdlib in the command line arguments, but got $stdlibCounts"
                    )
                }
            }
        }
    }

    @TestMetadata("k2-native-metadata-compilation-with-constant-expressions")
    @GradleTest
    @DisplayName("Native metadata compilation with constant expressions (KT-63835)")
    fun nativeMetadataCompilationWithConstantExpressions(gradleVersion: GradleVersion) {
        project("k2-native-metadata-compilation-with-constant-expressions", gradleVersion) {
            build("compileCommonMainKotlinMetadata") {
                assertTasksExecuted(":compileCommonMainKotlinMetadata")
            }
        }
    }

    @TestMetadata("k2-common-native-against-other-klib")
    @GradleTest
    @DisplayName("Native metadata compilation against other klib (KT-65840)")
    fun nativeMetadataCompilationWithAgainstOtherKlib(gradleVersion: GradleVersion) {
        project("k2-common-native-against-other-klib", gradleVersion) {
            subprojects("app", "lib").buildScriptInjection {
                kotlinMultiplatform.apply {
                    applyDefaultHierarchyTemplate()
                    linuxX64()
                    macosArm64()

                    compilerOptions.freeCompilerArgs.add("-Xrender-internal-diagnostic-names")
                }
            }
            build(":app:compileNativeMainKotlinMetadata") {
                assertTasksExecuted(":app:compileNativeMainKotlinMetadata")
            }
        }
    }
}

@NativeGradlePluginTests
@OsCondition(supportedOn = [OS.MAC], enabledOnCI = [OS.MAC])
@DisplayName("K2: custom MacOS tests")
@MustRunOnChangesInGradle
@MustRunOnChangesInFrontend
class CustomMacOSTests : KGPBaseTest() {

    @TestMetadata("k2-universal-metadata-compilation-with-constant-expressions")
    @GradleTest
    @DisplayName("Universal metadata compilation with constant expressions (KT-63835)")
    fun universalMetadataCompilationWithConstantExpressions(gradleVersion: GradleVersion) {
        project(
            "k2-universal-metadata-compilation-with-constant-expressions",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            build("assemble") {
                assertTasksExecuted(":assemble")
                assertTasksExecuted(":compileIosMainKotlinMetadata")
            }
        }
    }
}
