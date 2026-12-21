/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.LogLevel
import org.gradle.internal.os.OperatingSystem
import org.gradle.kotlin.dsl.kotlin
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.commonizer.CommonizerTarget
import org.jetbrains.kotlin.commonizer.parseCommonizerTarget
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinResolvedBinaryDependency
import org.jetbrains.kotlin.gradle.idea.tcs.extras.isNativeDistribution
import org.jetbrains.kotlin.gradle.idea.tcs.extras.klibExtra
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.IdeaKotlinDependencyMatcher
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.assertMatches
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.dependsOnDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.friendSourceDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.kotlinNativeDistributionDependencies
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.kotlinStdlibDependencies
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.nativeStdlibDependency
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.extraProperties
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.native.internal.CInteropCommonizerDependent
import org.jetbrains.kotlin.gradle.targets.native.internal.commonizedOutputLibraries
import org.jetbrains.kotlin.gradle.targets.native.internal.from
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.dumpKlibMetadataSignatures
import org.jetbrains.kotlin.gradle.testbase.ignoreAccessViolations
import org.jetbrains.kotlin.gradle.testbase.include
import org.jetbrains.kotlin.gradle.util.replaceText
import org.jetbrains.kotlin.gradle.util.reportSourceSetCommonizerDependencies
import org.jetbrains.kotlin.gradle.util.resolveIdeDependencies
import org.jetbrains.kotlin.gradle.util.resolveIdeDependenciesAsModel
import org.jetbrains.kotlin.gradle.utils.future
import org.jetbrains.kotlin.incremental.testingUtils.assertEqualDirectories
import org.jetbrains.kotlin.konan.library.KONAN_DISTRIBUTION_COMMONIZED_LIBS_DIR
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.KonanTarget.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInNative
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import java.nio.file.Path
import kotlin.io.path.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

@OsCondition(
    supportedOn = [OS.LINUX, OS.MAC, OS.WINDOWS],
    enabledOnCI = [OS.LINUX, OS.MAC, OS.WINDOWS]
)
@DisplayName("K/N tests for commonizer")
@NativeGradlePluginTests
@MustRunOnChangesInGradle
@MustRunOnChangesInNative
open class CommonizerIT : KGPBaseTest() {
    companion object {
        private const val commonizerOutput = "Preparing commonized Kotlin/Native libraries"
    }

    @TestMetadata("commonizeNativeDistributionWithIosLinuxWindows")
    @DisplayName("Commonize native distribution with Ios Linux and Windows")
    @GradleTest
    fun testCommonizeNativeDistributionWithIosLinuxWindows(gradleVersion: GradleVersion) {
        nativeProject("commonizeNativeDistributionWithIosLinuxWindows", gradleVersion) {

            build(":p1:cleanNativeDistributionCommonization")

            build("commonize", "-Pkotlin.mpp.enableNativeDistributionCommonizationCache=false") {
                assertTasksExecuted(":p1:commonizeNativeDistribution")
                assertOutputContains(commonizerOutput)
            }

            build("commonize", "-Pkotlin.mpp.enableNativeDistributionCommonizationCache=true") {
                assertTasksUpToDate(":p1:commonizeNativeDistribution")
                assertNativeDistributionCommonizationCacheHit()
                assertOutputContains("Native Distribution Commonization: All available targets are commonized already")
                assertOutputContains("Native Distribution Commonization: Lock acquired")
                assertOutputContains("Native Distribution Commonization: Lock released")
                assertOutputDoesNotContain(commonizerOutput)
            }

            build("commonize", "-Pkotlin.mpp.enableNativeDistributionCommonizationCache=false") {
                assertTasksExecuted(":p1:commonizeNativeDistribution")
                assertOutputContains("Native Distribution Commonization: Cache disabled")
                assertOutputContains(commonizerOutput)
            }
        }
    }

    @TestMetadata("commonizeNativeDistributionWithIosLinuxWindows")
    @DisplayName("Clean commonized native distribution")
    @GradleTest
    fun testCleanNativeDistributionCommonization(gradleVersion: GradleVersion, @TempDir konanData: Path) {
        nativeProject("commonizeNativeDistributionWithIosLinuxWindows", gradleVersion) {
            val buildOptions = defaultBuildOptions.withBundledKotlinNative().copy(
                konanDataDir = konanData
            )

            fun commonizationResultFilesCount() = konanData
                .walk()
                .filter { it.contains(Path(KONAN_DISTRIBUTION_COMMONIZED_LIBS_DIR)) }
                .count()

            build(":p1:cleanNativeDistributionCommonization", buildOptions = buildOptions) {
                assertTasksExecuted(":p1:cleanNativeDistributionCommonization")
            }
            build(":p1:commonizeNativeDistribution", buildOptions = buildOptions) {
                assertTasksExecuted(":p1:commonizeNativeDistribution")
                if (commonizationResultFilesCount() == 0) fail("Expected some files after executing commonizeNativeDistribution")
            }

            build(":p1:cleanNativeDistributionCommonization", buildOptions = buildOptions) {
                assertTasksExecuted(":p1:cleanNativeDistributionCommonization")
                if (commonizationResultFilesCount() != 1) fail("Expected only .lock file after cleaning")
            }
        }
    }

    @TestMetadata("commonizeCurlInterop")
    @DisplayName("Commonize Curl Interop UP-TO-DATE check")
    @GradleTest
    fun testCommonizeCurlInteropUTDCheck(gradleVersion: GradleVersion) {
        nativeProject(
            "commonizeCurlInterop",
            gradleVersion,
        ) {

            configureCommonizerTargets()

            build(":commonize") {
                assertTasksExecuted(":commonizeNativeDistribution")
                assertTasksExecuted(":cinteropCurlTargetA")
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")
            }

            build(":commonize") {
                assertNativeDistributionCommonizationCacheHit()
                assertTasksUpToDate(":cinteropCurlTargetA")
                assertTasksUpToDate(":cinteropCurlTargetB")
                assertTasksUpToDate(":commonizeCInterop")
            }

            buildGradleKts.replaceText("curl", "curl2")
            build(":commonize") {
                assertNativeDistributionCommonizationCacheHit()
                assertTasksExecuted(":cinteropCurl2TargetA")
                assertTasksExecuted(":cinteropCurl2TargetB")
                assertTasksExecuted(":commonizeCInterop")
            }

            buildGradleKts.modify {
                it.lineSequence().filter { "curl" !in it }.joinToString("\n")
            }
            build(":commonize") {
                assertNativeDistributionCommonizationCacheHit()
                assertTasksAreNotInTaskGraph(
                    ":cinteropCurlTargetA",
                    ":cinteropCurlTargetB",
                )
            }
        }
    }

