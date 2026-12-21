/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.configuration.WarningMode
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCompilerInfrastructure
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInFrontend
import org.junit.jupiter.api.DisplayName

@DisplayName("Compiler Diagnostics Problems API tests")
@GradleTestVersions(
    additionalVersions = [
        TestVersions.Gradle.G_9_5,
        TestVersions.Gradle.G_9_8, // testing old behavior in 'gradle96' variant
    ]
)
@OtherGradlePluginTests
@MustRunOnChangesInBuildToolsApi
@MustRunOnChangesInCompilerInfrastructure
@MustRunOnChangesInFrontend
class CompilerDiagnosticsProblemsApiIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions = super.defaultBuildOptions.copy(warningMode = WarningMode.Fail)
        .disableBuildCache(TEST_READS_TASK_OUTPUT)

    @GradleTest
    @DisplayName("Test compiler warning appears in build output via Problems API renderer")
    fun testCompilerWarningAppearsInProblemsReport(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }

            kotlinSourcesDir().source("deprecatedUsage.kt") {
                //language=kotlin
                """
                @Deprecated("Use newFunction instead")
                fun oldFunction(): String = "old"
                
                fun callerOfOldFunction(): String = oldFunction()
                """.trimIndent()
            }

            build("compileKotlin") {
                assertOutputContains(Regex("""file:///.*deprecatedUsage\.kt"""))
                assertOutputContainsAny("is deprecated", "Use newFunction instead")
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("DEPRECATION", gradleVersion),
                    "Use newFunction instead",
                    gradleVersion,
                )
            }
        }
    }

    @GradleTest
    @GradleTestVersions(
        additionalVersions = [TestVersions.Gradle.G_9_3],
    )
    @DisplayName("Test compiler warning is not duplicated in build output by Problems API renderer")
    fun testCompilerWarningNotDuplicatedInOutput(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }

            kotlinSourcesDir().source("deprecatedUsage.kt") {
                """
                @Deprecated("Use newFunction instead")
                fun oldFunction(): String = "old"

                fun callerOfOldFunction(): String = oldFunction()
                """.trimIndent()
            }

            // --warning-mode=all causes Gradle to render Problems API entries as "Problem found:" in console.
            // With the fix, the standard "w:" log is suppressed to avoid duplication —
            // the warning should only appear once, via Gradle's Problems API rendering.
            //
            // Set warning mode via gradle.properties to avoid the test infra's
            // GradleWarningsDetectorPlugin assertion that requires Gradle deprecation warnings.
            gradleProperties.append("\norg.gradle.warning.mode=all\n")
            build("compileKotlin") {
                // The warning should appear in console via Problems API rendering
                assertOutputContainsAny("is deprecated", "Use newFunction instead")

                // The warning should be reported to the Problems API HTML report
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("DEPRECATION", gradleVersion),
                    "Use newFunction instead",
                    gradleVersion,
                )

                // The warning message should appear exactly once — not duplicated
                assertOutputContainsExactlyTimes("Use newFunction instead", expectedCount = 1)
            }
        }
    }

    @GradleTest
    @DisplayName("Test compiler error appears in build output via Problems API renderer")
    fun testCompilerErrorAppearsInProblemsReport(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }

            kotlinSourcesDir().source("errorFile.kt") {
                """
                fun broken(): String = unresolvedReference()
                """.trimIndent()
            }

            buildAndFail("compileKotlin") {
                assertOutputContains(Regex("""file:///.*errorFile\.kt"""))
                assertOutputContains(Regex("""[Uu]nresolved reference"""))
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("UNRESOLVED_REFERENCE", gradleVersion),
                    "nresolved reference",
                    gradleVersion,
                )
            }
        }
    }

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_6)
    @DisplayName("KT-89618: Test every compiler error appears in Problems API report with --warning-mode=all")
    fun testEveryCompilerErrorAppearsInProblemsReportWithWarningModeAll(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }

            kotlinSourcesDir().source("twoErrors.kt") {
                //language=kotlin
                """
                fun first(): Int = "not an Int"

                fun second(): Int = "not an Int either"
                """.trimIndent()
            }

            gradleProperties.append("\norg.gradle.warning.mode=all\n")
            buildAndFail("compileKotlin") {
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("RETURN_TYPE_MISMATCH", gradleVersion),
                    "function 'first'",
                    gradleVersion,
                )
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("RETURN_TYPE_MISMATCH", gradleVersion),
                    "function 'second'",
                    gradleVersion,
                )
            }
        }
    }

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_6)
    @DisplayName("KT-89618: Test compiler warning appears in Problems API report with warning-as-errors option enabled and --warning-mode=all")
    fun testCompilerWarningAppearsInProblemsReportWithWerrorAndWarningModeAll(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins {
                kotlin("jvm")
            }
            buildScriptInjection {
                kotlinJvm.compilerOptions.allWarningsAsErrors.set(true)
            }

            kotlinSourcesDir().source("deprecatedCall.kt") {
                //language=kotlin
                """
                @Deprecated("Use newFunction instead")
                fun oldFunction(): String = "old"

                fun callerOfOldFunction(): String = oldFunction()
                """.trimIndent()
            }

            gradleProperties.append("\norg.gradle.warning.mode=all\n")
            buildAndFail("compileKotlin") {
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("compiler-error", gradleVersion),
                    "warnings found and -Werror specified",
                    gradleVersion,
                )
                assertProblemsReportContainsDiagnostic(
                    compilerProblemName("DEPRECATION", gradleVersion),
                    "Use newFunction instead",
                    gradleVersion,
                )
            }
        }
    }
}
