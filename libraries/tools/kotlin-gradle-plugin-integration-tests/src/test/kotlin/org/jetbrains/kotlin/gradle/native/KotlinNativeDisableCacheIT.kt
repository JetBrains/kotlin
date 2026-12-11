/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.native

import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.util.replaceText
import org.jetbrains.kotlin.gradle.utils.lowerCamelCaseName
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInNative
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import java.net.URI

@DisplayName("Kotlin/Native disable cache tests")
@NativeGradlePluginTests
@MustRunOnChangesInGradle
internal class KotlinNativeDisableCacheIT : KGPBaseTest() {

    @GradleTest
    @OsCondition(supportedOn = [OS.MAC, OS.LINUX], enabledOnCI = [OS.LINUX])
    fun testNativeCacheDisabledDiagnostic(
        gradleVersion: GradleVersion,
    ) {
        val isMac = HostManager.hostIsMac
        setupNativeCacheTest(
            gradleVersion,
            pinKotlinNativeVersion = true,
            targetProvider = { if (isMac) macosArm64() else linuxX64() }
        ) {
            val taskName = getDebugStaticTaskName(if (isMac) "macosArm64" else "linuxX64")

            build(taskName) {
                assertHasDiagnostic(KotlinToolingDiagnostics.NativeCacheDisabledDiagnostic)
                assertNoDiagnostic(KotlinToolingDiagnostics.NativeCacheRedundantDiagnostic)
            }
        }
    }

    @GradleTest
    @OsCondition(supportedOn = [OS.MAC, OS.LINUX, OS.WINDOWS], enabledOnCI = [OS.LINUX, OS.WINDOWS])
    fun testNativeCacheRedundantDiagnostic(
        gradleVersion: GradleVersion,
    ) {
        setupNativeCacheTest(
            gradleVersion,
            targetProvider = { mingwX64() }
        ) {
            val taskName = getDebugStaticTaskName("mingwX64")

            // Caching is not supported for this target on this host, making the disable call redundant.
            build(taskName) {
                assertNoDiagnostic(KotlinToolingDiagnostics.NativeCacheDisabledDiagnostic)
                assertHasDiagnostic(KotlinToolingDiagnostics.NativeCacheRedundantDiagnostic)
            }
        }
    }

    @TestMetadata("native-simple-project")
    @GradleTest
    @OsCondition(supportedOn = [OS.MAC, OS.LINUX], enabledOnCI = [OS.LINUX])
    // KT-83353 DisableNativeCache breaks up-to-date checks for non-cacheable K/N targets
    fun testDisableNativeCacheDoesNotBreakUpToDateCheckForNonCacheableTargets(
        gradleVersion: GradleVersion
    ) {
        nativeProject("native-simple-project", gradleVersion) {
            val target = """
                |kotlin {
                |    mingwX64 {
                |        binaries.staticLib()
                |    }
                |}
                """.trimMargin()

            buildGradleKts.append(target)

            val taskName = ":linkDebugStaticMingwX64"

            build(taskName) {
                assertTasksExecuted(taskName)
            }

            build(taskName) {
                assertTasksUpToDate(taskName)
            }

            // Now disable caching for the target
            buildGradleKts.replaceText(
                target,
                """
                |kotlin {
                |    mingwX64 {
                |        binaries.staticLib {
                |            @OptIn(org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeCacheApi::class)
                |            disableNativeCache(
                |              org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion.$latestDisableCacheInKotlinVersionName,
                |              "Disabled for integration testing"
                |            )
                |        }
                |    }
                |}
                """.trimMargin()
            )

            build(taskName) {
                assertTasksUpToDate(taskName)
            }
        }
    }

