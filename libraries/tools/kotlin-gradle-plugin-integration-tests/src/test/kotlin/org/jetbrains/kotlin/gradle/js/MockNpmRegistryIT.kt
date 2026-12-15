/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.js

import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.targets.js.nodejs.JsPlatformDisambiguator
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask.Companion.KOTLIN_JS_STORE
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask.Companion.STORE_PACKAGE_LOCK_BASE_NAME
import org.jetbrains.kotlin.gradle.targets.js.npm.fromSrcPackageJson
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin.Companion.STORE_YARN_LOCK_BASE_NAME
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testing.npm.MockNpmRegistry
import org.jetbrains.kotlin.gradle.testing.npm.UseMockNpmRegistry
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.deleteRecursively
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@DisplayName("npm install from a mock npm registry")
class NpmMockNpmRegistryIT : MockNpmRegistryIT() {
    override val yarn: Boolean get() = false
    override val storeLockBaseName: String get() = STORE_PACKAGE_LOCK_BASE_NAME
}

@DisplayName("yarn install from a mock npm registry")
class YarnMockNpmRegistryIT : MockNpmRegistryIT() {
    override val yarn: Boolean get() = true
    override val storeLockBaseName: String get() = STORE_YARN_LOCK_BASE_NAME
}

/**
 * Checks that `kotlinNpmInstall` can install npm dependencies from a [MockNpmRegistry],
 * including keeping a version pinned by a stored lockfile.
 */
@JsGradlePluginTests
@MustRunOnChangesInGradle
@UseMockNpmRegistry
abstract class MockNpmRegistryIT : KGPBaseTest() {

    abstract val yarn: Boolean

    abstract val storeLockBaseName: String

    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.copy(
            jsOptions = super.defaultBuildOptions.jsOptions?.copy(yarn = yarn),
        ).disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    private val storeLockTask: String
        get() = ":" + JsPlatformDisambiguator.extensionName(storeLockBaseName)

    @DisplayName("npm dependencies are installed from the mock registry")
    @GradleTest
    fun testInstallFromMockRegistry(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishIsEven("1.0.0")

        jsProjectDependingOnIsEven(gradleVersion, registry) {
            build(":kotlinNpmInstall") {
                assertEquals("1.0.0", installedVersion("is-even"))
                assertEquals("1.0.0", installedVersion("is-odd"))
                assertTrue("/is-even/-/is-even-1.0.0.tgz" in registry.requests, "requests: ${registry.requests}")
                assertTrue("/is-odd/-/is-odd-1.0.0.tgz" in registry.requests, "requests: ${registry.requests}")
                assertTrue(registry.requests.all { it.startsWith("/") }, "requests to other hosts: ${registry.requests}")
            }
        }
    }

    @DisplayName("a version pinned by the stored lockfile is kept when a newer matching version is published")
    @GradleTest
    fun testStoredPackageLockKeepsPinnedVersion(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishIsEven("1.0.0")

        jsProjectDependingOnIsEven(gradleVersion, registry) {
            build(":kotlinNpmInstall", storeLockTask) {
                assertEquals("1.0.0", installedVersion("is-even"))
            }

            registry.publishIsEven("1.1.0")
            projectPath.resolve("build/js").deleteRecursively()

            build(":kotlinNpmInstall", storeLockTask) {
                assertTasksExecuted(":kotlinNpmInstall")
                assertEquals("1.0.0", installedVersion("is-even"))
                assertTrue("/is-even/-/is-even-1.1.0.tgz" !in registry.requests, "requests: ${registry.requests}")
            }
        }
    }

    @DisplayName("control: without a stored lockfile, the newest matching version is installed")
    @GradleTest
    fun testWithoutStoredPackageLockNewestVersionIsInstalled(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishIsEven("1.0.0")

        jsProjectDependingOnIsEven(gradleVersion, registry) {
            build(":kotlinNpmInstall", storeLockTask) {
                assertEquals("1.0.0", installedVersion("is-even"))
            }

            registry.publishIsEven("1.1.0")
            projectPath.resolve("build/js").deleteRecursively()
            projectPath.resolve(KOTLIN_JS_STORE).deleteRecursively()

            build(":kotlinNpmInstall", storeLockTask) {
                assertTasksExecuted(":kotlinNpmInstall")
                assertEquals("1.1.0", installedVersion("is-even"))
            }
        }
    }

    @DisplayName("an unknown npm package fails the installation")
    @GradleTest
    fun testUnknownPackageFails(gradleVersion: GradleVersion, registry: MockNpmRegistry) {
        registry.publishKgpToolingStubs()

        jsProject(gradleVersion, registry, npmDependency = UNKNOWN_PACKAGE to "1.0.0") {
            buildAndFail(":kotlinNpmInstall") {
                assertTasksFailed(":kotlinNpmInstall")
                assertTrue("/$UNKNOWN_PACKAGE" in registry.requests, "requests: ${registry.requests}")
            }
        }
    }

    private fun jsProjectDependingOnIsEven(
        gradleVersion: GradleVersion,
        registry: MockNpmRegistry,
        test: TestProject.() -> Unit,
    ) {
        jsProject(gradleVersion, registry, npmDependency = "is-even" to "^1.0.0", test)
    }

    private fun jsProject(
        gradleVersion: GradleVersion,
        registry: MockNpmRegistry,
        npmDependency: Pair<String, String>,
        test: TestProject.() -> Unit,
    ) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            val (name, version) = npmDependency
            buildScriptInjection {
                kotlinMultiplatform.apply {
                    js { nodejs() }
                    sourceSets.getByName("jsMain").dependencies {
                        implementation(npm(name, version))
                    }
                }
            }
            useMockNpmRegistry(registry)
            test()
        }
    }

    private companion object {
        const val UNKNOWN_PACKAGE = "kotlin-shared-npm-project-unknown-package-kt-91655"

        /** Publishes [version] of `is-even` with the `is-odd` it depends on, and the tooling of KGP. */
        private fun MockNpmRegistry.publishIsEven(version: String) {
            publishKgpToolingStubs()
            publish("is-odd", "1.0.0")
            publish("is-even", version, dependencies = mapOf("is-odd" to "^1.0.0"))
        }

        private fun TestProject.installedVersion(packageName: String): String? =
            fromSrcPackageJson(projectPath.resolve("build/js/node_modules/$packageName/package.json").toFile())?.version

    }
}
