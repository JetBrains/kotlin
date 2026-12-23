/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.OtherGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.writeText
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OtherGradlePluginTests
@MustRunOnChangesInGradle
@DisplayName("Gradle properties guard")
class GradlePropertiesGuardIT : KGPBaseTest() {

    @DisplayName("Full-file overwrite of gradle.properties fails the build")
    @GradleTest
    fun gradlePropertiesOverwriteFailsFast(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            gradleProperties.writeText("kotlin.incremental=true")

            val error = assertFailsWith<AssertionError> { build("help") }
            assertTrue("cacheRedirectorEnabled" in error.message.toString())
        }
    }
}
