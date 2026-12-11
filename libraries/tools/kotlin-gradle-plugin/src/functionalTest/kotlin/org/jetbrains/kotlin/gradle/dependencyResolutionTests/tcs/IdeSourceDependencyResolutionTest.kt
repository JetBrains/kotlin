/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("DuplicatedCode")

package org.jetbrains.kotlin.gradle.dependencyResolutionTests.tcs

import org.jetbrains.kotlin.gradle.util.mockGenerateProjectStructureMetadataTaskOutputs
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinSourceDependency.Type.Regular
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.*
import org.jetbrains.kotlin.gradle.util.*
import kotlin.test.Test

class IdeSourceDependencyResolutionTest {
    @Test
    fun `test - multiplatform to multiplatform - sample 0`() {
        val root = buildProject()

        val producer = buildProject({ withParent(root).withName("producer") }) {
            enableDefaultStdlibDependency(false)
            applyMultiplatformPlugin()

            multiplatformExtension.apply {
                applyDefaultHierarchyTemplate()
                linuxX64()
                linuxArm64()
                jvm()
            }
        }

        val consumer = buildProject({ withParent(root).withName("consumer") }) {
            enableDefaultStdlibDependency(false)
            applyMultiplatformPlugin()

            multiplatformExtension.apply {
                applyDefaultHierarchyTemplate()
                linuxX64()
                linuxArm64()
                jvm()

                sourceSets.getByName("commonMain").dependencies {
                    implementation(project(":producer"))
                }
            }
        }

        root.evaluate()
        producer.evaluate()
        consumer.evaluate()

        producer.mockGenerateProjectStructureMetadataTaskOutputs()

        consumer.resolveProjectDependencies("commonMain").assertMatches(
            regularSourceDependency(":producer/commonMain")
        )

        consumer.resolveProjectDependencies("nativeMain").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/nativeMain"),
            regularSourceDependency(":producer/linuxMain"),
            dependsOnDependency(":consumer/commonMain"),
        )

