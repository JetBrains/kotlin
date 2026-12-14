/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.JavaVersion
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.dsl.KotlinGradlePluginDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.internals.MINIMALLY_SUPPORTED_GRADLE_VERSION
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.GradleTestVersions
import org.jetbrains.kotlin.gradle.testbase.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.GradleWithJdkTest
import org.jetbrains.kotlin.gradle.testbase.JdkVersions
import org.jetbrains.kotlin.gradle.testbase.JvmGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.TestVersions
import org.jetbrains.kotlin.gradle.testbase.addKgpToBuildScriptCompilationClasspath
import org.jetbrains.kotlin.gradle.testbase.assertOutputContains
import org.jetbrains.kotlin.gradle.testbase.assertOutputDoesNotContain
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.buildAndFail
import org.jetbrains.kotlin.gradle.testbase.buildScriptInjection
import org.jetbrains.kotlin.gradle.testbase.buildScriptReturn
import org.jetbrains.kotlin.gradle.testbase.plugins
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.utils.setInvisibleIfSupported
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.DisplayName
import java.io.File
import java.lang.reflect.InvocationTargetException
import kotlin.io.path.pathString
import kotlin.test.Test
import kotlin.test.assertEquals

@DisplayName("Tests on compatibility with various Gradle versions")
@JvmGradlePluginTests
@MustRunOnChangesInGradle
class GradleCompatibilityIT : KGPBaseTest() {
    @TestMetadata("kotlinProject")
    @DisplayName("Proper Gradle plugin variant is used")
    @GradleTestVersions(
        additionalVersions = [
            TestVersions.Gradle.G_9_5,
        ],
    )
    @GradleTest
    fun properPluginVariantIsUsed(gradleVersion: GradleVersion) {
        project("kotlinProject", gradleVersion) {
            build("help") {
                val expectedVariant = when (gradleVersion) {
                    GradleVersion.version(TestVersions.Gradle.G_9_9) -> "gradle99"
                    GradleVersion.version(TestVersions.Gradle.G_9_8) -> "gradle96"
                    GradleVersion.version(TestVersions.Gradle.G_9_7) -> "gradle96"
                    GradleVersion.version(TestVersions.Gradle.G_9_6) -> "gradle96"
                    GradleVersion.version(TestVersions.Gradle.G_9_5) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_9_4) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_9_3) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_9_2) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_9_1) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_9_0) -> "gradle813"
                    GradleVersion.version(TestVersions.Gradle.G_8_14) -> "gradle813"
                    else -> "main"
                }

                assertOutputContains("Using Kotlin Gradle Plugin $expectedVariant variant")
            }
        }
    }

    @TestMetadata("kotlinProject")
    @DisplayName("Proper message is produced on an incompatible Gradle version")
    @GradleTestVersions(
        minVersion = TestVersions.Gradle.MIN_UNSUPPORTED_VERSION_TO_CHECK,
        maxVersion = TestVersions.Gradle.MIN_UNSUPPORTED_VERSION_TO_CHECK,
    )
    @JdkVersions(versions = [JavaVersion.VERSION_11], compatibleWithGradle = false) // disable the check as it's an unsupported version
    @GradleWithJdkTest
    fun testIncompatibleGradleVersion(gradleVersion: GradleVersion, providedJdk: JdkVersions.ProvidedJdk) {
        project("kotlinProject", gradleVersion, buildJdk = providedJdk.location) {
            buildAndFail("help") {
                // assertHasDiagnostic does not work as proper diagnostic reporting may fail on unsupported Gradle versions
                assertOutputContains("The applied Kotlin Gradle is not compatible with the used Gradle version")
                assertOutputContains("Please update the Gradle version to at least Gradle ${MINIMALLY_SUPPORTED_GRADLE_VERSION}")
            }
        }
    }

    @DisplayName("KT-78785: build script resolves Gradle version specific jars")
    @Disabled("KT-86040: re-enable once max supported version in tests bumped to 9.6.0")
    @Test
    fun buildScriptResolvesGradleVersionSpecificJars() {
        fun resolveKgpJars(gradleVersion: GradleVersion): List<File> {
            return project("empty", gradleVersion) {
                plugins {
                    kotlin("jvm")
                }
            }.buildScriptReturn {
                listOf(
                    KotlinMultiplatformExtension::class.java.protectionDomain.codeSource.location,
                    KotlinGradlePluginDsl::class.java.protectionDomain.codeSource.location,
                ).map { File(it.toURI()) }
            }.buildAndReturn()
        }

        val maximumGradleVariantArtifactSuffix = System.getProperty("kotlin.gradle.maximumSupportedGradleVariant.artifactSuffix")
        val resolvedJars = mapOf(
            TestVersions.Gradle.MIN_SUPPORTED to resolveKgpJars(
                gradleVersion = GradleVersion.version(TestVersions.Gradle.MIN_SUPPORTED)
            ),
            // This test relies on TestVersions.Gradle.MAX_SUPPORTED being >= maximumGradleVariantArtifactSuffix
            TestVersions.Gradle.MAX_SUPPORTED to resolveKgpJars(
                gradleVersion = GradleVersion.version(TestVersions.Gradle.MAX_SUPPORTED)
            ),
        ).mapValues {
            it.value.map {
                it.toPath().toList().last().pathString
            }
        }

        assertEquals(
            mapOf(
                TestVersions.Gradle.MIN_SUPPORTED to listOf(
                    "kotlin-gradle-plugin-${defaultBuildOptions.kotlinVersion}.jar",
                    "kotlin-gradle-plugin-api-${defaultBuildOptions.kotlinVersion}.jar",
                ),
                TestVersions.Gradle.MAX_SUPPORTED to listOf(
                    "kotlin-gradle-plugin-${defaultBuildOptions.kotlinVersion}-${maximumGradleVariantArtifactSuffix}.jar",
                    "kotlin-gradle-plugin-api-${defaultBuildOptions.kotlinVersion}-${maximumGradleVariantArtifactSuffix}.jar",
                ),
            ),
            resolvedJars,
        )
    }

    @DisplayName("KT-92733: kotlinx-serialization embedded into KGP parses deeply nested JSON")
    @GradleTestVersions(
        minVersion = TestVersions.Gradle.MIN_SUPPORTED,
        maxVersion = TestVersions.Gradle.MIN_SUPPORTED,
    )
    @GradleTest
    fun embeddedKotlinxSerializationParsesDeeplyNestedJson(gradleVersion: GradleVersion) {
        // Above 200 nested objects the parser calls `SpillingKt`, which is missing in the stdlib bundled with Gradle 8.14.
        // The default nesting limit is 400.
        val depths = listOf(200, 201, 400)

        val results = project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }
        }.buildScriptReturn {
            // kotlinx-serialization is relocated in the published KGP jar
            val jsonClass = KotlinGradlePluginDsl::class.java.classLoader.loadClass("org.jetbrains.kotlin.gradle.internal.json.Json")
            val json = jsonClass.getField("Default").get(null)
            val parse = jsonClass.getMethod("parseToJsonElement", String::class.java)
            depths.map { depth ->
                try {
                    parse.invoke(json, "{\"a\":".repeat(depth) + "1" + "}".repeat(depth))
                    "$depth: parsed"
                } catch (e: InvocationTargetException) {
                    "$depth: ${e.targetException}"
                }
            }
        }.buildAndReturn()

        assertEquals(depths.map { "$it: parsed" }, results)
    }

    @DisplayName("KT-78754: Configuration.isVisible is not set on Gradle 9+")
    @GradleTestVersions(
        additionalVersions = [TestVersions.Gradle.G_9_0, TestVersions.Gradle.G_9_1, TestVersions.Gradle.G_9_2],
    )
    @GradleTest
    fun testSetInvisibleIfSupported(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            addKgpToBuildScriptCompilationClasspath()

            buildScriptInjection {
                // Apply base plugin for outgoingVariants task
                project.plugins.apply("base")

                // Create a task that produces an artifact
                val invisibleDataTask = project.tasks.register("invisibleDataTask") { task ->
                    val outputFile = task.temporaryDir.resolve("invisibleData.txt")
                    task.outputs.file(outputFile)
                    task.doLast {
                        outputFile.writeText("test content")
                    }
                }

                // Create an invisible configuration with that artifact
                project.configurations.create("invisibleConfiguration").apply {
                    setInvisibleIfSupported()
                    outgoing.artifact(invisibleDataTask)
                }
            }

            build("outgoingVariants") {
                // The artifact should not appear in outgoingVariants when configuration is invisible
                assertOutputDoesNotContain("invisibleData.txt")
            }
        }
    }
}