    @TestMetadata("commonizeCurlInterop")
    @DisplayName("Commonize Curl Interop feature flag")
    @GradleTest
    fun testCommonizeCurlInteropFeatureFlag(gradleVersion: GradleVersion) {
        nativeProject("commonizeCurlInterop", gradleVersion) {

            configureCommonizerTargets()

            // Remove feature flag from gradle.properties
            gradleProperties.modify {
                it.lineSequence().filter { "enableCInteropCommonization" !in it }.joinToString("\n")
            }

            build(":commonize") {
                assertTasksExecuted(":commonizeNativeDistribution")
                assertTasksAreNotInTaskGraph(
                    ":cinteropCurlTargetA",
                    ":cinteropCurlTargetB",
                    ":commonizeCInterop",
                )
            }

            build(":commonize", "-Pkotlin.mpp.enableCInteropCommonization=true") {
                assertNativeDistributionCommonizationCacheHit()
                assertTasksExecuted(":cinteropCurlTargetA")
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")
            }

            build(":commonize", "-Pkotlin.mpp.enableCInteropCommonization=false") {
                assertNativeDistributionCommonizationCacheHit()
                assertTasksAreNotInTaskGraph(
                    ":cinteropCurlTargetA",
                    ":cinteropCurlTargetB",
                    ":commonizeCInterop",
                )
            }
        }
    }

    @TestMetadata("commonizeCurlInterop")
    @DisplayName("Commonize Curl Interop copy CommonizeCInterop for Ide")
    @GradleTest
    fun testCommonizeCurlInteropcopyCommonizeCInteropForIde(
        gradleVersion: GradleVersion,
    ) {
        nativeProject("commonizeCurlInterop", gradleVersion) {

            configureCommonizerTargets()

            val commonizerIdeOutput: Path = projectPersistentCache.resolve("metadata").resolve("commonizer")

            val expectedOutputDirectoryForBuild = projectPath.resolve("build/classes/kotlin/commonizer")

            build(":copyCommonizeCInteropForIde") {
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")

                assertDirectoryExists(commonizerIdeOutput, "Missing output directory for IDE")
                assertDirectoryExists(expectedOutputDirectoryForBuild, "Missing output directory for build")
                assertEqualDirectories(expectedOutputDirectoryForBuild.toFile(), commonizerIdeOutput.toFile(), false)
            }

            build(":clean") {
                assertDirectoryExists(commonizerIdeOutput, "Expected ide output directory to survive cleaning")
                assertFileNotExists(expectedOutputDirectoryForBuild, "Expected output directory for build to be cleaned")
            }
        }
    }

    @TestMetadata("commonizeCurlInterop")
    @DisplayName("Commonize Curl Interop compilation")
    @GradleTest
    fun testCommonizeCurlInteropCopyCompilation(gradleVersion: GradleVersion) {
        nativeProject("commonizeCurlInterop", gradleVersion) {

            configureCommonizerTargets()

            build(":compileNativeMainKotlinMetadata") {
                assertTasksExecuted(":commonizeNativeDistribution")
                assertTasksExecuted(":cinteropCurlTargetA")
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")
            }

            // targetA will be macos
            build(":compileTestKotlinTargetA")

            //targetB will be linuxArm64
            build(":compileTestKotlinTargetB")
        }
    }

    @TestMetadata("commonizeSQLiteInterop")
    @DisplayName("Commonize SQL Lite Interop")
    @GradleTest
    fun testCommonizeSQLiteInterop(gradleVersion: GradleVersion) {
        nativeProject("commonizeSQLiteInterop", gradleVersion) {

            configureCommonizerTargets()

            build(":commonize") {
                assertTasksExecuted(":cinteropSqliteTargetA")
                assertTasksExecuted(":cinteropSqliteTargetB")
                assertTasksExecuted(":commonizeCInterop")
            }
        }
    }

    @TestMetadata("commonizeSQLiteAndCurlInterop")
    @DisplayName("Commonize SQL Lite and Curl Interop")
    @GradleTest
    fun testCommonizeSQLiteAndCurlInterop(gradleVersion: GradleVersion) {
        nativeProject("commonizeSQLiteAndCurlInterop", gradleVersion) {

            configureCommonizerTargets()

            build(":commonize") {
                assertTasksExecuted(":cinteropSqliteTargetA")
                assertTasksExecuted(":cinteropSqliteTargetB")
                assertTasksExecuted(":cinteropCurlTargetA")
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")
            }

            build(":compileNativeMainKotlinMetadata") {
                assertTasksUpToDate(":cinteropSqliteTargetA")
                assertTasksUpToDate(":cinteropSqliteTargetB")
                assertTasksUpToDate(":cinteropCurlTargetA")
                assertTasksUpToDate(":cinteropCurlTargetB")
                assertTasksUpToDate(":commonizeCInterop")
            }
        }
    }

    @TestMetadata("commonizeInteropUsingPosixApis")
    @DisplayName("Commonize Interop using posix APIs")
    @GradleTest
    fun testCommonizeInteropUsingPosixAPIs(gradleVersion: GradleVersion) {
        nativeProject("commonizeInteropUsingPosixApis", gradleVersion) {

            configureCommonizerTargets()

            build(":commonizeCInterop") {
                assertTasksExecuted(":cinteropWithPosixTargetA")
                assertTasksExecuted(":cinteropWithPosixTargetB")
                assertTasksExecuted(":commonizeNativeDistribution")
                assertTasksExecuted(":commonizeCInterop")
            }

            build(":compileNativeMainKotlinMetadata") {
                assertTasksUpToDate(":cinteropWithPosixTargetA")
                assertTasksUpToDate(":cinteropWithPosixTargetB")
                assertNativeDistributionCommonizationCacheHit()
                assertTasksUpToDate(":commonizeCInterop")
            }
        }
    }