    @TestMetadata("native-simple-project")
    @GradleTest
    @OsCondition(supportedOn = [OS.MAC, OS.LINUX, OS.WINDOWS], enabledOnCI = [OS.LINUX, OS.WINDOWS])
    fun testDisableNativeCacheWithoutOptInShowsActionableError(
        gradleVersion: GradleVersion,
    ) {
        nativeProject("native-simple-project", gradleVersion) {
            buildGradleKts.append(
                """
                |kotlin {
                |    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget> {
                |        binaries.all {
                |            disableNativeCache(
                |              org.jetbrains.kotlin.gradle.plugin.mpp.DisableCacheInKotlinVersion.$latestDisableCacheInKotlinVersionName,
                |              "Disabled for integration testing"
                |            )
                |        }
                |    }
                |}
                """.trimMargin()
            )

            buildAndFail("help") {
                assertOutputContains("This API requires opt-in.")
                assertOutputContains("@OptIn(KotlinNativeCacheApi::class)")
            }
        }
    }
}

@MustRunOnChangesInNative
internal class KotlinNativeDisableCacheUnsupportedHostIT : KGPDaemonsBaseTest() {

    /**
     * Defines the parameters for a Linux Arm64 host environment.
     * These parameters are used to specify the operating system name and architecture.
     */
    private val linuxArm64HostParameters = listOf("-Dos.name=Linux", "-Dos.arch=aarch64")

    @GradleTest
    @OsCondition(supportedOn = [OS.MAC, OS.LINUX], enabledOnCI = [OS.LINUX])
    fun testNoNativeCacheDiagnosticsOnUnsupportedHost(
        gradleVersion: GradleVersion,
    ) {
        val isMac = HostManager.hostIsMac
        setupNativeCacheTest(
            gradleVersion,
            targetProvider = { if (isMac) macosArm64() else linuxX64() }
        ) {
            val taskName = getDebugStaticTaskName(if (isMac) "macosArm64" else "linuxX64")

            // Simulate a host (Linux Arm64) that cannot build the defined target.
            // result: The link task is NOT registered.
            val args = listOf(taskName) + linuxArm64HostParameters

            build(*args.toTypedArray()) {
                // Confirm that the host mismatch was detected
                assertHasDiagnostic(KotlinToolingDiagnostics.NativeHostNotSupportedError)

                // Confirm that link task is skipped
                assertTasksSkipped(taskName)

                // Since diagnostics are emitted during Task Execution, and the task
                // was never found/executed, we expect NO diagnostics to be present.
                assertNoDiagnostic(KotlinToolingDiagnostics.NativeCacheDisabledDiagnostic)
                assertNoDiagnostic(KotlinToolingDiagnostics.NativeCacheRedundantDiagnostic)
            }
        }
    }
}

private fun getDebugStaticTaskName(targetName: String) = lowerCamelCaseName(
    ":linkDebugStatic",
    targetName
)

/**
 * The newest constant of [DisableCacheInKotlinVersion], resolved reflectively.
 *
 * The generated constants follow a rolling cycle where N-1 is deprecated, N-2 is a deprecation error and N-3 is dropped, so a literal
 * constant makes this test fail to compile on every Kotlin version bump. The newest one is always available and never deprecated.
 */
@OptIn(KotlinNativeCacheApi::class)
private fun latestDisableCacheInKotlinVersion(): DisableCacheInKotlinVersion =
    DisableCacheInKotlinVersion::class.java.declaredClasses
        .mapNotNull { nested -> nested.fields.singleOrNull { it.name == "INSTANCE" }?.get(null) }
        .filterIsInstance<DisableCacheInKotlinVersion>()
        .maxOrNull() ?: error("No DisableCacheInKotlinVersion constants found")

/** Name of [latestDisableCacheInKotlinVersion] as it has to be spelled in a build script, for example ``2_5_0``. */
@OptIn(KotlinNativeCacheApi::class)
private val latestDisableCacheInKotlinVersionName: String
    get() = latestDisableCacheInKotlinVersion().let { "`${it.major}_${it.minor}_${it.patch}`" }

