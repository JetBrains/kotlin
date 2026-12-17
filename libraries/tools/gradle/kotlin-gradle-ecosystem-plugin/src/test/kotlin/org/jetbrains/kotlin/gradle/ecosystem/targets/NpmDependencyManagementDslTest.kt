/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    ExperimentalNpmDependencyManagementDsl::class,
    ExperimentalKotlinGradlePluginApi::class,
    ExperimentalWasmDsl::class,
    DelicateKotlinGradlePluginApi::class,
    ExperimentalNodeJsToolchainDsl::class,
    InternalKotlinGradlePluginApi::class,
)

package org.jetbrains.kotlin.gradle.ecosystem.targets

import org.jetbrains.kotlin.gradle.*
import org.jetbrains.kotlin.gradle.ecosystem.util.applyKotlinEcosystemPlugin
import org.jetbrains.kotlin.gradle.ecosystem.util.kotlin
import org.jetbrains.kotlin.gradle.ecosystem.util.mockGradleSettings
import org.junit.jupiter.api.DynamicContainer
import org.junit.jupiter.api.DynamicContainer.dynamicContainer
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The settings DSL holds only the values the user sets.
 * The defaults are defined by `KotlinSharedNpmProjectPlugin`, and a value in the settings DSL would override them.
 */
class NpmDependencyManagementDslTest {

    @TestFactory
    fun `settings DSL has no default values`(): List<DynamicContainer> {
        val settings = mockGradleSettings()
        settings.applyKotlinEcosystemPlugin()

        val npmDependencyManagements = listOf(
            settings.kotlin.js.npmDependencyManagement,
            settings.kotlin.wasmJs.npmDependencyManagement,
        )

        return npmDependencyManagements.map { dsl ->
            dynamicContainer(
                "${dsl::class.simpleName}",
                listOf(
                    dynamicTest("ignoreScripts") {
                        assertNull(dsl.ignoreScripts.orNull)
                    },
                    dynamicTest("sharedNpmDependenciesMode") {
                        assertNull(dsl.sharedNpmDependenciesMode.orNull)
                    },
                    dynamicTest("nodeJsVersionForDependencyResolution") {
                        assertNull(dsl.nodeJsVersionForDependencyResolution.orNull)
                    },
                    dynamicTest("overrides are empty") {
                        // A MapProperty without a value is an empty map.
                        assertEquals(emptyMap(), dsl.overrides.versions.orNull)
                    },
                    dynamicTest("lockFile.directory") {
                        assertNull(dsl.lockFile.directory.orNull)
                    },
                    dynamicTest("lockFile.mismatchReport") {
                        assertNull(dsl.lockFile.mismatchReport.orNull)
                    },
                    dynamicTest("lockFile.reportNewLockFile") {
                        assertNull(dsl.lockFile.reportNewLockFile.orNull)
                    },
                    dynamicTest("lockFile.autoReplace") {
                        assertNull(dsl.lockFile.autoReplace.orNull)
                    },
                ),
            )
        }
    }
}