        consumer.resolveProjectDependencies("nativeTest").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/nativeMain"),
            regularSourceDependency(":producer/linuxMain"),
            friendSourceDependency(":consumer/commonMain"),
            friendSourceDependency(":consumer/nativeMain"),
            friendSourceDependency(":consumer/linuxMain"),
            dependsOnDependency(":consumer/commonTest"),
        )

        consumer.resolveProjectDependencies("linuxMain").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/nativeMain"),
            regularSourceDependency(":producer/linuxMain"),
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/nativeMain"),
        )

        consumer.resolveProjectDependencies("linuxTest").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/nativeMain"),
            regularSourceDependency(":producer/linuxMain"),
            friendSourceDependency(":consumer/commonMain"),
            friendSourceDependency(":consumer/nativeMain"),
            friendSourceDependency(":consumer/linuxMain"),
            dependsOnDependency(":consumer/commonTest"),
            dependsOnDependency(":consumer/nativeTest"),
        )

        consumer.resolveProjectDependencies("linuxX64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/nativeMain"),
            dependsOnDependency(":consumer/linuxMain"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxX64/main/klib/producer"))
        )

        consumer.resolveProjectDependencies("linuxX64Test").assertMatches(
            friendSourceDependency(":consumer/commonMain"),
            friendSourceDependency(":consumer/nativeMain"),
            friendSourceDependency(":consumer/linuxMain"),
            friendSourceDependency(":consumer/linuxX64Main"),
            dependsOnDependency(":consumer/commonTest"),
            dependsOnDependency(":consumer/nativeTest"),
            dependsOnDependency(":consumer/linuxTest"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxX64/main/klib/producer"))
        )

        consumer.resolveProjectDependencies("linuxArm64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/nativeMain"),
            dependsOnDependency(":consumer/linuxMain"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxArm64/main/klib/producer"))
        )

        consumer.resolveProjectDependencies("linuxArm64Test").assertMatches(
            friendSourceDependency(":consumer/commonMain"),
            friendSourceDependency(":consumer/nativeMain"),
            friendSourceDependency(":consumer/linuxMain"),
            friendSourceDependency(":consumer/linuxArm64Main"),
            dependsOnDependency(":consumer/commonTest"),
            dependsOnDependency(":consumer/nativeTest"),
            dependsOnDependency(":consumer/linuxTest"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxArm64/main/klib/producer"))
        )
    }

    @Test
    fun `test - multiplatform to multiplatform - sample 1 - jvmAndAndroid`() {
        assertAndroidSdkAvailable()
        val root = buildProject()

        fun Project.setup() {
            enableDefaultStdlibDependency(false)
            applyMultiplatformPlugin()
            androidLibrary { compileSdk = 33 }

            multiplatformExtension.apply {
                applyDefaultHierarchyTemplate()
                linuxX64()
                linuxArm64()
                jvm()
                @Suppress("DEPRECATION")
                androidTarget()

                sourceSets.getByName("commonMain").let { commonMain ->
                    sourceSets.create("jvmAndAndroidMain").let { jvmAndAndroidMain ->
                        jvmAndAndroidMain.dependsOn(commonMain)
                        sourceSets.getByName("jvmMain").dependsOn(jvmAndAndroidMain)
                        sourceSets.getByName("androidMain").dependsOn(jvmAndAndroidMain)
                    }
                }
            }
        }

        val producer = buildProject({ withParent(root).withName("producer") }, Project::setup)
        val consumer = buildProject({ withParent(root).withName("consumer") }, Project::setup)
        consumer.multiplatformExtension.sourceSets.getByName("commonMain").dependencies {
            implementation(project(":producer"))
        }

        root.evaluate()
        producer.evaluate()
        consumer.evaluate()

        producer.mockGenerateProjectStructureMetadataTaskOutputs()

        consumer.resolveProjectDependencies("jvmAndAndroidMain").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/jvmAndAndroidMain"),
            dependsOnDependency(":consumer/commonMain"),
        )
    }

    /**
     * Producer and consumer share the same hierarchy of overlapping intermediate source sets (diamonds).
     * `jvmAndLinuxMain`, `nativeSharedMain` and `x64Main` all depend on `commonMain`, and:
     * - `jvmMain` -> `jvmAndLinuxMain`
     * - `linuxArm64Main` -> `jvmAndLinuxMain`, `nativeSharedMain`
     * - `linuxX64Main` -> `jvmAndLinuxMain`, `nativeSharedMain`, `x64Main` (three dependsOn edges)
     * - `mingwX64Main` -> `nativeSharedMain`, `x64Main`
     *
     * The consumer declares its dependency on the producer from the intermediate `jvmAndLinuxMain`.
     */
    @Test
    fun `test - multiplatform to multiplatform - sample 2 - diamond hierarchies`() {
        val root = buildProject()

        fun Project.setup() {
            enableDefaultStdlibDependency(false)
            applyMultiplatformPlugin()

            multiplatformExtension.apply {
                jvm()
                linuxX64()
                linuxArm64()
                mingwX64()

                val commonMain = sourceSets.getByName("commonMain")
                val jvmAndLinuxMain = sourceSets.create("jvmAndLinuxMain") { it.dependsOn(commonMain) }
                val nativeSharedMain = sourceSets.create("nativeSharedMain") { it.dependsOn(commonMain) }
                val x64Main = sourceSets.create("x64Main") { it.dependsOn(commonMain) }

                sourceSets.getByName("jvmMain").dependsOn(jvmAndLinuxMain)
                sourceSets.getByName("linuxArm64Main").apply {
                    dependsOn(jvmAndLinuxMain)
                    dependsOn(nativeSharedMain)
                }
                sourceSets.getByName("linuxX64Main").apply {
                    dependsOn(jvmAndLinuxMain)
                    dependsOn(nativeSharedMain)
                    dependsOn(x64Main)
                }
                sourceSets.getByName("mingwX64Main").apply {
                    dependsOn(nativeSharedMain)
                    dependsOn(x64Main)
                }
            }
        }

        val producer = buildProject({ withParent(root).withName("producer") }, Project::setup)
        val consumer = buildProject({ withParent(root).withName("consumer") }, Project::setup)
        consumer.multiplatformExtension.sourceSets.getByName("jvmAndLinuxMain").dependencies {
            implementation(project(":producer"))
        }

        root.evaluate()
        producer.evaluate()
        consumer.evaluate()

        producer.mockGenerateProjectStructureMetadataTaskOutputs()

        // Dependency is declared on jvmAndLinuxMain only: must not leak into commonMain or sibling intermediate source sets
        consumer.resolveProjectDependencies("commonMain").assertMatches()
        consumer.resolveProjectDependencies("nativeSharedMain").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
        )
        consumer.resolveProjectDependencies("x64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
        )

        consumer.resolveProjectDependencies("jvmAndLinuxMain").assertMatches(
            regularSourceDependency(":producer/commonMain"),
            regularSourceDependency(":producer/jvmAndLinuxMain"),
            dependsOnDependency(":consumer/commonMain"),
        )

        consumer.resolveProjectDependencies("linuxArm64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/jvmAndLinuxMain"),
            dependsOnDependency(":consumer/nativeSharedMain"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxArm64/main/klib/producer"))
        )

        consumer.resolveProjectDependencies("linuxX64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/jvmAndLinuxMain"),
            dependsOnDependency(":consumer/nativeSharedMain"),
            dependsOnDependency(":consumer/x64Main"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/linuxX64/main/klib/producer"))
        )

        consumer.resolveProjectDependencies("mingwX64Main").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            dependsOnDependency(":consumer/nativeSharedMain"),
            dependsOnDependency(":consumer/x64Main"),
        )
    }

    @Test
    fun `test - multiplatform to kotlin jvm - sample 0`() {
        val root = buildProject()

        val producer = buildProject({ withParent(root).withName("producer") }) {
            enableDefaultStdlibDependency(false)
            applyKotlinJvmPlugin()
        }

        val consumer = buildProject({ withParent(root).withName("consumer") }) {
            enableDefaultStdlibDependency(false)
            applyMultiplatformPlugin()
            multiplatformExtension.jvm()
            multiplatformExtension.sourceSets.getByName("commonMain").dependencies {
                implementation(project(":producer"))
            }
        }

        root.evaluate()
        producer.evaluate()
        consumer.evaluate()

        consumer.resolveProjectDependencies("commonMain").assertMatches(
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/build/libs/producer.jar"))
        )

        consumer.resolveProjectDependencies("jvmMain").assertMatches(
            dependsOnDependency(":consumer/commonMain"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/build/libs/producer.jar"))
        )

        consumer.resolveProjectDependencies("jvmTest").assertMatches(
            friendSourceDependency(":consumer/commonMain"),
            friendSourceDependency(":consumer/jvmMain"),
            dependsOnDependency(":consumer/commonTest"),
            projectArtifactDependency(Regular, ":producer", FilePathRegex(".*/build/libs/producer.jar"))
        )
    }
}
