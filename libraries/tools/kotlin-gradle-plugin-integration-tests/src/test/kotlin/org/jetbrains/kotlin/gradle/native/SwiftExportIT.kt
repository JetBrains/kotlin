/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.api.logging.configuration.WarningMode
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.apple.SYNTHETIC_IMPORT_TARGET_MAGIC_NAME
import org.jetbrains.kotlin.gradle.apple.createLocalSwiftPackage
import org.jetbrains.kotlin.gradle.apple.describeSwiftPackage
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.include
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl
import org.jetbrains.kotlin.gradle.util.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInSwiftExport
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OsCondition(supportedOn = [OS.MAC], enabledOnCI = [OS.MAC])
@DisplayName("Tests for Swift Export")
@SwiftExportGradlePluginTests
@MustRunOnChangesInGradle
class SwiftExportIT : KGPBaseTest() {

    // Raw USR expectations are hardcoded with demangled form for readability.
    // See docs/swift-export/testing-usr-stability.md.

    private companion object {
        private const val DEFAULT_IOS_DEPLOYMENT_TARGET = "18.0"
    }

    @DisplayName("embedSwiftExportForXcode fails for missing configured architecture")
    @GradleTest
    fun shouldFailSwiftExportWhenXcodeRequestsArchitectureNotConfiguredInGradle(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                }
            }
            buildAndFail(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(
                    testBuildDir,
                    archs = listOf("arm64", "x86_64"),
                    platform = "iphonesimulator",
                )
            ) {
                assertTasksFailed(":validateArchitecturesForEmbedSwiftExportForXcode")
                assertHasDiagnostic(KotlinToolingDiagnostics.XcodeArchitectureNotConfiguredInGradle, withSubstring = "ios_x64")
            }
        }
    }

    @DisplayName("embedSwiftExport executes normally")
    @GradleTest
    fun testSwiftExportExecutionWithSwiftExportEnabled(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                    sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
                }
            }

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":iosArm64SwiftExport")
                assertTasksExecuted(":iosArm64MainKlibrary")
                assertTasksExecuted(":compileKotlinIosArm64")
                assertTasksExecuted(":compileSwiftExportMainKotlinIosArm64")
                assertTasksExecuted(":linkSwiftExportBinaryDebugStaticIosArm64")
                assertTasksExecuted(":iosArm64DebugGenerateSPMPackage")
                assertTasksExecuted(":iosArm64DebugBuildSPMPackage")
                assertTasksExecuted(":mergeIosDebugSwiftExportLibraries")
                assertTasksExecuted(":copyDebugSPMIntermediates")
                assertTasksExecuted(":embedSwiftExportForXcode")

                assertDirectoryInProjectExists("build/MergedLibraries/ios/Debug")
                assertDirectoryInProjectExists("build/SPMBuild/iosArm64/Debug")
                assertDirectoryInProjectExists("build/SPMDerivedData/iosArm64/Debug")
                assertDirectoryInProjectExists("build/SPMPackage/iosArm64/Debug")
                assertDirectoryInProjectExists("build/SwiftExport/iosArm64/output")

                val buildProductsDir = this@project.gradleRunner.environment?.get("BUILT_PRODUCTS_DIR")?.let { File(it) }
                assertNotNull(buildProductsDir)

                val exportedKotlinPackagesSwiftModule = buildProductsDir.resolve("ExportedKotlinPackages.swiftmodule")
                val kotlinRuntime = buildProductsDir.resolve("KotlinRuntime")
                val libShared = buildProductsDir.resolve("libShared.a")
                val sharedSwiftModule = buildProductsDir.resolve("Shared.swiftmodule")
                val sharedBridgeShared = buildProductsDir.resolve("SharedBridge_Shared")

                assertDirectoriesExist(
                    exportedKotlinPackagesSwiftModule.toPath(),
                    kotlinRuntime.toPath(),
                    sharedSwiftModule.toPath(),
                    sharedBridgeShared.toPath()
                )

                assertFileExists(libShared.toPath())

                // KT-80632: without a SwiftPM import, the package has no cinterop package dependency to reexport.
                val generatedPackage = describeSwiftPackage(projectPath.resolve("build/SPMPackage/iosArm64/Debug"))
                assertEquals(emptyList(), generatedPackage.dependencies)
            }

            // The run is per target, so a Release build reuses it and only links and packages again.
            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir, customVariables = mapOf("CONFIGURATION" to "Release"))
            ) {
                assertTasksUpToDate(":iosArm64SwiftExport", ":compileSwiftExportMainKotlinIosArm64")
                assertTasksExecuted(
                    ":linkSwiftExportBinaryReleaseStaticIosArm64",
                    ":iosArm64ReleaseGenerateSPMPackage",
                    ":iosArm64ReleaseBuildSPMPackage",
                    ":copyReleaseSPMIntermediates",
                )

                // KT-92174: without SwiftPM dependencies, SwiftPM import tasks don't run again
                assertTasksAreNotInTaskGraph(":validateLocalSwiftPMDependencies")
                assertTasksUpToDate(
                    ":computeLocalPackageDependencyInputFiles",
                    ":serializeSwiftPMDependenciesMetadataForLockFiles",
                    ":fingerprintSyntheticPackage",
                    ":fingerprintXcodebuildIphoneos",
                    ":convertSyntheticImportProjectIntoDefFileIphoneos",
                )
            }
        }
    }

    @MustRunOnChangesInSwiftExport
    @DisplayName("check Swift Export incremental build")
    @GradleTest
    fun testSwiftExportIncrementalBuild(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                }
            }

            val source = projectPath.resolve("src/commonMain/kotlin").createDirectories().resolve("Foo.kt")

            source.writeText(
                """
                    package com.github.jetbrains.swiftexport
                    
                    fun functionToRemove(): Int = 4444
                """.trimIndent()
            )

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":copyDebugSPMIntermediates")
            }

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksUpToDate(":copyDebugSPMIntermediates")
            }

            source.appendText(
                """

                    fun barbarbar(): Int = 145
                """.trimIndent()
            )

            source.replaceText("fun functionToRemove(): Int = 4444", "")

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":copyDebugSPMIntermediates")
            }

            val builtProductsDir = projectPath.resolve("build/builtProductsDir")

            // The bridge of the added function is linked, the bridge of the removed one is gone.
            val bridgePrefix = "_com_github_jetbrains_swiftexport_"
            assertEquals(
                setOf("${bridgePrefix}barbarbar"),
                nmSymbols("libShared.a", builtProductsDir.toFile()).filter { it.startsWith(bridgePrefix) }.toSet(),
            )

            // Verify Swift module API surface using symbolgraph-extract
            assertSwiftModuleSymbols(
                workingDir = projectPath.toFile(),
                moduleName = "Shared",
                target = "arm64-apple-ios$DEFAULT_IOS_DEPLOYMENT_TARGET",
                sdk = "iphoneos",
                searchPaths = listOf(builtProductsDir.toFile()),
                expectedSymbols = setOf(
                    SwiftSymbol(
                        demangledId = "static (extension in Shared):ExportedKotlinPackages.com.github.jetbrains.swiftexport.barbarbar() -> Swift.Int32",
                        pathComponents = listOf("barbarbar()")
                    )
                )
            )
        }
    }

    @OptIn(ExperimentalSwiftExportDsl::class)
    @DisplayName("KT-76099: renaming the exported module removes the old module from the products directory")
    @GradleTest
    fun testRenamedModuleIsRemovedFromBuiltProductsDirectory(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                    sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
                }
                export.swift {
                    moduleName.set(project.providers.gradleProperty("swiftModuleName"))
                    xcodeIntegration()
                }
            }

            val builtProductsDir = projectPath.resolve("build/builtProductsDir").toFile()
            fun buildWithModuleName(moduleName: String) = build(
                ":embedSwiftExportForXcode",
                "-PswiftModuleName=$moduleName",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir),
            )
            // The library, the module and the bridge headers, under any of the module's names
            fun moduleProducts() = builtProductsDir.list().orEmpty().filter { it.contains("shared", ignoreCase = true) }
                .toSet()

            buildWithModuleName("Shared")
            buildWithModuleName("SharedRenamed")
            // Otherwise `import Shared` still compiles, and the app links the old library
            assertEquals(
                setOf("libSharedRenamed.a", "SharedRenamed.swiftmodule", "SharedBridge_SharedRenamed"),
                moduleProducts(),
            )

            // APFS ignores the case, so files copied over the old ones would keep their old names
            buildWithModuleName("SHAREDRENAMED")
            assertEquals(
                setOf("libSHAREDRENAMED.a", "SHAREDRENAMED.swiftmodule", "SharedBridge_SHAREDRENAMED"),
                moduleProducts(),
            )

            // No object files of the earlier module names in the library
            val archivedObjects = runProcess(listOf("ar", "-t", "libSHAREDRENAMED.a"), builtProductsDir)
                .output.lines().toSet()
            val oldModuleObjects = setOf(
                "Shared.o", "SharedBridge_Shared.o", "SharedRenamed.o", "SharedBridge_SharedRenamed.o",
            )
            assertEquals(emptySet(), oldModuleObjects intersect archivedObjects)
            assertTrue("SHAREDRENAMED.o" in archivedObjects, "The module isn't in the library: $archivedObjects")
        }
    }

    @TestMetadata("emptyxcode")
    @DisplayName("KT-89354: what xcodebuild writes into its products directory keeps the Swift Export pipeline up-to-date")
    @GradleTest
    fun testXcodebuildKeepsSwiftExportUpToDate(
        gradleVersion: GradleVersion,
    ) {
        project("emptyxcode", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosSimulatorArm64()
                    sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
                }
            }

            val xcodeproj = projectPath.resolve("iosApp/iosApp.xcodeproj")
            val pbxproj = xcodeproj.resolve("project.pbxproj")
            pbxproj.writeText(pbxproj.readText().replace(":embedAndSignAppleFrameworkForXcode", ":embedSwiftExportForXcode"))

            val derivedDataPath = projectPath.resolve("iosApp/iosApp.derivedData")
            fun xcodebuild() = buildXcodeProject(
                xcodeproj = xcodeproj,
                buildSettingOverrides = mapOf("ARCHS" to "arm64"),
                derivedDataPath = derivedDataPath,
            ).gradleTaskOutcomes()

            val swiftExportPipeline = listOf(
                ":iosSimulatorArm64SwiftExport",
                ":compileSwiftExportMainKotlinIosSimulatorArm64",
                ":linkSwiftExportBinaryDebugStaticIosSimulatorArm64",
                ":iosSimulatorArm64DebugGenerateSPMPackage",
                ":iosSimulatorArm64DebugBuildSPMPackage",
                ":mergeIosSimulatorDebugSwiftExportLibraries",
                ":copyDebugSPMIntermediates",
            )

            val firstRun = xcodebuild()
            assertTrue(swiftExportPipeline.all { it in firstRun }, "The Swift Export pipeline didn't run: $firstRun")
            assertEquals(swiftExportPipeline.associateWith { null }, swiftExportPipeline.associateWith { firstRun[it] })

            // The first build also linked the app into the products directory that Gradle copies into
            val secondRun = xcodebuild()
            assertEquals(
                swiftExportPipeline.associateWith { "UP-TO-DATE" },
                swiftExportPipeline.associateWith { secondRun[it] },
            )
        }
    }

    @DisplayName("Swift Export with multiple source sets")
    @GradleTest
    fun testMultipleSourceSetsWithSwiftExportEnabled(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()

                    sourceSets.commonMain.get().compileSource(
                        """
                            fun bar() {}
                            fun foo() {}
                            fun foobar() {}
                        """.trimIndent()
                    )

                    sourceSets.iosMain.get().compileSource(
                        """
                            fun iosBar() {}
                            fun iosFoo() {}
                        """.trimIndent()
                    )
                }
            }
            build(
                ":iosArm64SwiftExport",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":iosArm64SwiftExport")
                assertDirectoryInProjectExists("build/SwiftExport/iosArm64/output")
            }

            val swiftFunctions = projectPath
                .resolve("build/SwiftExport/iosArm64/output/files/Shared/Shared.swift")
                .swiftFunctionNames()

            // bar, foo and foobar come from commonMain, iosBar and iosFoo from iosMain.
            assertEquals(setOf("bar", "foo", "foobar", "iosBar", "iosFoo"), swiftFunctions)
        }
    }

    @DisplayName("check Swift Export contains symbols for different API surfaces")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    fun testSwiftExportMultipleAPISurfaces(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosSimulatorArm64()
                    // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                    iosX64()
                    iosArm64()

                    sourceSets.iosArm64Main.get().compileSource("fun iosArm64Bar() {}")
                    sourceSets.iosSimulatorArm64Main.get().compileSource("fun iosSimulatorArm64Bar() {}")
                    sourceSets.iosX64Main.get().compileSource("fun iosX64Bar() {}")
                }
            }
            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir, listOf("arm64", "x86_64"), "iphonesimulator"),
            ) {
                assertTasksExecuted(":copyDebugSPMIntermediates")
            }

            val builtProductsDir = projectPath.resolve("build/builtProductsDir").toFile()

            val libraryArchs = runProcess(listOf("lipo", "-archs", "libShared.a"), builtProductsDir)
            assert(libraryArchs.isSuccessful) { "lipo -archs failed:\n${libraryArchs.output}" }
            assertEquals(setOf("arm64", "x86_64"), libraryArchs.output.trim().split(" ").toSet())

            //get x64 slice
            runProcess(
                listOf("lipo", "-thin", "x86_64", "libShared.a", "-output", "libShared_x86.a"),
                builtProductsDir
            )

            //get arm64 slice
            runProcess(
                listOf("lipo", "-thin", "arm64", "libShared.a", "-output", "libShared_arm.a"),
                builtProductsDir
            )

            // Each slice links the bridge of its own target's function, and not the other one's.
            assertEquals(
                setOf("___root___iosX64Bar"),
                nmSymbols("libShared_x86.a", builtProductsDir).filter { it.endsWith("Bar") }.toSet(),
            )
            assertEquals(
                setOf("___root___iosSimulatorArm64Bar"),
                nmSymbols("libShared_arm.a", builtProductsDir).filter { it.endsWith("Bar") }.toSet(),
            )

            val sdkVersion = runProcess(
                listOf("xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"),
                projectPath.toFile()
            )

            assert(sdkVersion.isSuccessful)

            val consumer = projectPath.resolve("Consumer.swift").also {
                it.writeText(swiftConsumerSource)
            }.toFile()

            // Check arm64 compilation
            val arm64Compilation = swiftCompile(
                projectPath.toFile(),
                builtProductsDir,
                consumer,
                "arm64-apple-ios${sdkVersion.output.trim()}-simulator"
            )

            // Check x86_64 compilation
            val x64Compilation = swiftCompile(
                projectPath.toFile(),
                builtProductsDir,
                consumer,
                "x86_64-apple-ios${sdkVersion.output.trim()}-simulator"
            )

            assert(arm64Compilation.isSuccessful)
            assert(x64Compilation.isSuccessful)

            // Verify Swift module API surface for arm64 (iosSimulatorArm64)
            assertSwiftModuleSymbols(
                workingDir = projectPath.toFile(),
                moduleName = "Shared",
                target = "arm64-apple-ios${sdkVersion.output.trim()}-simulator",
                sdk = "iphonesimulator",
                searchPaths = listOf(builtProductsDir),
                expectedSymbols = setOf(
                    SwiftSymbol(
                        demangledId = "Shared.iosSimulatorArm64Bar() -> ()",
                        pathComponents = listOf("iosSimulatorArm64Bar()")
                    )
                )
            )

            // Verify Swift module API surface for x86_64 (iosX64)
            assertSwiftModuleSymbols(
                workingDir = projectPath.toFile(),
                moduleName = "Shared",
                target = "x86_64-apple-ios${sdkVersion.output.trim()}-simulator",
                sdk = "iphonesimulator",
                searchPaths = listOf(builtProductsDir),
                expectedSymbols = setOf(
                    SwiftSymbol(
                        demangledId = "Shared.iosX64Bar() -> ()",
                        pathComponents = listOf("iosX64Bar()")
                    )
                )
            )
        }
    }

    @DisplayName("Test exporting transitive dependencies")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    fun testExportingTransitiveDependencies(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()

                    sourceSets.commonMain {
                        compileSource(
                            """
                            import org.foo.One
                            fun foo(): One = One()
                            """.trimIndent()
                        )

                        dependencies {
                            implementation(project(":dep-one"))
                            implementation(project(":dep-two"))
                        }
                    }
                }
            }

            val subprojectOne = project("empty", gradleVersion) {
                buildScriptInjection {
                    project.applyMultiplatform {
                        iosArm64()
                        sourceSets.commonMain.get().compileSource(
                            """
                            package org.foo
                            class One
                            """.trimIndent()
                        )
                    }
                }
            }

            val subprojectTwo = project("empty", gradleVersion) {
                buildScriptInjection {
                    project.applyMultiplatform {
                        iosArm64()
                        sourceSets.commonMain.get().compileSource(
                            """
                            package org.bar
                            class Two
                            """.trimIndent()
                        )
                    }
                }
            }

            include(subprojectOne, "dep-one")
            include(subprojectTwo, "dep-two")

            // dep-two is intentionally not part of the exported API surface.
            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":dep-one:compileKotlinIosArm64")
                assertTasksExecuted(":dep-two:compileKotlinIosArm64")
                assertTasksExecuted(":compileKotlinIosArm64")

                val sharedPath = projectPath.resolve("build/SwiftExport/iosArm64/output/files/Shared")
                val depOnePath = projectPath.resolve("build/SwiftExport/iosArm64/output/files/SharedDepOne")
                val depTwoPath = projectPath.resolve("build/SwiftExport/iosArm64/output/files/SharedDepTwo")

                assertDirectoryExists(sharedPath)
                assertDirectoryExists(depOnePath)
                assertDirectoryDoesNotExist(depTwoPath)

                val modulesFile = projectPath.resolve("build/SwiftExport/iosArm64/output/modules.json")
                assertFileExists(modulesFile)

                val modules = parseJsonToMap(modulesFile).getNestedList("modules")
                assertNotNull(modules)

                val actualModules = modules.map { it["name"]?.jsonPrimitive?.content ?: "" }.toSet()

                assertEquals(
                    setOf("Shared", "SharedDepOne", "ExportedKotlinPackages", "KotlinRuntimeSupport"),
                    actualModules
                )

                // The paths are relative to the directory of the modules file, so the output can be moved.
                val sharedFiles = modules.single { it["name"]?.jsonPrimitive?.content == "Shared" }.getValue("files").jsonObject
                assertEquals(
                    listOf("files/Shared/Shared.swift", "files/Shared/Shared.kt", "files/Shared/Shared.h"),
                    listOf("swiftApi", "kotlinBridges", "cHeaderBridges").map { sharedFiles.getValue(it).jsonPrimitive.content },
                )
            }

            val builtProductsDir = projectPath.resolve("build/builtProductsDir").toFile()
            // Verify Swift module API surface for all exported modules
            // - Shared: exports foo() which returns One from SharedDepOne
            // - SharedDepOne: exports the One class
            // - ExportedKotlinPackages: contains package-namespaced declarations (empty in this test)
            // - KotlinRuntimeSupport: exposes Swift-side runtime helpers
            assertAllSwiftModuleSymbols(
                workingDir = projectPath.toFile(),
                builtProductsDir = builtProductsDir,
                target = "arm64-apple-ios$DEFAULT_IOS_DEPLOYMENT_TARGET",
                sdk = "iphoneos",
                expectedSymbolsByModule = mapOf(
                    "Shared" to setOf(
                        SwiftSymbol(
                            demangledId = "Shared.foo() -> (extension in SharedDepOne):ExportedKotlinPackages.org.foo.One",
                            pathComponents = listOf("foo()")
                        )
                    ),
                    "SharedDepOne" to setOf(
                        SwiftSymbol(
                            demangledId = "(extension in SharedDepOne):ExportedKotlinPackages.org.foo.One",
                            pathComponents = listOf("org.foo.One")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in SharedDepOne):ExportedKotlinPackages.org.foo.One.init() -> (extension in SharedDepOne):ExportedKotlinPackages.org.foo.One",
                            pathComponents = listOf("org.foo.One.init()")
                        )
                    ),
                    "ExportedKotlinPackages" to setOf(
                        SwiftSymbol(
                            demangledId = "ExportedKotlinPackages.org",
                            pathComponents = listOf("org")
                        ),
                        SwiftSymbol(
                            demangledId = "ExportedKotlinPackages.org.foo",
                            pathComponents = listOf("org.foo")
                        )
                    ),
                    // KotlinError, SealedType and the collection support types with their declared members.
                    "KotlinRuntimeSupport" to setOf(
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.KotlinError",
                            pathComponents = listOf("KotlinError")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.KotlinError.init(wrapped: __C.KotlinBase) -> KotlinRuntimeSupport.KotlinError",
                            pathComponents = listOf("KotlinError.init(wrapped:)")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.KotlinError.wrapped : __C.KotlinBase",
                            pathComponents = listOf("KotlinError.wrapped")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.KotlinError.description : Swift.String",
                            pathComponents = listOf("KotlinError.description")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.SealedType",
                            pathComponents = listOf("SealedType")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.SealedType.T",
                            pathComponents = listOf("SealedType", "T")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.SealedType.value : A.T",
                            pathComponents = listOf("SealedType", "value")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.CollectionIterator",
                            pathComponents = listOf("CollectionIterator")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.CollectionIterator.hasNext() -> Swift.Bool",
                            pathComponents = listOf("CollectionIterator", "hasNext()")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.CollectionIterator.next() -> A.Element?",
                            pathComponents = listOf("CollectionIterator", "next()")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.CollectionIteratorImpl",
                            pathComponents = listOf("CollectionIteratorImpl")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.CollectionIteratorImpl.hasNext() -> Swift.Bool",
                            pathComponents = listOf("CollectionIteratorImpl", "hasNext()")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.Collection",
                            pathComponents = listOf("Collection")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.List",
                            pathComponents = listOf("List")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.List.size : Swift.Int32",
                            pathComponents = listOf("List", "size")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.List.startIndex : Swift.Int32",
                            pathComponents = listOf("List", "startIndex")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.List.endIndex : Swift.Int32",
                            pathComponents = listOf("List", "endIndex")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.List.subscript(Swift.Int32) -> A.Element",
                            pathComponents = listOf("List", "subscript(_:)")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.MutableList",
                            pathComponents = listOf("MutableList")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.MutableList.subscript(Swift.Int32) -> A.Element",
                            pathComponents = listOf("MutableList", "subscript(_:)")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.TypedCollection",
                            pathComponents = listOf("TypedCollection")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.TypedCollection.makeIterator() -> KotlinRuntimeSupport.CollectionIteratorImpl<A.Element>",
                            pathComponents = listOf("TypedCollection", "makeIterator()")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.TypedList",
                            pathComponents = listOf("TypedList")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.TypedList.Iterator",
                            pathComponents = listOf("TypedList", "Iterator")
                        ),
                        SwiftSymbol(
                            demangledId = "(extension in KotlinRuntimeSupport):KotlinRuntimeSupport.TypedList.size : Swift.Int32",
                            pathComponents = listOf("TypedList", "size")
                        ),
                        SwiftSymbol(
                            demangledId = "KotlinRuntimeSupport.TypedMutableList",
                            pathComponents = listOf("TypedMutableList")
                        )
                    )
                )
            )
        }
    }

    @DisplayName("Test dependency resolution with misconfigured repository")
    @GradleTest
    fun testDependencyResolutionWithMisconfiguredRepository(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        // Publish dependency
        val multiplatformLibrary = publishMultiplatformLibrary(gradleVersion) {
            iosArm64()
            sourceSets.commonMain.get().compileSource(
                """
                            package org.foo
                            class One
                            """.trimIndent()
            )
        }

        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()

                    sourceSets.commonMain {
                        compileSource(
                            """
                            import org.foo.One
                            fun foo(): One = One()
                            """.trimIndent()
                        )
                        dependencies {
                            implementation(multiplatformLibrary.rootCoordinate)
                        }
                    }
                }
            }

            buildAndFail(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertOutputContains("Could not find ${multiplatformLibrary.rootCoordinate}")
            }
        }
    }

    @DisplayName("Test build with new iOS apis which are not available in the minimum deployment target")
    @GradleTest
    fun testNewApiAvailability(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                    // UIContentUnavailableConfiguration is available only starting iOS sdk 17
                    sourceSets.iosMain.get().compileSource(
                        """
                            import platform.UIKit.UIContentUnavailableConfiguration
                            fun demo(): UIContentUnavailableConfiguration = UIContentUnavailableConfiguration.emptyConfiguration()
                        """.trimIndent()
                    )
                }
            }

            // Build with iOS sdk 14, it should fail: Swift Export does not support deployment targets below
            // DEFAULT_IOS_DEPLOYMENT_TARGET, so it never gets as far as compiling the exported API
            buildAndFail(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir, iphoneOsDeploymentTarget = "14.0")
            ) {
                assertTasksFailed(":validateDeploymentTargetForEmbedSwiftExportForXcode")
                assertHasDiagnostic(KotlinToolingDiagnostics.SwiftExportMinimumDeployTargetError)
            }

            // Build with the minimum supported deployment target, it should succeed
            build(
                ":embedSwiftExportForXcode",
                environmentVariables = swiftExportEmbedAndSignEnvVariables(testBuildDir)
            ) {
                assertTasksExecuted(":iosArm64DebugBuildSPMPackage")
            }

            // Verify Swift module API surface using symbolgraph-extract
            val builtProductsDir = projectPath.resolve("build/builtProductsDir")
            assertSwiftModuleSymbols(
                workingDir = projectPath.toFile(),
                moduleName = "Shared",
                target = "arm64-apple-ios$DEFAULT_IOS_DEPLOYMENT_TARGET",
                sdk = "iphoneos",
                searchPaths = listOf(builtProductsDir.toFile()),
                expectedSymbols = setOf(
                    SwiftSymbol(
                        demangledId = "Shared.demo() -> UIKit.UIContentUnavailableConfiguration",
                        pathComponents = listOf("demo()")
                    )
                )
            )
        }
    }

    @TestMetadata("emptyxcode")
    @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalSwiftExportDsl::class)
    @DisplayName("KT-86015: swiftPMDependencies cinterop klib is visible to Swift Export binary link task")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    @Suppress("DEPRECATION") // Tests the deprecated legacy Swift Export DSL on purpose.
    fun testMainCinteropKlibIsLinkedInSwiftExportBinary(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        // Use emptyxcode so that swiftPMDependencies can resolve the local Swift package
        // via xcodebuild (the same project template used by SwiftPMImport tests).
        project("emptyxcode", gradleVersion) {
            val localSwiftPackageRelativePath = "../localSwiftPackage"
            val localPackageDir = projectPath.resolve(localSwiftPackageRelativePath)
            val targetName = "LocalSwiftPackage"
            createLocalSwiftPackage(localPackageDir, packageName = targetName)

            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()

                    sourceSets.appleMain.get().compileSource(
                        """
                            @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                            package producer
                            fun localGreeting(): String {
                                return swiftPMImport.shared.LocalHelper.greeting()
                            }
                        """.trimIndent()
                    )

                    with(swiftExport) {
                        configure {
                            freeCompilerArgs.add("-Xpartial-linkage-loglevel=error")
                        }
                    }

                    with(swiftImport) {
                        localSwiftPackage(
                            directory = project.layout.projectDirectory.dir(localSwiftPackageRelativePath),
                            products = listOf(targetName),
                        )
                    }
                }
            }

            val iosAppXcodeProj = projectPath.resolve("iosApp/iosApp.xcodeproj")
            val envVars = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf(
                    "XCODEPROJ_PATH" to "iosApp/iosApp.xcodeproj",
                    "PROJECT_FILE_PATH" to iosAppXcodeProj.absolutePathString(),
                )
            )

            build(
                ":integrateLinkagePackage",
                environmentVariables = envVars
            )

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = envVars
            ) {
                // The swiftPMImport cinterop task must have run.
                assertTasksExecuted(":cinteropSwiftPMImportIosArm64")
                // The Swift Export compilation and binary link must succeed end-to-end.
                assertTasksExecuted(":compileSwiftExportMainKotlinIosArm64")
                assertTasksExecuted(":linkSwiftExportBinaryDebugStaticIosArm64")
                assertTasksExecuted(":copyDebugSPMIntermediates")
            }
        }
    }

    @TestMetadata("emptyxcode")
    @OptIn(ExperimentalKotlinGradlePluginApi::class, EnvironmentalVariablesOverride::class)
    @DisplayName("KT-84852: embedSwiftExportForXcode fails when linkage package is not integrated")
    @GradleTest
    fun testEmbedSwiftExportForXcodeFailsWhenLinkagePackageNotIntegrated(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("emptyxcode", gradleVersion) {
            val localSwiftPackageRelativePath = "../localSwiftPackage"
            val localPackageDir = projectPath.resolve(localSwiftPackageRelativePath)
            val targetName = "LocalSwiftPackage"
            createLocalSwiftPackage(localPackageDir, packageName = targetName)

            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()

                    with(swiftImport) {
                        localSwiftPackage(
                            directory = project.layout.projectDirectory.dir(localSwiftPackageRelativePath),
                            products = listOf(targetName),
                        )
                    }
                }
            }

            val iosAppXcodeProj = projectPath.resolve("iosApp/iosApp.xcodeproj")
            val envVars = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf(
                    "XCODEPROJ_PATH" to "iosApp/iosApp.xcodeproj",
                    "PROJECT_FILE_PATH" to iosAppXcodeProj.absolutePathString(),
                )
            )

            buildAndFail(
                ":embedSwiftExportForXcode",
                environmentVariables = envVars,
            ) {
                assertHasDiagnostic(KotlinToolingDiagnostics.SwiftPMLinkagePackageNotIntegratedInXcodeProject)
            }

            build(
                ":integrateLinkagePackage",
                environmentVariables = envVars
            )

            build(
                ":embedSwiftExportForXcode",
                environmentVariables = envVars,
            ) {
                assertNoDiagnostic(KotlinToolingDiagnostics.SwiftPMLinkagePackageNotIntegratedInXcodeProject)
            }
        }
    }

    @TestMetadata("emptyxcode")
    @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalSwiftExportDsl::class)
    @DisplayName("KT-80632: a SwiftPM-import cinterop klib is reexported through Swift Export")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    @Suppress("DEPRECATION") // Tests the deprecated legacy Swift Export DSL on purpose.
    fun testSwiftPMImportCinteropIsReexportedThroughSwiftExport(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        // Use emptyxcode so that swiftPMDependencies can resolve the local Swift package via xcodebuild.
        project("emptyxcode", gradleVersion) {
            val localSwiftPackageRelativePath = "../localSwiftPackage"
            val localPackageDir = projectPath.resolve(localSwiftPackageRelativePath)
            val targetName = "LocalSwiftPackage"
            createLocalSwiftPackage(localPackageDir, packageName = targetName)

            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                    iosSimulatorArm64()

                    // Expose the imported package's Objective-C type in the exported API. This forces Swift Export
                    // to reexport the `LocalSwiftPackage` module and emit `import LocalSwiftPackage`, which only
                    // resolves if the generated SPM package depends on the SwiftPM-import synthetic package.
                    sourceSets.appleMain.get().compileSource(
                        """
                            @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                            package producer
                            import swiftPMImport.shared.LocalHelper
                            fun roundTrip(helper: LocalHelper): LocalHelper = helper
                        """.trimIndent()
                    )

                    with(swiftImport) {
                        localSwiftPackage(
                            directory = project.layout.projectDirectory.dir(localSwiftPackageRelativePath),
                            products = listOf(targetName),
                        )
                    }
                }
            }

            // The synthetic linkage package must be integrated into the Xcode project (and PROJECT_FILE_PATH set)
            // for embedSwiftExportForXcode's integration check to pass, mirroring the sibling swiftPMImport tests.
            val iosAppXcodeProj = projectPath.resolve("iosApp/iosApp.xcodeproj")

            // The template's script phase drives the framework embed task; this project uses Swift Export.
            val pbxproj = iosAppXcodeProj.resolve("project.pbxproj")
            pbxproj.writeText(pbxproj.readText().replace(":embedAndSignAppleFrameworkForXcode", ":embedSwiftExportForXcode"))

            val envVars = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf(
                    "XCODEPROJ_PATH" to "iosApp/iosApp.xcodeproj",
                    "PROJECT_FILE_PATH" to iosAppXcodeProj.absolutePathString(),
                )
            )

            build(
                ":integrateLinkagePackage",
                environmentVariables = envVars
            )

            val derivedDataPath = projectPath.resolve("iosApp/iosApp.derivedData")
            buildXcodeProject(
                xcodeproj = iosAppXcodeProj,
                action = XcodeBuildAction.Build,
                destination = "generic/platform=iOS Simulator",
                buildSettingOverrides = mapOf(
                    "ARCHS" to "arm64",
                ),
                derivedDataPath = derivedDataPath,
            )

            // The generated package declares the resolved synthetic package as a real SPM dependency. Its identity is
            // the directory name, which under fingerprint coordination is a hash, so assert on the dependency kind and
            // on the umbrella product the Swift Export target consumes instead.
            val generatedPackage = describeSwiftPackage(projectPath.resolve("build/SPMPackage/iosSimulatorArm64/debug"))
            assertEquals(
                listOf("fileSystem"),
                generatedPackage.dependencies.map { it.type },
                "the generated package should depend on the synthetic package by path"
            )
            assertContains(
                generatedPackage.targets.flatMap { it.productDependencies },
                SYNTHETIC_IMPORT_TARGET_MAGIC_NAME,
                "a target should consume the synthetic package's umbrella product"
            )

            // The imported package's object files must not be packed into the Swift Export library: the consuming
            // app builds the imported packages itself, so packing them here would duplicate their symbols.
            val packageLibrary = projectPath.resolve("build/SPMBuild/iosSimulatorArm64/debug/dd-a-files/libSharedLibrary.a")
            assertFileExists(packageLibrary)
            val archivedObjects = runProcess(listOf("ar", "-t", packageLibrary.absolutePathString()), projectPath.toFile()).output
            assertTrue(
                archivedObjects.lines().none { it.contains(targetName) },
                "Expected no $targetName object files in the Swift Export library, got:\n$archivedObjects"
            )

            // The copy step delivered the exported module's interfaces into the app's BUILT_PRODUCTS_DIR.
            // (The imported package's products also live there — built by the app itself through the
            // integrated linkage package, not stomped by the copy step, which filters to own modules.)
            val builtProductsDir = derivedDataPath.resolve("Build/Products/Debug-iphonesimulator")
            assertDirectoryExists(builtProductsDir.resolve("Shared.swiftmodule"))
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalSwiftExportDsl::class)
    @DisplayName("KT-80632: a dependency's SwiftPM-import cinterop klib is reexported through Swift Export")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    @Suppress("DEPRECATION")
    fun testDependencySwiftPMImportCinteropIsReexportedThroughSwiftExport(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        // Use emptyxcode so that swiftPMDependencies can resolve the local Swift package via xcodebuild.
        project("emptyxcode", gradleVersion) {
            val localPackageDir = projectPath.resolve("localSwiftPackage")
            val targetName = "LocalSwiftPackage"
            createLocalSwiftPackage(localPackageDir, packageName = targetName)

            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }

            // A library that imports the Swift package and exposes its Objective-C type in its public API,
            // like a published KMP library built on top of its own SwiftPM import.
            val producerProject = project("empty", gradleVersion) {
                buildScriptInjection {
                    project.group = "org.test"
                    project.applyMultiplatform {
                        iosArm64()
                        iosSimulatorArm64()

                        sourceSets.appleMain.get().compileSource(
                            """
                                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                                package producer
                                import swiftPMImport.org.test.producer.LocalHelper
                                fun roundTrip(helper: LocalHelper): LocalHelper = helper
                            """.trimIndent()
                        )

                        with(swiftImport) {
                            localSwiftPackage(
                                directory = project.layout.projectDirectory.dir("../localSwiftPackage"),
                                products = listOf(targetName),
                            )
                        }
                    }
                }
            }
            include(producerProject, "producer", useSymlink = false)

            // The exported module has no swiftPMDependencies of its own: the Swift package only reaches it transitively,
            // through the producer, whose cinterop klib Swift Export has to reexport.
            buildScriptInjection {
                val producerDependency = project.dependencies.project(mapOf("path" to ":producer"))
                project.applyMultiplatform {
                    iosArm64()
                    iosSimulatorArm64()

                    sourceSets.appleMain.get().compileSource(
                        """
                            @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                            package consumer
                            import swiftPMImport.org.test.producer.LocalHelper
                            fun consumerRoundTrip(helper: LocalHelper): LocalHelper = producer.roundTrip(helper)
                        """.trimIndent()
                    )
                    sourceSets.appleMain.get().dependencies {
                        api(project(":producer"))
                    }
                    with(swiftExport) {
                        export(producerDependency)
                    }
                }
            }

            val iosAppXcodeProj = projectPath.resolve("iosApp/iosApp.xcodeproj")
            val pbxproj = iosAppXcodeProj.resolve("project.pbxproj")
            pbxproj.writeText(pbxproj.readText().replace(":embedAndSignAppleFrameworkForXcode", ":embedSwiftExportForXcode"))

            val envVars = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf(
                    "XCODEPROJ_PATH" to "iosApp/iosApp.xcodeproj",
                    "PROJECT_FILE_PATH" to iosAppXcodeProj.absolutePathString(),
                )
            )

            // Both the producer's and the consumer's API reference the imported Objective-C type. A declaration using
            // an unsupported type isn't exported at all, so the app only compiles if the type is reexported.
            projectPath.resolve("iosApp/iosApp/iOSApp.swift").writeText(
                """
                    import $targetName
                    import Producer
                    import Shared

                    @main
                    struct iOSApp {
                        static func main() {
                            let helper = LocalHelper()
                            let _: LocalHelper = ExportedKotlinPackages.producer.roundTrip(helper: helper)
                            let _: LocalHelper = ExportedKotlinPackages.consumer.consumerRoundTrip(helper: helper)
                        }
                    }
                """.trimIndent()
            )

            build(
                ":integrateLinkagePackage",
                environmentVariables = envVars
            )

            buildXcodeProject(
                xcodeproj = iosAppXcodeProj,
                action = XcodeBuildAction.Build,
                destination = "generic/platform=iOS Simulator",
                buildSettingOverrides = mapOf(
                    "ARCHS" to "arm64",
                ),
                derivedDataPath = projectPath.resolve("iosApp/iosApp.derivedData"),
            )
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalSwiftExportDsl::class)
    @DisplayName("KT-80632: a SwiftPM-import cinterop klib of a dependency that is not exported is reexported when its API leaks")
    @GradleTest
    @MustRunOnChangesInSwiftExport
    fun testLeakedDependencySwiftPMImportCinteropIsReexportedThroughSwiftExport(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        // Use emptyxcode so that swiftPMDependencies can resolve the local Swift package via xcodebuild.
        project("emptyxcode", gradleVersion) {
            val localPackageDir = projectPath.resolve("localSwiftPackage")
            val targetName = "LocalSwiftPackage"
            createLocalSwiftPackage(localPackageDir, packageName = targetName)

            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }

            val producerProject = project("empty", gradleVersion) {
                buildScriptInjection {
                    project.group = "org.test"
                    project.applyMultiplatform {
                        iosArm64()
                        iosSimulatorArm64()

                        sourceSets.appleMain.get().compileSource(
                            """
                                @file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                                package producer
                                import swiftPMImport.org.test.producer.LocalHelper
                                class Holder {
                                    fun helper(): LocalHelper = LocalHelper()
                                }
                            """.trimIndent()
                        )

                        with(swiftImport) {
                            localSwiftPackage(
                                directory = project.layout.projectDirectory.dir("../localSwiftPackage"),
                                products = listOf(targetName),
                            )
                        }
                    }
                }
            }
            include(producerProject, "producer", useSymlink = false)

            // The producer is an implementation dependency that is neither exported nor exposed, so it is only
            // translated transitively. The exported module never names the imported type: it only reaches the Swift
            // API through the producer's leaked Holder.
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                    iosSimulatorArm64()

                    sourceSets.appleMain.get().compileSource(
                        """
                            package consumer
                            fun holder(): producer.Holder = producer.Holder()
                        """.trimIndent()
                    )
                    sourceSets.appleMain.get().dependencies {
                        implementation(project(":producer"))
                    }
                }
                export.swift {
                    moduleName.set("Shared")
                    xcodeIntegration()
                }
            }

            val iosAppXcodeProj = projectPath.resolve("iosApp/iosApp.xcodeproj")
            val pbxproj = iosAppXcodeProj.resolve("project.pbxproj")
            pbxproj.writeText(pbxproj.readText().replace(":embedAndSignAppleFrameworkForXcode", ":embedSwiftExportForXcode"))

            val envVars = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf(
                    "XCODEPROJ_PATH" to "iosApp/iosApp.xcodeproj",
                    "PROJECT_FILE_PATH" to iosAppXcodeProj.absolutePathString(),
                )
            )

            // A declaration using an unsupported type isn't exported at all, so the app only compiles if the type is
            // reexported.
            projectPath.resolve("iosApp/iosApp/iOSApp.swift").writeText(
                """
                    import $targetName
                    import Shared

                    @main
                    struct iOSApp {
                        static func main() {
                            let _: LocalHelper = ExportedKotlinPackages.consumer.holder().helper()
                        }
                    }
                """.trimIndent()
            )

            build(
                ":integrateLinkagePackage",
                environmentVariables = envVars
            )

            buildXcodeProject(
                xcodeproj = iosAppXcodeProj,
                action = XcodeBuildAction.Build,
                destination = "generic/platform=iOS Simulator",
                buildSettingOverrides = mapOf(
                    "ARCHS" to "arm64",
                ),
                derivedDataPath = projectPath.resolve("iosApp/iosApp.derivedData"),
            )
        }
    }

    @DisplayName("KT-90760: bridges compile after a build with the stable release's per build type layout")
    @MustRunOnChangesInSwiftExport
    @GradleTest
    fun testBridgesCompileAfterBuildWithStableRelease(
        gradleVersion: GradleVersion,
        @TempDir testBuildDir: Path,
    ) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            settingsBuildScriptInjection {
                settings.rootProject.name = "shared"
            }
            buildScriptInjection {
                project.applyMultiplatform {
                    iosArm64()
                }
            }

            val compileBridges = ":compileSwiftExportMainKotlinIosArm64"
            // The stable release reads the platform from SDK_NAME.
            val xcodeEnvironment = swiftExportEmbedAndSignEnvVariables(
                testBuildDir,
                customVariables = mapOf("SDK_NAME" to "iphoneos"),
            )

            build(compileBridges, environmentVariables = xcodeEnvironment)

            // The stable release writes its output to build/SwiftExport/iosArm64/Debug, under its own task name.
            build(
                compileBridges,
                environmentVariables = xcodeEnvironment,
                buildOptions = buildOptions.copy(
                    kotlinVersion = TestVersions.Kotlin.STABLE_RELEASE,
                    // The stable release triggers Gradle deprecation warnings on newer Gradle versions.
                    warningMode = WarningMode.Summary,
                ),
            )
            assertDirectoryInProjectExists("build/SwiftExport/iosArm64/Debug")

            // The run has nothing to redo, so the bridges must not pick up the stale Debug directory.
            build(compileBridges, environmentVariables = xcodeEnvironment) {
                assertTasksUpToDate(":iosArm64SwiftExport")
            }
        }
    }
}
