/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.process.CommandLineArgumentProvider
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.tasks.BaseKapt
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCompilerPlugins
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.appendText

@DisplayName("Generic Kapt configuration")
@OtherGradlePluginTests
@MustRunOnChangesInGradle
@MustRunOnChangesInCompilerPlugins
class KaptConfigurationIT : KGPBaseTest() {

    @DisplayName("KT-58009: both deprecated and the new API may populate kapt options")
    @GradleTest
    @TestMetadata("kapt/simple")
    fun kaptOptionsAreCombined(gradleVersion: GradleVersion) {
        project("kapt/simple", gradleVersion) {
            gradleProperties.appendText("\nkapt.verbose=true")
            buildScriptInjection {
                project.tasks.withType(BaseKapt::class.java).configureEach {
                    @Suppress("DEPRECATION")
                    it.annotationProcessorOptionProviders.add(
                        listOf(CommandLineArgumentProvider { listOf("-Aoption1=kt58009", "-Aoption2=kt58009") })
                    )
                    it.annotationProcessorOptionsProviders.add(
                        CommandLineArgumentProvider { listOf("-Aoption3=kt58009", "-Aoption4=kt58009") }
                    )
                }
            }
            build(":kaptKotlin") {
                assertOutputContains("option1=kt58009=, option2=kt58009=, option3=kt58009=, option4=kt58009=")
            }
        }
    }

    @DisplayName("KT-87760: kapt { showProcessorStats } prints annotation processor statistics to the kaptKotlin output")
    @GradleTest
    @TestMetadata("kapt/simple")
    fun showProcessorStatsIsPrintedToBuildOutput(gradleVersion: GradleVersion) {
        project("kapt/simple", gradleVersion) {
            buildGradle.append(
                """
                kapt {
                    showProcessorStats = true
                }
                """
            )
            build(":kaptKotlin") {
                assertOutputContains("[WARN] Annotation processor stats:")
                assertOutputContains("[WARN] Generated files report:")
                assertOutputContains(
                    "\\[WARN] example\\.ExampleAnnotationProcessor: total: \\d+ ms, init: \\d+ ms, 3 round\\(s\\): \\d+ ms, \\d+ ms, \\d+ ms".toRegex()
                )
                assertOutputContains(
                    "\\[WARN] example\\.KotlinFilerGeneratingProcessor: total: \\d+ ms, init: \\d+ ms, 0 round\\(s\\): ".toRegex()
                )
                assertOutputContains(
                    "\\[WARN] example\\.ExampleAnnotationProcessor: total sources: \\d+, sources per round: \\d+, \\d+, \\d+".toRegex()
                )
                assertOutputContains(
                    "\\[WARN] example\\.KotlinFilerGeneratingProcessor: total sources: \\d+, sources per round: ".toRegex()
                )
            }
        }
    }

    @DisplayName("KT-92109: processors declared only in 'annotationProcessor' are reported on JVM")
    @GradleTest
    @TestMetadata("kapt/simple")
    fun annotationProcessorDependenciesAreReported(gradleVersion: GradleVersion) {
        val warning = "The kapt plugin currently prevents javac from running annotation processors"

        project("kapt/simple", gradleVersion) {
            // Only in 'kapt'
            build("help") {
                assertOutputDoesNotContain(warning)
            }

            // In both 'annotationProcessor' and 'kapt'
            buildGradle.append(
                """
                dependencies {
                    annotationProcessor "org.jetbrains.kotlin:annotation-processor-example:${'$'}kotlin_version"
                }
                """
            )
            build("help") {
                assertOutputDoesNotContain(warning)
            }

            // Only in 'annotationProcessor'
            buildGradle.append(
                """
                dependencies {
                    annotationProcessor "org.example:only-javac:1.0"
                    testAnnotationProcessor "org.example:only-javac:1.0"
                }
                """
            )
            build("help") {
                assertOutputContains(warning)
                assertOutputContains("for these artifacts: 'org.example:only-javac:1.0'. ")
            }
            build("help", "-Pkapt.dont.warn.annotationProcessor.dependencies=true") {
                assertOutputDoesNotContain(warning)
            }

            // javac already runs the processors
            buildGradle.append("kapt.keepJavacAnnotationProcessors = true")
            build("help") {
                assertOutputDoesNotContain(warning)
            }
        }
    }

    @DisplayName("KT-24883: 'annotationProcessor' dependencies are not reported without kapt")
    @GradleTest
    @TestMetadata("simpleProject")
    fun annotationProcessorDependenciesAreNotReportedWithoutKapt(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            buildGradle.append(
                """
                dependencies {
                    annotationProcessor "org.example:only-javac:1.0"
                }
                """
            )
            build("help") {
                assertOutputDoesNotContain("'annotationProcessor' dependencies")
            }
        }
    }
}
