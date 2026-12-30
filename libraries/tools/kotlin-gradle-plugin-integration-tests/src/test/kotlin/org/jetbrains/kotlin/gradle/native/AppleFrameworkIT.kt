/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.api.logging.configuration.WarningMode
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.util.replaceText
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.io.path.*
import kotlin.test.assertEquals


@OsCondition(supportedOn = [OS.MAC], enabledOnCI = [OS.MAC])
@DisplayName("Tests for K/N with Apple Framework")
@NativeGradlePluginTests
@MustRunOnChangesInGradle
class AppleFrameworkIT : KGPBaseTest() {

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Assembling AppleFrameworkForXcode tasks for IosArm64")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldAssembleAppleFrameworkForXcodeForIosArm64(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to projectPath.resolve("shared/build/builtProductsDir").toString(),
            )

            build("assembleDebugAppleFrameworkForXcodeIosArm64", "symbolicLinkToAssembleDebugAppleFrameworkForXcodeIosArm64", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleDebugAppleFrameworkForXcodeIosArm64")
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/builtProductsDir/sdk.framework",
                    "shared/build/xcode-frameworks/debug/iphoneos/sdk.framework",
                )
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/builtProductsDir/sdk.framework.dSYM",
                    "shared/build/xcode-frameworks/debug/iphoneos/sdk.framework.dSYM",
                )

                assertFileInProjectContains(
                    "shared/build/builtProductsDir/sdk.framework/Modules/module.modulemap",
                    "framework module \"sdk\"",
                )
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework.dSYM")
            }

            build("assembleCustomDebugAppleFrameworkForXcodeIosArm64", "symbolicLinkToAssembleCustomDebugAppleFrameworkForXcodeIosArm64", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleCustomDebugAppleFrameworkForXcodeIosArm64")
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/builtProductsDir/lib.framework",
                    "shared/build/xcode-frameworks/debug/iphoneos/lib.framework",
                )
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/builtProductsDir/lib.framework.dSYM",
                    "shared/build/xcode-frameworks/debug/iphoneos/lib.framework.dSYM",
                )
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/lib.framework")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/lib.framework.dSYM")
            }

            build(
                "assembleWithoutSymbolicLinkDebugAppleFrameworkForXcodeIosArm64",
                "symbolicLinkToAssembleWithoutSymbolicLinkDebugAppleFrameworkForXcodeIosArm64",
                "-Pkotlin.native.createSymbolicLinkToFrameworkInBuiltProductsDir=false",
                environmentVariables = environmentVariables
            ) {
                assertTasksExecuted(":shared:assembleWithoutSymbolicLinkDebugAppleFrameworkForXcodeIosArm64")
                assertFileInProjectNotExists("shared/build/builtProductsDir/withoutSymbolicLink.framework")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/withoutSymbolicLink.framework")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/withoutSymbolicLink.framework.dSYM")
            }

            // the old name still works, with a deprecation warning
            build(
                "symbolicLinkToAssembleWithoutSymbolicLinkDebugAppleFrameworkForXcodeIosArm64",
                "-Pkotlin.apple.createSymbolicLinkToFrameworkInBuiltProductsDir=false",
                environmentVariables = environmentVariables
            ) {
                assertHasDiagnostic(KotlinToolingDiagnostics.DeprecatedPropertyWithReplacement)
                assertTasksSkipped(":shared:symbolicLinkToAssembleWithoutSymbolicLinkDebugAppleFrameworkForXcodeIosArm64")
                assertFileInProjectNotExists("shared/build/builtProductsDir/withoutSymbolicLink.framework")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("KT-76278: framework is linked into the Debug products dir for indexing")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldLinkAppleFrameworkForXcodeIndexing(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val buildDir = projectPath.resolve("shared/build/dd/Build/Products")
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "Release",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILD_DIR" to buildDir.toString(),
                "EFFECTIVE_PLATFORM_NAME" to "-iphoneos",
                "BUILT_PRODUCTS_DIR" to buildDir.resolve("Release-iphoneos").toString(),
            )
            val tasks = arrayOf(
                "assembleReleaseAppleFrameworkForXcodeIosArm64",
                "symbolicLinkToAssembleReleaseAppleFrameworkForXcodeIosArm64",
            )

            build(*tasks, environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:symbolicLinkToAssembleReleaseAppleFrameworkForXcodeIosArm64")
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/dd/Build/Products/Release-iphoneos/sdk.framework",
                    "shared/build/xcode-frameworks/Release/iphoneos/sdk.framework",
                )
                // the indexer looks in the Debug folder
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/dd/Build/Products/Debug-iphoneos/sdk.framework",
                    "shared/build/xcode-frameworks/Release/iphoneos/sdk.framework",
                )
                assertFileInProjectNotExists("shared/build/dd/Build/Products/Debug-iphoneos/sdk.framework.dSYM")
                // marked like Xcode's own output, so Clean Build Folder removes it
                val debugProductsDir = projectPath.resolve("shared/build/dd/Build/Products/Debug-iphoneos")
                assertEquals(
                    "true",
                    ProcessBuilder("xattr", "-p", "com.apple.xcode.CreatedByBuildSystem", debugProductsDir.toString())
                        .start().inputStream.bufferedReader().readText().trim(),
                )
                // the index arena is used when present, never created
                assertFileInProjectNotExists("shared/build/dd/Index.noindex")
            }

            projectPath.resolve("shared/build/dd/Index.noindex/Build/Products").createDirectories()

            build(*tasks, environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:symbolicLinkToAssembleReleaseAppleFrameworkForXcodeIosArm64")
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/dd/Index.noindex/Build/Products/Debug-iphoneos/sdk.framework",
                    "shared/build/xcode-frameworks/Release/iphoneos/sdk.framework",
                )
            }

            build(*tasks, environmentVariables = environmentVariables) {
                assertTasksUpToDate(":shared:symbolicLinkToAssembleReleaseAppleFrameworkForXcodeIosArm64")
            }

            build("clean")

            build(
                *tasks,
                "-Pkotlin.native.createSymbolicLinkToFrameworkForXcodeIndexing=false",
                environmentVariables = environmentVariables,
            ) {
                assertSymlinkInProjectPointsToProjectPath(
                    "shared/build/dd/Build/Products/Release-iphoneos/sdk.framework",
                    "shared/build/xcode-frameworks/Release/iphoneos/sdk.framework",
                )
                assertFileInProjectNotExists("shared/build/dd/Build/Products/Debug-iphoneos")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Assembling fat AppleFrameworkForXcode tasks for Arm64 and X64 simulators")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldAssembleAppleFrameworkForXcodeForArm64AndX64Simulators(
        gradleVersion: GradleVersion,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
            buildOptions = defaultBuildOptions
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "Release",
                "PLATFORM_NAME" to "iphonesimulator",
                "ARCHS" to "arm64 x86_64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to projectPath.resolve("shared/build/builtProductsDir").toString(),
            )
            build("assembleReleaseAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:linkReleaseFrameworkIosSimulatorArm64")
                assertTasksExecuted(":shared:linkReleaseFrameworkIosX64")
                assertTasksExecuted(":shared:assembleReleaseAppleFrameworkForXcode")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/Release/iphonesimulator/sdk.framework")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/Release/iphonesimulator/sdk.framework.dSYM")
                assertFileInProjectContains(
                    "shared/build/xcode-frameworks/Release/iphonesimulator/sdk.framework/Modules/module.modulemap",
                    "framework module \"sdk\"",
                )
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("MacOS framework has symlinks")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldCheckThatMacOSFrameworkHasSymlinks(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "macosx",
                "ARCHS" to "arm64",
                "EXPANDED_CODE_SIGN_IDENTITY" to "-",
                "TARGET_BUILD_DIR" to testBuildDir.toString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to projectPath.resolve("shared/build/builtProductsDir").toString(),
            )
            build(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleDebugAppleFrameworkForXcodeMacosArm64")
                assertSymlinkInProjectExists("shared/build/xcode-frameworks/debug/macosx/sdk.framework/Headers")
                assertSymlinkExists(testBuildDir.resolve("build/xcode-derived/sdk.framework/Headers"))
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSign executes normally when signing is disabled")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun testEmbedAnsSignExecutionWithoutSigning(
        gradleVersion: GradleVersion,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )
            build(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertDirectoryInProjectExists("build/xcode-derived/sdk.framework")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSign builds only requested iOS simulator framework")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldBuildOnlyRequestedIosSimulatorFrameworkForEmbedAndSign(
        gradleVersion: GradleVersion,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            fun environmentVariables(configuration: String) = EnvironmentalVariables(
                "CONFIGURATION" to configuration,
                "PLATFORM_NAME" to "iphonesimulator",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            build(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables("Debug")) {
                assertTasksExecuted(
                    ":shared:linkDebugFrameworkIosSimulatorArm64",
                    ":shared:assembleDebugAppleFrameworkForXcodeIosSimulatorArm64",
                )
                assertTasksAreNotInTaskGraph(":shared:linkReleaseFrameworkIosSimulatorArm64")
            }

            build(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables("Release")) {
                assertTasksExecuted(
                    ":shared:linkReleaseFrameworkIosSimulatorArm64",
                    ":shared:assembleReleaseAppleFrameworkForXcodeIosSimulatorArm64",
                )
                assertTasksAreNotInTaskGraph(":shared:linkDebugFrameworkIosSimulatorArm64")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSign task does not copy dSYM to Xcode frameworks folder")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun testEmbedAnsSignDoesNotCopyDsym(
        gradleVersion: GradleVersion,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "EXPANDED_CODE_SIGN_IDENTITY" to "-",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )
            build(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertDirectoryInProjectExists("build/xcode-derived/sdk.framework")
                assertDirectoryInProjectDoesNotExist("build/xcode-derived/sdk.framework.DSYM")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSignAppleFrameworkForXcode fail")
    @GradleTest
    fun shouldFailWithExecutingEmbedAndSignAppleFrameworkForXcode(
        gradleVersion: GradleVersion
    ) {
        nativeProject("sharedAppleFramework", gradleVersion) {
            buildAndFail(":shared:embedAndSignAppleFrameworkForXcode") {
                assertOutputContains("Please run the embedAndSignAppleFrameworkForXcode task from Xcode")
                assertConfigurationCacheStored()
            }
        }
    }

    @DisplayName("embedAndSignAppleFrameworkForXcode fails for missing configured architecture")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldFailWhenXcodeRequestsArchitectureNotConfiguredInGradle(
        gradleVersion: GradleVersion,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosSimulatorArm64().binaries.framework()
                }
            }

            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "Debug",
                "PLATFORM_NAME" to "iphonesimulator",
                "ARCHS" to "arm64 x86_64",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            buildAndFail(
                ":embedAndSignAppleFrameworkForXcode",
                environmentVariables = environmentVariables,
            ) {
                assertTasksFailed(":validateArchitecturesForEmbedAndSignAppleFrameworkForXcode")
                assertHasDiagnostic(KotlinToolingDiagnostics.XcodeArchitectureNotConfiguredInGradle)
                assertOutputContains("ios_x64")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Registered tasks with Xcode environment for Debug IosArm64 configuration")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldCheckAllRegisteredTasksWithXcodeEnvironmentForDebugIosArm64(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "Debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "EXPANDED_CODE_SIGN_IDENTITY" to "-",
                "TARGET_BUILD_DIR" to testBuildDir.toString(),
                "FRAMEWORKS_FOLDER_PATH" to "testFrameworksDir",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )
            buildAndAssertAllTasks(
                registeredTasks = listOf(
                    "shared:assembleDebugAppleFrameworkForXcodeIosArm64",
                    "shared:embedAndSignAppleFrameworkForXcode",
                    "shared:assembleCustomDebugAppleFrameworkForXcodeIosArm64",
                    "shared:embedAndSignCustomAppleFrameworkForXcode",
                    "shared:assembleDebugAppleFrameworkForXcodeIosX64",
                    "shared:assembleReleaseAppleFrameworkForXcodeIosX64",
                    "shared:assembleReleaseAppleFrameworkForXcodeIosArm64",
                    "shared:assembleCustomDebugAppleFrameworkForXcodeIosX64",
                    "shared:assembleCustomReleaseAppleFrameworkForXcodeIosX64",
                    "shared:assembleCustomReleaseAppleFrameworkForXcodeIosArm64"
                ),
                environmentVariables = environmentVariables
            )
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSignAppleFrameworkForXcode was registered with ENABLE_USER_SCRIPT_SANDBOXING=YES")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldFailEmbedAndSignAppleFrameworkForXcodeWithUserScriptSandboxingEnabled(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = mapOf(
                "CONFIGURATION" to "Debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "EXPANDED_CODE_SIGN_IDENTITY" to "-",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "ENABLE_USER_SCRIPT_SANDBOXING" to "YES",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )
            buildAndFail(
                ":shared:embedAndSignAppleFrameworkForXcode",
                environmentVariables = EnvironmentalVariables(environmentVariables)
            ) {
                assertTasksFailed(":shared:checkSandboxAndWriteProtection")
                assertOutputContains("You have sandboxing for user scripts enabled.")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSignAppleFrameworkForXcode was registered with missing BUILT_PRODUCTS_DIR directory")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldFailEmbedAndSignAppleFrameworkForXcodeWithMissingBuildProductsDir(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = mapOf(
                "CONFIGURATION" to "Debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "EXPANDED_CODE_SIGN_IDENTITY" to "-",
                "TARGET_BUILD_DIR" to projectPath.absolutePathString(),
                "FRAMEWORKS_FOLDER_PATH" to "build/xcode-derived",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir(true).absolutePathString(),
            )
            buildAndFail(
                ":shared:embedAndSignAppleFrameworkForXcode",
                environmentVariables = EnvironmentalVariables(environmentVariables)
            ) {
                assertTasksFailed(":shared:checkSandboxAndWriteProtection")
                assertOutputContains("BUILT_PRODUCTS_DIR is not accessible, probably you have sandboxing for user scripts enabled.")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("embedAndSignAppleFrameworkForXcode was registered without required Xcode environments")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldCheckEmbedAndSignAppleFrameworkForXcodeDoesNotRequireXcodeEnv(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "Debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            buildAndAssertAllTasks(
                registeredTasks = listOf(
                    "shared:embedAndSignAppleFrameworkForXcode",
                    "shared:embedAndSignCustomAppleFrameworkForXcode",
                ),
                notRegisteredTasks = listOf(
                    "shared:assembleReleaseAppleFrameworkForXcodeIosX64",
                    "shared:assembleDebugAppleFrameworkForXcodeIosX64",
                    "shared:assembleReleaseAppleFrameworkForXcodeIosArm64",
                    "shared:assembleDebugAppleFrameworkForXcodeIosArm64",
                    "shared:assembleCustomDebugAppleFrameworkForXcodeIosX64",
                    "shared:assembleCustomReleaseAppleFrameworkForXcodeIosX64",
                    "shared:assembleCustomDebugAppleFrameworkForXcodeIosArm64",
                    "shared:assembleCustomReleaseAppleFrameworkForXcodeIosArm64",
                ),
                environmentVariables = environmentVariables,
            )
            buildAndFail(
                ":shared:embedAndSignCustomAppleFrameworkForXcode",
                environmentVariables = environmentVariables
            ) {
                assertTasksFailed(":shared:embedAndSignCustomAppleFrameworkForXcode")
                assertOutputContains("Please run the embedAndSignCustomAppleFrameworkForXcode task from Xcode")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Static framework for Arm64 is built but is not embedded")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldCheckThatStaticFrameworkForArm64IsBuildAndNotEmbedded(
        gradleVersion: GradleVersion,
    ) {

        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
            buildOptions = defaultBuildOptions
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to projectPath.resolve("shared/build/builtProductsDir").toString(),
            )

            subProject("shared").buildGradleKts.modify {
                it.replace(
                    "baseName = \"sdk\"",
                    "baseName = \"sdk\"\nisStatic = true"
                )
            }

            build("embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleDebugAppleFrameworkForXcodeIosArm64")
                assertTasksSkipped(":shared:embedAndSignAppleFrameworkForXcode")
                assertDirectoryInProjectExists("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework")
                assertFileInProjectNotExists("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework.dSYM")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Configuration errors reported to Xcode when embedAndSign task requested")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldReportConfErrorsToXcodeWhenRequestedByEmbedAndSign(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            subProject("shared").buildGradleKts.appendText(
                """
                kotlin {
                    sourceSets["commonMain"].dependencies {
                        implementation("com.example.unknown:dependency:0.0.1")
                    }       
                }
                """.trimIndent()
            )

            buildAndFail(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertOutputContains("error: Could not find com.example.unknown:dependency:0.0.1.")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Compilation errors reported to Xcode when embedAndSign task requested")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldReportCompilationErrorsToXcodeWhenRequestedByEmbedAndSign(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            projectPath.resolve("shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt")
                .appendText("this can't be compiled")

            buildAndFail(":shared:embedAndSignAppleFrameworkForXcode", environmentVariables = environmentVariables) {
                assertOutputContains("/sharedAppleFramework/shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt:7:2: error: Syntax error: Expecting a top level declaration")
                assertOutputContains(xcodeCompilationFailureSummaryRegex)
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Compilation errors printed with Gradle-style when any other task requested")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldPrintCompilationErrorsWithGradleStyle(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
            // otherwise, errors are printed by Gradle itself since Gradle 9.3
            buildOptions = defaultBuildOptions.copy(warningMode = WarningMode.Summary),
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            projectPath.resolve("shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt")
                .appendText("this can't be compiled")

            buildAndFail(":shared:assembleDebugAppleFrameworkForXcodeIosArm64", environmentVariables = environmentVariables) {
                assertOutputContains("e: file:///")
                assertOutputDoesNotContain(xcodeCompilationFailureSummaryRegex)
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Compilation errors printed with Xcode-style with explicit option")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldPrintCompilationErrorsWithXcodeStyle(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            projectPath.resolve("shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt")
                .appendText("this can't be compiled")

            buildAndFail(
                ":shared:assembleDebugAppleFrameworkForXcodeIosArm64",
                "-Pkotlin.native.useXcodeMessageStyle=true",
                environmentVariables = environmentVariables
            ) {
                assertOutputContains("/sharedAppleFramework/shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt:7:2: error: Syntax error: Expecting a top level declaration")
                assertOutputContains(xcodeCompilationFailureSummaryRegex)
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @DisplayName("Compilation errors reported to Xcode when embedAndSign task requested and compiler runs in a separate process")
    @OptIn(EnvironmentalVariablesOverride::class)
    @GradleTest
    fun shouldReportErrorsToXcodeWhenEmbedAndSignRequestedAndDisableCompilerDaemon(
        gradleVersion: GradleVersion,
    ) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion,
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to iosBuildProductsDir().absolutePathString(),
            )

            projectPath.resolve("shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt")
                .appendText("this can't be compiled")

            buildAndFail(
                ":shared:embedAndSignAppleFrameworkForXcode",
                "-Pkotlin.native.disableCompilerDaemon=true",
                "-Pkotlin.native.runViaBuildToolsApi=false", // the Build Tools API doesn't support running K/N in a separate process
                environmentVariables = environmentVariables
            ) {
                assertOutputContains("/sharedAppleFramework/shared/src/commonMain/kotlin/com/github/jetbrains/myapplication/Greeting.kt:7:2: error: Syntax error: Expecting a top level declaration")
            }
        }
    }

    @TestMetadata("sharedAppleFramework")
    @OptIn(EnvironmentalVariablesOverride::class)
    @DisplayName("Framework contains Kdoc documentation")
    @GradleTest
    fun shouldGenerateKdoc(gradleVersion: GradleVersion) {
        nativeProject(
            "sharedAppleFramework",
            gradleVersion
        ) {
            val environmentVariables = EnvironmentalVariables(
                "CONFIGURATION" to "debug",
                "PLATFORM_NAME" to "iphoneos",
                "ARCHS" to "arm64",
                "TARGET_BUILD_DIR" to "no use",
                "FRAMEWORKS_FOLDER_PATH" to "no use",
                "BUILT_PRODUCTS_DIR" to projectPath.resolve("shared/build/builtProductsDir").toString(),
            )

            val getDeviceInfo = projectPath
                .resolve("kdocs/getDeviceInfo")
                .readText()

            val isFeatureSupported = projectPath
                .resolve("kdocs/isFeatureSupported")
                .readText()

            build(":shared:assembleDebugAppleFrameworkForXcodeIosArm64", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleDebugAppleFrameworkForXcodeIosArm64")

                val headerText = projectPath
                    .resolve("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework/Headers/sdk.h")
                    .readText()

                assert(headerText.contains(getDeviceInfo)) {
                    "Expected Kdoc for getDeviceInfo function not found in sdk.ht"
                }

                assert(headerText.contains(isFeatureSupported)) {
                    "Expected Kdoc for isFeatureSupported function not found in sdk.h"
                }
            }

            subProject("shared").buildGradleKts.replaceText(
                "baseName = \"sdk\"",
                """
                    baseName = "sdk"
                    exportKdoc.set(false)
                """.trimIndent()
            )

            build(":shared:assembleDebugAppleFrameworkForXcodeIosArm64", environmentVariables = environmentVariables) {
                assertTasksExecuted(":shared:assembleDebugAppleFrameworkForXcodeIosArm64")

                val headerText = projectPath
                    .resolve("shared/build/xcode-frameworks/debug/iphoneos/sdk.framework/Headers/sdk.h")
                    .readText()

                assert(headerText.contains(getDeviceInfo).not()) {
                    "Expected no Kdoc for getDeviceInfo function in sdk.ht"
                }

                assert(headerText.contains(isFeatureSupported).not()) {
                    "Expected no Kdoc for isFeatureSupported function in sdk.h"
                }
            }
        }
    }

    // Should always be green because the CI Xcode version must be supported
    @TestMetadata("sharedAppleFramework")
    @DisplayName("Xcode version too high diagnostic isn't emitted")
    @GradleTest
    fun testXcodeVersionTooHighDiagnosticNotEmitted(gradleVersion: GradleVersion) {
        nativeProject("sharedAppleFramework", gradleVersion) {
            build(":shared:linkReleaseFrameworkIosSimulatorArm64") {
                assertNoDiagnostic(KotlinToolingDiagnostics.XcodeVersionTooHighWarning)
            }
        }
    }
}

private val GradleProject.darwinBuildProductsDir: Path
    get() = projectPath.resolve("DerivedSources").apply {
        if (notExists()) {
            createDirectory()
        }
    }

private fun GradleProject.iosBuildProductsDir(writeProtected: Boolean = false): Path = darwinBuildProductsDir.apply {
    if (writeProtected) {
        setPosixFilePermissions(setOf(PosixFilePermission.OWNER_READ))
    }
}
