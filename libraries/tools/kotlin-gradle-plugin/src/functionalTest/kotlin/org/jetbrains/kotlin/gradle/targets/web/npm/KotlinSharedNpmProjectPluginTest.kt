/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNpmDependencyManagementDsl::class)

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.reflect.full.memberProperties

class KotlinSharedNpmProjectPluginTest {

    @Test
    fun `describe NpmDependencyManagementDsl`() {
        // TODO use reflection to check if data is
        NpmDependencyManagementDsl::class.memberProperties
            .map { it.name }
    }

    companion object {
        private fun NpmDependencyManagementDsl.describe() {
            buildString {
                appendLine("ignoreScripts = ${ignoreScripts.orNull}")

            }
        }
        private fun org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl.OverridesDsl.describe() {
            buildString {
                appendLine("ignoreScripts = ${ignoreScripts.orNull}")

            }
        }
        private fun org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl.LockFileDsl.describe() {
            buildString {
                appendLine("ignoreScripts = ${ignoreScripts.orNull}")

            }
        }
    }
}