    @TestMetadata("commonizeInteropUsingPosixApis")
    @DisplayName("KT-76147 - commonized cinterops are wired without reading Task.project at execution time")
    @GradleTest
    // pinned to the newest Gradle: on 8.5 `CInteropProcess` separately reads `Task.project` at execution
    // time and fails the configuration cache here, with or without this fix
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    fun testCommonizedCInteropDependenciesAreConfigurationCacheSafe(gradleVersion: GradleVersion) {
        nativeProject("commonizeInteropUsingPosixApis", gradleVersion) {
            configureCommonizerTargets()

            // a plain build does not reproduce KT-76147: `testCommonizeInteropUsingPosixAPIs` compiles
            // `:compileNativeMainKotlinMetadata` on this fixture and stays green without the fix. Only an IDE
            // import reaches `IdeCommonizedCinteropDependencyResolver`, and only while that task executes is
            // the metadata compile classpath resolved late enough to reach back to `Task.project`
            val nativeMainCInterops = resolveIdeDependenciesAsModel(
                sourceSets = setOf("nativeMain"),
                tasks = listOf(":compileNativeMainKotlinMetadata", ":prepareKotlinIdeaImport"),
            )["nativeMain"]
                .filterIsInstance<IdeaKotlinResolvedBinaryDependency>()
                .filter { !it.isNativeDistribution && it.klibExtra?.isInterop == true }

            val commonizedCInterop = nativeMainCInterops.singleOrNull()
                ?: fail("Expected a single commonized cinterop dependency on 'nativeMain', but got: $nativeMainCInterops")

            val commonizedKlib = commonizedCInterop.classpath.singleOrNull()
                ?: fail("Expected a single klib for ${commonizedCInterop.coordinates}, but got: ${commonizedCInterop.classpath}")

            val commonizerIdeOutput = projectPersistentCache.resolve("metadata").resolve("commonizer").toFile().canonicalFile
            val commonizedKlibPath = commonizedKlib.canonicalFile

            assertTrue(
                commonizedKlibPath.startsWith(commonizerIdeOutput),
                "Expected 'nativeMain' to resolve a commonized klib under $commonizerIdeOutput, but got $commonizedKlibPath"
            )
            assertEquals("commonizeInteropUsingPosixApis-cinterop-withPosix", commonizedKlibPath.name)
        }
    }

    @DisplayName("KT-46142 standalone native source set")
    @GradleTest
    fun testStandaloneNativeSourceSet(gradleVersion: GradleVersion) {
        val project = project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }

            buildScriptInjection {
                project.applyMultiplatform {
                    linuxArm64()
                    jvm()

                    sourceSets.commonMain.get().compileSource(
                        """                            
                        @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                        fun common() {
                            platform.posix.usleep(100u)
                        }
                        """.trimIndent()
                    )
                }
            }
        }
        project.resolveIdeDependencies {
            val linuxMatchers = arrayOf(
                nativeStdlibDependency,
                IdeaKotlinDependencyMatcher("Platform cinterops matcher") {
                    (it is IdeaKotlinResolvedBinaryDependency)
                            && it.isNativeDistribution
                            && it.klibExtra?.commonizerTarget == null
                            && it.klibExtra?.isInterop == true
                            && it.klibExtra?.nativeTargets == listOf(LINUX_ARM64.name)
                }
            )
            it["commonMain"].assertMatches(
                kotlinStdlibDependencies,
            )
            it["nativeMain"].assertMatches(
                dependsOnDependency(":/commonMain"),
                *linuxMatchers,
            )
            it["linuxArm64Main"].assertMatches(
                dependsOnDependency(":/commonMain"),
                dependsOnDependency(":/nativeMain"),
                dependsOnDependency(":/linuxMain"),
                *linuxMatchers,
            )
        }
        project.build("compileKotlinLinuxArm64")
        project.buildAndFail("compileCommonMainKotlinMetadata")
    }


    @DisplayName("KT-47523 single supported native target dependency propagation - cinterop")
    @TestMetadata("commonize-kt-47523-singleNativeTargetPropagation-cinterop")
    @GradleTest
    fun testSingleSupportedNativeTargetDependencyPropagationCInterop(gradleVersion: GradleVersion) {
        val cinteropKlibMatcher = IdeaKotlinDependencyMatcher("cinteropKlib") {
            (it is IdeaKotlinResolvedBinaryDependency)
                    && it.coordinates?.module == "commonize-kt-47523-singleNativeTargetPropagation-cinterop-cinterop-dummy"
                    && it.klibExtra?.commonizerTarget == null
                    && it.klibExtra?.isInterop == true
        }
        nativeProject("commonize-kt-47523-singleNativeTargetPropagation-cinterop", gradleVersion) {
            resolveIdeDependencies {
                it["nativePlatformMain"].assertMatches(
                    kotlinNativeDistributionDependencies,
                    cinteropKlibMatcher,
                    dependsOnDependency(":/commonMain"),
                    dependsOnDependency(":/nativeMain"),
                )
                it["nativeMain"].assertMatches(
                    kotlinNativeDistributionDependencies,
                    cinteropKlibMatcher,
                    dependsOnDependency(":/commonMain"),
                )
                it["commonMain"].assertMatches(
                    kotlinNativeDistributionDependencies,
                    cinteropKlibMatcher,
                )
            }

            build("assemble")
        }
    }


    @TestMetadata("commonize-kt-48856-singleNativeTargetPropagation-testSourceSet")
    @DisplayName("KT-48856 single native target dependency propagation - test source set - cinterop")
    @GradleTest
    fun testSingleSupportedNativeTargetDependencyPropagationTestSourceSetCInterop(gradleVersion: GradleVersion) {
        nativeProject("commonize-kt-48856-singleNativeTargetPropagation-testSourceSet", gradleVersion) {
            resolveIdeDependencies {
                it["nativeTest"].assertMatches(
                    kotlinNativeDistributionDependencies,
                    friendSourceDependency(":/commonMain"),
                    friendSourceDependency(":/platformMain"),
                    IdeaKotlinDependencyMatcher("cinteropKlib") {
                        (it is IdeaKotlinResolvedBinaryDependency)
                                && it.coordinates?.module == "commonize-kt-48856-singleNativeTargetPropagation-testSourceSet-cinterop-sampleInterop"
                                && it.klibExtra?.commonizerTarget == null
                                && it.klibExtra?.isInterop == true
                    }
                )
            }
            build("assemble")
        }
    }

    @TestMetadata("commonize-kt-46856-all-targets")
    @DisplayName("KT-46856 filename too long - all native targets configured")
    @GradleTest
    fun testFilenameTooLongAllNativeTargetsConfigured(gradleVersion: GradleVersion) {
        nativeProject("commonize-kt-46856-all-targets", gradleVersion) {
            build(":commonize")
        }
    }

    @TestMetadata("commonizeMultipleCInteropsWithTests")
    @DisplayName("Multiple cinterops with test source sets and compilations - test source sets depending on main")
    @GradleTest
    fun testMultipleCinteropsWithTestSourceSetsAndCompilationsTestSourceSetsDependingOnMain(gradleVersion: GradleVersion) {
        `test multiple cinterops with test source sets and compilations`(gradleVersion, true)
    }

    @TestMetadata("commonizeMultipleCInteropsWithTests")
    @DisplayName("Multiple cinterops with test source sets and compilations")
    @GradleTest
    fun testMultipleCinteropsWithTestSourceSetsAndCompilations(gradleVersion: GradleVersion) {
        `test multiple cinterops with test source sets and compilations`(gradleVersion, false)
    }

    @TestMetadata("commonize-kt-47641-cinterops-compilation-dependency")
    @DisplayName("KT-47641 commonizing c-interops does not depend on any source compilation")
    @GradleTest
    fun testCInteropsDoesNotDependOnAnySourceCompilation(gradleVersion: GradleVersion) {
        nativeProject(
            "commonize-kt-47641-cinterops-compilation-dependency",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.DEBUG)
        ) {
            build("commonizeCInterop") {
                assertTasksExecuted(":p1:commonizeCInterop")
                assertTasksExecuted(":p2:commonizeCInterop")

                assertAnyTaskHasBeenExecuted(findTasksByPattern(":p1:cinteropTestWithPosix.*".toRegex()))
                assertAnyTaskHasBeenExecuted(findTasksByPattern(":p2:cinteropTestWithPosix.*".toRegex()))
                assertAnyTaskHasBeenExecuted(findTasksByPattern(":p2:cinteropTestWithPosixP2.*".toRegex()))

                /* Make sure that we correctly reference any compile tasks in this test (test is useless otherwise) */
                assertOutputContains("Register task :p1.*compile.*".toRegex())
                assertOutputContains("Register task :p2.*compile.*".toRegex())

                /* CInterops *shall not* require any compilation */
                assertOutputDoesNotContain("(Executing actions for task|Executing task) ':p0.*compile.*'".toRegex())
                assertOutputDoesNotContain("(Executing actions for task|Executing task) ':p1.*compile.*'".toRegex())
                assertOutputDoesNotContain("(Executing actions for task|Executing task) ':p2.*compile.*'".toRegex())
            }
        }
    }

    @TestMetadata("commonize-kt-48138-nativeMain-nativeTest-different-targets")
    @DisplayName("KT-48138 commonizing c-interops when nativeTest and nativeMain have different targets")
    @GradleTest
    fun testCommonizingCInteropsWhenNativeTestAndNativeMainHaveDifferentTargets(gradleVersion: GradleVersion) {
        nativeProject("commonize-kt-48138-nativeMain-nativeTest-different-targets", gradleVersion) {
            reportSourceSetCommonizerDependencies {
                val nativeMain = getCommonizerDependencies("nativeMain")
                val konanDataDirProperty = buildOptions.konanDataDir
                    ?: error("konanDataDir must not be null in this test. Please set a custom konanDataDir property.")
                nativeMain.withoutNativeDistributionDependencies(konanDataDirProperty).assertDependencyFilesMatches(".*cinterop-dummy")
                nativeMain.onlyNativeDistributionDependencies(konanDataDirProperty).assertNotEmpty()
                nativeMain.assertTargetOnAllDependencies(CommonizerTarget(LINUX_X64, LINUX_ARM64, MINGW_X64))

                val nativeTest = getCommonizerDependencies("nativeTest")
                nativeTest.onlyNativeDistributionDependencies(konanDataDirProperty).assertNotEmpty()
                nativeTest.withoutNativeDistributionDependencies(konanDataDirProperty).assertDependencyFilesMatches(".*cinterop-dummy")
                nativeTest.assertTargetOnAllDependencies(CommonizerTarget(LINUX_X64, LINUX_ARM64))
            }
        }
    }

    @TestMetadata("commonize-kt-50847-cinterop-missing-in-supported-target")
    @DisplayName("KT-50847 missing cinterop in supported target")
    @GradleTest
    fun testMissingCinteropInSupportedTarget(gradleVersion: GradleVersion) {
        nativeProject("commonize-kt-50847-cinterop-missing-in-supported-target", gradleVersion) {
            build(":compileCommonMainKotlinMetadata", "-PdisableTargetNumber=1") {
                assertTasksSkipped(":cinteropSimpleTarget1")
                assertTasksExecuted(":cinteropSimpleTarget2")
                assertTasksExecuted(":commonizeCInterop")
            }

            build(":compileCommonMainKotlinMetadata", "-PdisableTargetNumber=2") {
                assertTasksSkipped(":cinteropSimpleTarget2")
                assertTasksExecuted(":cinteropSimpleTarget1")
                assertTasksExecuted(":commonizeCInterop")
            }
        }
    }

    @DisplayName("KT-48118 c-interops available in commonMain")
    @GradleTest
    fun testCInteropsAvailableInCommonMain(gradleVersion: GradleVersion) {
        val project = project("empty", gradleVersion) {
            buildScriptInjection {
                project.extraProperties.set(PropertiesProvider.PropertyNames.KOTLIN_MPP_ENABLE_CINTEROP_COMMONIZATION, true)
            }
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                val defFile = project.layout.projectDirectory.file("foo.def").asFile
                defFile.writeText(
                    """
                    language = C
                    ---
                    void bar(void);
                """.trimIndent()
                )
                project.applyMultiplatform {
                    listOf(
                        linuxX64(),
                        linuxArm64(),
                    ).forEach {
                        it.compilations.getByName("main").cinterops.create("foo") {
                            it.definitionFile.set(defFile)
                        }
                    }

                    val commonMain = sourceSets.commonMain.get()
                    val linuxArm64Main = sourceSets.linuxArm64Main.get()
                    val linuxX64Main = sourceSets.linuxX64Main.get()

                    val upperMain = sourceSets.create("upperMain") {
                        it.dependsOn(commonMain)
                    }

                    upperMain.compileSource(
                        """
                        @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                        fun consumeCinteropUpperMain() {
                            foo.bar()
                        }
                        """.trimIndent()
                    )
                    commonMain.compileSource(
                        """
                        @OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
                        fun consumeCinteropCommonMain() {
                            foo.bar()
                        }
                        """.trimIndent()
                    )

                    sourceSets.create("lowerMain") {
                        it.dependsOn(upperMain)
                        it.dependsOn(commonMain)
                        linuxArm64Main.dependsOn(it)
                        linuxX64Main.dependsOn(it)
                    }
                }
            }
        }
        project.build("compileUpperMainKotlinMetadata")
        project.build("compileCommonMainKotlinMetadata")
    }


    @TestMetadata("commonize-kt-51517-transitive-cinterop")
    @DisplayName("KT-51517 commonization with transitive cinterop")
    @GradleTest
    fun testCommonizationWithTransitiveCinterop(gradleVersion: GradleVersion) {
        nativeProject(
            "commonize-kt-51517-transitive-cinterop",
            gradleVersion
        ) {
            build(":app:assemble") {
                assertTasksExecuted(":lib:transformCommonMainCInteropDependenciesMetadata")
                assertTasksExecuted(":lib:commonizeCInterop")
                assertTasksExecuted(":lib:compileCommonMainKotlinMetadata")
                assertTasksExecuted(":app:commonizeCInterop")
                assertTasksExecuted(":app:compileNativeMainKotlinMetadata")
            }
        }
    }

    @TestMetadata("commonize-kt-57796-twoCInteropCommonizerGroups")
    @DisplayName("KT-57796 commonization with two cinterop commonizer groups`")
    @GradleTest
    fun testCommonizationWithTwoCInteropCommonizerGroups(gradleVersion: GradleVersion) {
        nativeProject("commonize-kt-57796-twoCInteropCommonizerGroups", gradleVersion) {
            build(":app:commonizeCInterop") {
                assertTasksExecuted(
                    ":lib:commonizeCInterop",
                    ":app:commonizeCInterop",
                )
                assertTasksAreNotInTaskGraph(
                    ":lib:transformCommonMainCInteropDependenciesMetadata",
                    ":app:transformCommonMainCInteropDependenciesMetadata",
                )
            }
        }
    }

    @TestMetadata("commonize-kt-56729-consume-library-with-two-roots")
    @DisplayName("KT-57796 commonization with two cinterop commonizer groups`")
    @GradleTest
    fun testCommonizationWithLibraryContainingTwoRoots(gradleVersion: GradleVersion) {
        project(
            "commonize-kt-56729-consume-library-with-two-roots",
            gradleVersion,
            localRepoDir = defaultLocalRepo(gradleVersion)
        ) {
            build("publish")

            build(":consumer:assemble", buildOptions = buildOptions.disableBuildCache(TEST_READS_TASK_OUTPUT)) {
                assertTasksExecuted(":consumer:compileCommonMainKotlinMetadata")
                assertOutputDoesNotContain("Duplicated libraries:")
                assertOutputDoesNotContain("w: duplicate library name")
            }
        }
    }

    @TestMetadata("commonizeCurlInterop")
    @DisplayName("KT-58223 test commonized libraries for IDE can be stored in different data dir")
    @GradleTest
    fun testCommonizedLibrariesForIDECanBeStoredInDifferentDir(
        gradleVersion: GradleVersion,
    ) {
        nativeProject("commonizeCurlInterop", gradleVersion) {
            configureCommonizerTargets()

            val commonizerIdeOutput: Path = projectPersistentCache.resolve("metadata").resolve("commonizer")

            build(":copyCommonizeCInteropForIde") {
                assertTasksExecuted(":cinteropCurlTargetB")
                assertTasksExecuted(":commonizeCInterop")

                assertDirectoryExists(commonizerIdeOutput, "Missing output directory for IDE")
            }

            build(":clean") {
                assertDirectoryExists(commonizerIdeOutput, "Expected ide output directory to survive cleaning")
            }
        }
    }

    @DisplayName("KT-74403 test that commonization of unsupported targets should not fail")
    @OsCondition(supportedOn = [OS.LINUX], enabledOnCI = [OS.LINUX]) // Mac supports all known targets
    @GradleTest
    fun testCommonizationOfUnsupportedTargetsShouldNotFail(gradleVersion: GradleVersion, @TempDir konanDataDir: Path) {

        nativeProject("emptyKts", gradleVersion, defaultBuildOptions.copy(konanDataDir = konanDataDir)) {
            addKgpToBuildScriptCompilationClasspath()

            val app = project("emptyKts", gradleVersion) {
                buildScriptInjection {
                    project.applyMultiplatform {
                        macosArm64()
                        iosArm64()
                    }
                }
            }
            val lib = project("emptyKts", gradleVersion) {
                buildScriptInjection {
                    project.applyMultiplatform {
                        macosArm64()
                        iosArm64()
                    }
                }
            }

            include(app, "app")
            include(lib, "lib")

            build(
                ":app:commonizeNativeDistribution",
                ":lib:commonizeNativeDistribution",
            ) {
                assertTasksExecuted(":app:commonizeNativeDistribution")
                assertTasksExecuted(":lib:commonizeNativeDistribution")
            }
        }
    }

    @DisplayName("KT-74442: commonization should work for all known targets despite `kotlin.native.enableKlibsCrossCompilation` state")
    @GradleTest
    fun testCommonizationWorksForAllTargetsDespiteCrossCompilationFlagState(gradleVersion: GradleVersion) {
        nativeProject("emptyKts", gradleVersion) {
            addKgpToBuildScriptCompilationClasspath()
            buildScriptInjection {
                project.applyMultiplatform {
                    linuxArm64()
                    linuxX64()
                    macosArm64()
                }
            }

            kotlinSourcesDir("nativeMain").createDirectories().resolve("OnlyLinuxClass.kt").writeText(
                //language=kotlin
                """
                |fun main() {
                |    platform.linux.epoll_create(0)
                |}
                """.trimMargin()
            )

            buildAndFail(
                ":compileNativeMainKotlinMetadata",
            ) {
                assertTasksFailed(":compileNativeMainKotlinMetadata")
                assertOutputContains("Unresolved reference 'linux'")
            }

            buildAndFail(":compileNativeMainKotlinMetadata") {
                assertTasksFailed(":compileNativeMainKotlinMetadata")
                assertOutputContains("Unresolved reference 'linux'")
            }
        }
    }

    @DisplayName("KT-74442: commonization of non-platform CInterop should work only for suppoted targets")
    @OsCondition(enabledOnCI = [OS.LINUX, OS.WINDOWS, OS.MAC])
    @GradleTest
    fun testCommonizationOfNonPlatformShouldWorkOnlyForSupportedTargets(gradleVersion: GradleVersion) {
        nativeProject("emptyKts", gradleVersion) {
            addKgpToBuildScriptCompilationClasspath()
            buildScriptInjection {
                project.applyMultiplatform {
                    fun KotlinNativeTarget.addCInterop(name: String = "nonplatform") {
                        compilations.getByName("main") {
                            it.cinterops.create(name)
                        }
                    }
                    linuxX64().addCInterop()
                    linuxArm64().addCInterop()
                    iosArm64().addCInterop()
                    macosArm64().addCInterop()
                }
            }

            gradleProperties.appendText("\nkotlin.mpp.enableCInteropCommonization=true")

            projectPath.resolve("src/nativeInterop/cinterop").createDirectories().resolve("nonplatform.def").writeText(
                """
                |---
                |
                |#ifdef __linux
                |    void linux_only_api(void) {}
                |#endif
                |
                |#ifdef __APPLE__
                |    void apply_only_api(void) {}
                |#endif
                |
                |void sqlite_optimistically_commonized_api(void) {}    
                """.trimMargin()
            )

            if (HostManager.hostIsMac) {
                build(
                    "commonizeCInterop"
                ) {
                    checkCommonizedMetadataBuildOnMac()
                }
                build("commonizeCInterop") {
                    checkCommonizedMetadataBuildOnMac()
                }
            } else {
                build(
                    "commonizeCInterop"
                ) {
                    checkCommonizedMetadataBuildOnNonMac()
                }

                build("commonizeCInterop") {
                    checkCommonizedMetadataBuildOnNonMac()
                }
            }
        }
    }

    @DisplayName("KT-80675: import of commonized test compilation cinterops")
    @GradleTest
    fun testCommonizedTestCinteropImport(version: GradleVersion) {
        project("empty", version) {
            buildScriptInjection {
                project.extraProperties.set(PropertiesProvider.PropertyNames.KOTLIN_MPP_ENABLE_CINTEROP_COMMONIZATION, true)
            }
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                val defFile = project.layout.projectDirectory.file("foo.def").asFile
                defFile.writeText(
                    """
                    language = C
                    ---
                    void bar(void);
                """.trimIndent()
                )
                project.applyMultiplatform {
                    listOf(
                        linuxArm64(),
                        linuxX64(),
                    ).forEach {
                        it.compilations.getByName("test").cinterops.create("foo").definitionFile.set(defFile)
                    }
                }
            }

            resolveIdeDependencies {
                it["commonTest"].assertMatches(
                    kotlinNativeDistributionDependencies,
                    IdeaKotlinDependencyMatcher("cinterop") {
                        (it is IdeaKotlinResolvedBinaryDependency)
                                && it.coordinates?.module == "test-cinterop-foo"
                                && parseCommonizerTarget(it.klibExtra?.commonizerTarget!!) == CommonizerTarget(LINUX_X64, LINUX_ARM64)
                    },
                    friendSourceDependency(":/commonMain"),
                    friendSourceDependency(":/linuxMain"),
                    friendSourceDependency(":/nativeMain"),
                )
            }
        }
    }

    @DisplayName("KT-82398 - own cinterop is added to nativeMain fragment dependencies with separate compilation")
    @GradleTest
    @ParameterizedTest(name = "{0} - {1}: {displayName}", allowZeroInvocations = true)
    @GradleTestExtraStringArguments("commonMain", "nativeMain", "linuxMain")
    fun ownCInteropIsAddedToFragmentDependencies(
        gradleVersion: GradleVersion,
        commonSourceSetName: String,
    ) {
        project(
            "empty",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                configurationCache = BuildOptions.ConfigurationCacheValue.DISABLED,
                isolatedProjects = BuildOptions.IsolatedProjectsMode.DISABLED,
            )
        ) {
            plugins {
                kotlin("multiplatform")
            }

            gradleProperties.appendText(
                """
                |${PropertiesProvider.PropertyNames.KOTLIN_KMP_SEPARATE_COMPILATION}=true
                |
                """.trimMargin()
            )

            buildScriptInjection {
                val defFile = project.layout.projectDirectory.dir("src/nativeInterop/cinterop").file("mutex.def").asFile
                defFile.parentFile.mkdirs()
                defFile.writeText(
                    """
                    package=io.ktor.io.interop.mutex
                    ---
                    #include <stdio.h>
                    #include <stdlib.h>
                    #include <pthread.h>
                    
                    typedef struct ktor_lock_support {
                        volatile int locked;
                        pthread_mutex_t mutex;
                        pthread_cond_t cond;
                    } ktor_lock_support_t;
                    
                    typedef struct mutex_node {
                        ktor_lock_support_t* mutex;
                        struct mutex_node* next;
                    } ktor_mutex_node_t;
                    
                    ktor_lock_support_t* ktor_lock_support_init() {
                        ktor_lock_support_t * ls = (ktor_lock_support_t *) malloc(sizeof(ktor_lock_support_t));
                        ls->locked = 0;
                        pthread_mutex_init(&ls->mutex, NULL);
                        pthread_cond_init(&ls->cond, NULL);
                        return ls;
                    }
                                        
                    ktor_mutex_node_t* ktor_mutex_node_init(ktor_mutex_node_t* mutexNode) {
                        mutexNode->mutex = ktor_lock_support_init();
                        mutexNode->next = NULL;
                        return mutexNode;
                    }
                    
                    void ktor_lock(ktor_lock_support_t* ls) {
                        pthread_mutex_lock(&ls->mutex);
                        while (ls->locked == 1) { // wait till locked are available
                            pthread_cond_wait(&ls->cond, &ls->mutex);
                        }
                        ls->locked = 1;
                        pthread_mutex_unlock(&ls->mutex);
                    }
                    
                    void ktor_unlock(ktor_lock_support_t* ls) {
                        pthread_mutex_lock(&ls->mutex);
                        ls->locked = 0;
                        pthread_cond_broadcast(&ls->cond);
                        pthread_mutex_unlock(&ls->mutex);
                    }
                    """.trimIndent()
                )

                project.applyMultiplatform {
                    applyDefaultHierarchyTemplate()
                    listOf(linuxX64(), linuxArm64()).forEach { target ->
                        target.compilations.getByName("main").cinterops.create("mutex") {
                            it.definitionFile.set(defFile)
                        }
                    }
                    sourceSets.getByName(commonSourceSetName).compileSource(
                        """
                            @file:OptIn(ExperimentalForeignApi::class)
                            import io.ktor.io.interop.mutex.ktor_mutex_node_t
                            import kotlinx.cinterop.CPointer
                            import kotlinx.cinterop.ExperimentalForeignApi
                            
                            val mutex2: CPointer<ktor_mutex_node_t>? = null
                            """.trimIndent()
                    )
                }
            }

            val fragmentDependencies: Map<String, List<String>> = providerBuildScriptReturn {
                val target = kotlinMultiplatform.targets.getByName("linuxX64")
                target.compilations.getByName("main").compileTaskProvider
                    .map { task ->
                        project.ignoreAccessViolations {
                            (task as KotlinNativeCompile).createCompilerArguments()
                                .fragmentDependencies
                                .map { it.replace('\\', '/') }
                                .groupBy({ it.substringBefore(":") }) { it.substringAfter(":") }
                        }
                    }
            }.buildAndReturn(
                ":compileKotlinLinuxX64",
            )

            val sharedSourceSetDeps = fragmentDependencies[commonSourceSetName].orEmpty()
            assert(sharedSourceSetDeps.any { "commonizer" in it && "mutex" in it }) {
                "Expected linuxMain fragment dependencies to contain commonized mutex cinterop klib, but got: $sharedSourceSetDeps"
            }
        }
    }

    private fun TestProject.checkCommonizedMetadataBuildOnNonMac() {
        assertEquals(
            """
            public final expect fun nonplatform/linux_only_api(): kotlin/Unit
            public final expect fun nonplatform/sqlite_optimistically_commonized_api(): kotlin/Unit
            """.trimIndent(),
            dumpKlibMetadataSignatures(
                nonPlatformCinteropsClasspath("linuxMain").single(),
            )
        )

        // In non-platform cinterops we currently commonize APIs optimistically,
        // and we did so in platform cinterops before 2.1.0,
        // because before then we didn't even have platform klibs for Apple targets in non-Apple Kotlin Native distributions (see KT-74442).
        // Now we commonize platform cinterops correctly, and we continue commonizing non-platform cinterops optimistically.
        // So, it is expected to not fail here because non-platform cinterop now works only for supported targets.
        // The behavior of these checks must change when KT-74073 is done.
        assertEquals(
            """
            public final expect fun nonplatform/linux_only_api(): kotlin/Unit
            public final expect fun nonplatform/sqlite_optimistically_commonized_api(): kotlin/Unit
            """.trimIndent(),
            dumpKlibMetadataSignatures(
                nonPlatformCinteropsClasspath("nativeMain").single()
            )
        )
    }

    private fun TestProject.nonPlatformCinteropsClasspath(sourceSetName: String): Set<java.io.File> {
        return buildScriptReturn {
            project.future {
                checkNotNull(
                    project.commonizedOutputLibraries(
                        checkNotNull(
                            CInteropCommonizerDependent.from(
                                kotlinMultiplatform.sourceSets.getByName(sourceSetName)
                            )
                        ) { "No source set found for '$sourceSetName'" }
                    )
                ) { "No commonized output libraries found for source set '$sourceSetName'" }.files
            }.getOrThrow()
        }.buildAndReturn()
    }

    private fun TestProject.checkCommonizedMetadataBuildOnMac() {
        assertEquals(
            """
            public final expect fun nonplatform/linux_only_api(): kotlin/Unit
            public final expect fun nonplatform/sqlite_optimistically_commonized_api(): kotlin/Unit
            """.trimIndent(),
            dumpKlibMetadataSignatures(
                nonPlatformCinteropsClasspath("linuxMain").single(),
            )
        )
        assertEquals(
            """
            public final expect fun nonplatform/apply_only_api(): kotlin/Unit
            public final expect fun nonplatform/sqlite_optimistically_commonized_api(): kotlin/Unit
            """.trimIndent(),
            dumpKlibMetadataSignatures(
                nonPlatformCinteropsClasspath("appleMain").single(),
            )
        )
        assertEquals(
            """
            public final expect fun nonplatform/sqlite_optimistically_commonized_api(): kotlin/Unit
            """.trimIndent(),
            dumpKlibMetadataSignatures(
                nonPlatformCinteropsClasspath("nativeMain").single(),
            )
        )
    }

    private fun `test multiple cinterops with test source sets and compilations`(
        gradleVersion: GradleVersion,
        testSourceSetsDependingOnMain: Boolean,
    ) {
        nativeProject(
            "commonizeMultipleCInteropsWithTests",
            gradleVersion,
        ) {

            val isMac = HostManager.hostIsMac

            fun BuildResult.assertTestSourceSetsDependingOnMainParameter() {
                val message = "testSourceSetsDependingOnMain is set"
                if (testSourceSetsDependingOnMain) assertOutputContains(message) else assertOutputDoesNotContain(message)
            }

            val testSourceSetsDependingOnMainParameterOption = defaultBuildOptions.copy(
                freeArgs = listOf("-PtestSourceSetsDependingOnMain=$testSourceSetsDependingOnMain")
            )

            reportSourceSetCommonizerDependencies(options = testSourceSetsDependingOnMainParameterOption) {
                it.assertTestSourceSetsDependingOnMainParameter()

                /* this source sets are also shared with a jvm target */
                getCommonizerDependencies("commonMain").assertEmpty()
                getCommonizerDependencies("commonTest").assertEmpty()

                val konanDataDirProperty = buildOptions.konanDataDir
                    ?: error("konanDataDir must not be null in this test. Please set a custom konanDataDir property.")
                getCommonizerDependencies("nativeMain").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper")
                    assertTargetOnAllDependencies(
                        CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64, LINUX_X64, LINUX_ARM64, MACOS_ARM64, MINGW_X64)
                    )
                }

                getCommonizerDependencies("nativeTest").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper", ".*nativeTestHelper")
                    assertTargetOnAllDependencies(
                        CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64, LINUX_X64, LINUX_ARM64, MACOS_ARM64, MINGW_X64)
                    )
                }

                getCommonizerDependencies("unixMain").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper")
                    assertTargetOnAllDependencies(
                        CommonizerTarget(
                            IOS_X64,
                            IOS_ARM64,
                            IOS_SIMULATOR_ARM64,
                            LINUX_X64,
                            LINUX_ARM64,
                            MACOS_ARM64
                        )
                    )
                }

                getCommonizerDependencies("unixTest").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper", ".*nativeTestHelper")
                    assertTargetOnAllDependencies(
                        CommonizerTarget(
                            IOS_X64,
                            IOS_ARM64,
                            IOS_SIMULATOR_ARM64,
                            LINUX_X64,
                            LINUX_ARM64,
                            MACOS_ARM64
                        )
                    )
                }

                getCommonizerDependencies("linuxMain").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper")
                    assertTargetOnAllDependencies(CommonizerTarget(LINUX_X64, LINUX_ARM64))
                }

                getCommonizerDependencies("linuxTest").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                    assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper", ".*nativeTestHelper")
                    assertTargetOnAllDependencies(CommonizerTarget(LINUX_X64, LINUX_ARM64))
                }

                getCommonizerDependencies("linuxX64Main").assertEmpty()
                getCommonizerDependencies("linuxArm64Main").assertEmpty()
                getCommonizerDependencies("linuxX64Test").assertEmpty()
                getCommonizerDependencies("linuxArm64Test").assertEmpty()

                if (isMac) {
                    getCommonizerDependencies("appleMain").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                        assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper", ".*appleHelper")
                        assertTargetOnAllDependencies(CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64, MACOS_ARM64))
                    }

                    getCommonizerDependencies("appleTest").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                        assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper", ".*appleHelper", ".*nativeTestHelper")
                        assertTargetOnAllDependencies(CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64, MACOS_ARM64))
                    }

                    getCommonizerDependencies("iosMain").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                        assertDependencyFilesMatches(".*nativeHelper", ".*unixHelper", ".*appleHelper")
                        assertTargetOnAllDependencies(CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64))
                    }

                    getCommonizerDependencies("iosTest").withoutNativeDistributionDependencies(konanDataDirProperty).apply {
                        assertDependencyFilesMatches(
                            ".*nativeHelper", ".*unixHelper", ".*appleHelper", ".*nativeTestHelper", ".*iosTestHelper"
                        )
                        assertTargetOnAllDependencies(CommonizerTarget(IOS_X64, IOS_ARM64, IOS_SIMULATOR_ARM64))
                    }

                    getCommonizerDependencies("macosMain").assertEmpty()
                    getCommonizerDependencies("macosTest").assertEmpty()
                    getCommonizerDependencies("iosX64Main").assertEmpty()
                    getCommonizerDependencies("iosX64Test").assertEmpty()
                    getCommonizerDependencies("iosArm64Main").assertEmpty()
                    getCommonizerDependencies("iosArm64Test").assertEmpty()
                    getCommonizerDependencies("iosSimulatorArm64Main").assertEmpty()
                    getCommonizerDependencies("iosSimulatorArm64Test").assertEmpty()
                }

                getCommonizerDependencies("windowsX64Main").assertEmpty()
                getCommonizerDependencies("windowsX64Test").assertEmpty()
            }

            build(":assemble", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                assertTestSourceSetsDependingOnMainParameter()
                assertTasksUpToDate(":commonizeNativeDistribution")
                assertOutputContains("Native Distribution Commonization: Cache hit")
            }

            build(":compileNativeMainKotlinMetadata", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                assertTestSourceSetsDependingOnMainParameter()
            }

            build(":compileUnixMainKotlinMetadata", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                assertTestSourceSetsDependingOnMainParameter()
            }

            build(":compileLinuxMainKotlinMetadata", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                assertTestSourceSetsDependingOnMainParameter()
            }

            if (isMac) {
                build(":compileAppleMainKotlinMetadata", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                    assertTestSourceSetsDependingOnMainParameter()
                }

                build(":compileIosMainKotlinMetadata", buildOptions = testSourceSetsDependingOnMainParameterOption) {
                    assertTestSourceSetsDependingOnMainParameter()
                }
            }
        }
    }

    private fun TestProject.configureCommonizerTargets() {
        buildGradleKts.replaceText("<targetA>", CommonizableTargets.targetA.value)
        buildGradleKts.replaceText("<targetB>", CommonizableTargets.targetB.value)
    }

    private fun BuildResult.assertNativeDistributionCommonizationCacheHit() {
        assertOutputContains("Native Distribution Commonization: Cache hit")
    }
}

private data class TargetSubstitution(val value: String) {
    override fun toString(): String = value
}

private object CommonizableTargets {
    private val os = OperatingSystem.current()

    val targetA = when {
        os.isMacOsX -> TargetSubstitution("macosArm64")
        os.isLinux -> TargetSubstitution("linuxX64")
        os.isWindows -> TargetSubstitution("mingwX64")
        else -> fail("Unsupported os: ${os.name}")
    }

    val targetB = when {
        os.isMacOsX -> TargetSubstitution("linuxX64")
        os.isLinux -> TargetSubstitution("linuxArm64")
        os.isWindows -> TargetSubstitution("linuxX64")
        else -> fail("Unsupported os: ${os.name}")
    }
}