@OptIn(KotlinNativeCacheApi::class)
private fun KGPBaseTest.setupNativeCacheTest(
    gradleVersion: GradleVersion,
    pinKotlinNativeVersion: Boolean = false,
    targetProvider: KotlinMultiplatformExtension.() -> KotlinNativeTarget,
    testBlock: TestProject.() -> Unit
) {
    val disableCacheVersion = disableCacheVersionForKotlinNativeUnderTest(pinKotlinNativeVersion)
    // Only the constant may be captured by the injected build script: the injection framework
    // serializes the captured references, and DisableCacheVersionChoice is not Serializable.
    val disableCacheConstant = disableCacheVersion.constant
    project(
        "empty",
        gradleVersion,
        buildOptions = defaultBuildOptions.copy(
            nativeOptions = disableCacheVersion.nativeOptions ?: defaultBuildOptions.nativeOptions
        )
    ) {
        plugins {
            kotlin("multiplatform")
        }
        buildScriptInjection {
            project.applyMultiplatform {
                val target = targetProvider()

                target.binaries.staticLib {
                    disableNativeCache(
                        disableCacheConstant,
                        "Disabled for integration testing",
                        URI("https://kotlinlang.org")
                    )
                }
                sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
            }
        }
        testBlock()
    }
}

@OptIn(KotlinNativeCacheApi::class)
private data class DisableCacheVersionChoice(
    val constant: DisableCacheInKotlinVersion,
    val nativeOptions: BuildOptions.NativeOptions?,
)

/**
 * Picks a [DisableCacheInKotlinVersion] constant that disables the cache for the Kotlin/Native version
 * the test build runs with, so that [KotlinToolingDiagnostics.NativeCacheDisabledDiagnostic] is reported.
 *
 * A constant covers only its release and the bug-fix releases of it, e.g. `2_5_0` covers 2.5.0..2.5.19
 * (see `DisableNativeCacheSettings.appliesTo`), and constants exist only for released versions. The K/N
 * version the test suite runs with may not be covered by any constant, e.g. an unreleased `2.5.20-dev`
 * snapshot between the `2_5_0` and `2_6_0` constants. When [pinKotlinNativeVersion] is set and no
 * constant covers the suite's version, the test build is pinned to the newest released K/N version
 * that a constant covers, which the regular K/N distribution repositories provide.
 */
@OptIn(KotlinNativeCacheApi::class)
private fun disableCacheVersionForKotlinNativeUnderTest(pinKotlinNativeVersion: Boolean): DisableCacheVersionChoice {
    val constants = DisableCacheInKotlinVersion::class.java.declaredClasses
        .mapNotNull { nested -> nested.fields.singleOrNull { it.name == "INSTANCE" }?.get(null) }
        .filterIsInstance<DisableCacheInKotlinVersion>()
    val newestConstant = constants.maxOrNull() ?: error("No DisableCacheInKotlinVersion constants found")

    val kotlinNativeVersion = System.getProperty("kotlinNativeVersion")?.let(::KotlinToolingVersion)
    if (kotlinNativeVersion != null) {
        constants.filter { it.covers(kotlinNativeVersion) }.maxOrNull()?.let {
            return DisableCacheVersionChoice(it, null)
        }

        constants.filter { it.toKotlinToolingVersion() <= kotlinNativeVersion }.maxOrNull()?.let {
            return DisableCacheVersionChoice(
                it,
                if (pinKotlinNativeVersion) {
                    BuildOptions.NativeOptions(version = "${it.major}.${it.minor}.${it.patch}")
                } else {
                    null
                },
            )
        }
    }

    // The K/N version of the test build is unknown here; as before, rely on it matching the newest constant.
    return DisableCacheVersionChoice(newestConstant, null)
}

@OptIn(KotlinNativeCacheApi::class)
private fun DisableCacheInKotlinVersion.toKotlinToolingVersion(): KotlinToolingVersion =
    KotlinToolingVersion(major, minor, patch, null)

/** Same matching as `DisableNativeCacheSettings.appliesTo`, which is internal to the plugin. */
@OptIn(KotlinNativeCacheApi::class)
private fun DisableCacheInKotlinVersion.covers(version: KotlinToolingVersion): Boolean =
    major == version.major && minor == version.minor && patch / 20 == version.patch / 20
