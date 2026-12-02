/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.BuildOptions.ConfigurationCacheProblems
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS

// This test is a JS test
// but, as it is the only one to required to run on MacOS
// we are running this test as a part of Native tests
// This allows us to keep CI configuration simpler.
@OsCondition(supportedOn = [OS.LINUX, OS.MAC, OS.WINDOWS], enabledOnCI = [OS.LINUX, OS.MAC, OS.WINDOWS])
@NativeGradlePluginTests
@MustRunOnChangesInGradle
class JsSetupConfigurationCacheIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
        get() = super.defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    // TODO KT-92241: install from MockNpmRegistry instead of the real npm registry, once the mock can publish
    //  the browser tooling locked in kotlin-npm-tooling/package-lock.json, for example karma's dependency @colors/colors.
    //  publishKgpToolingStubs publishes only the top-level tooling packages.
    // hack to be run on Mac m*
    @DisplayName("Check Node.JS setup on different platforms")
    @GradleTest
    @TestMetadata("kotlin-js-browser-project")
    fun checkNodeJsSetup(gradleVersion: GradleVersion) {
        project(
            "kotlin-js-browser-project",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                jsOptions = defaultBuildOptions.jsOptions?.copy(
                    yarn = false
                )
            )
        ) {
            checkNodeJsSetup("kotlinUpgradePackageLock")
        }
    }

    // TODO KT-92241: install from MockNpmRegistry instead of the real npm registry, once publishKgpToolingStubs handles karma, whose NpmVersions version is a GitHub reference.
    // hack to be run on Mac m*
    @DisplayName("Check Node.JS setup on different platforms with Yarn")
    @GradleTest
    @TestMetadata("kotlin-js-browser-project")
    fun checkNodeJsSetupYarn(gradleVersion: GradleVersion) {
        project(
            "kotlin-js-browser-project",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(
                jsOptions = defaultBuildOptions.jsOptions?.copy(
                    yarn = true
                )
            )
        ) {
            checkNodeJsSetup("kotlinUpgradeYarnLock")
        }
    }

    private fun TestProject.checkNodeJsSetup(
        upgradeTask: String
    ) {
        build(upgradeTask) {
            assertTasksExecuted(":$upgradeTask")
            assertConfigurationCacheStored()
        }

        build(upgradeTask) {
            assertTasksUpToDate(":$upgradeTask")
            assertConfigurationCacheReused()
        }
    }
}
