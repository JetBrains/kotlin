/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.kotlin.dsl.invoke
import org.gradle.kotlin.dsl.kotlin
import org.gradle.kotlin.dsl.withType
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.gradle.dsl.set
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.UnsupportedKotlinArchiveUsage
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.applyJvm
import org.jetbrains.kotlin.gradle.util.useCompilerVersion
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.pathString

@DisplayName("Execution time diagnostics")
@MustRunOnChangesInGradle
@Suppress("DEPRECATION")
@OptIn(RemovedCompilerArgument::class)
class TaskExecutionDiagnosticsIT : KGPBaseTest() {

    @DisplayName("KT-79851: unsupported version, but no kotlin-dsl: should be no new diagnostic")
    @JvmGradlePluginTests
    @GradleTest
    fun noKt79851DiagnosticWithoutKotlinDsl(gradleVersion: GradleVersion) {
        val project = project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
            }
            buildScriptInjection {
                project.applyJvm {
                    jvmToolchain(17)
                    compilerOptions.apiVersion.set(KotlinVersion.V1_8)
                    compilerOptions.languageVersion.set(KotlinVersion.V1_8)
                }
            }

            kotlinSourcesDir().source("main.kt") {
                """
                |fun main() {}
                """.trimMargin()
            }
        }

        project.buildAndFail("compileKotlin") {
            assertNoDiagnostic(KotlinToolingDiagnostics.DeprecatedKotlinVersionKotlinDsl)
        }
    }

    @DisplayName("KT-79851: emit unsupported language version kotlin-dsl diagnostic strong warning, default compiler")
    @JvmGradlePluginTests
    @GradleTest
    fun emitDiagnosticOnUnsupportedVersionAlongKotlinDslStrongWarning(gradleVersion: GradleVersion) =
        emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(
            gradleVersion,
            btaVersion = null,
            expectedSeverity = KotlinToolingDiagnosticsSeverity.STRONG_WARNING,
        )

    @DisplayName("KT-79851: emit unsupported language version kotlin-dsl diagnostic warning, default compiler")
    @JvmGradlePluginTests
    @GradleTest
    fun emitDiagnosticOnUnsupportedVersionAlongKotlinDslWarning(gradleVersion: GradleVersion) =
        emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(
            gradleVersion,
            btaVersion = null,
            expectedSeverity = KotlinToolingDiagnosticsSeverity.WARNING,
            customizedApiVersion = LanguageVersion.firstDeprecatedSupported.toBtaKotlinVersion(),
        )

    @DisplayName("KT-79851: emit unsupported language version kotlin-dsl diagnostic, custom compiler via BTA with deprecation")
    @JvmGradlePluginTests
    @GradleTest
    @GradleTestVersions(
        maxVersion = TestVersions.Gradle.G_9_6 // Gradle 9.7+ brings Kotlin runtime 2.4.0 which metadata is not compatible with Kotlin compiler 2.2.10
    )
    @MustRunOnChangesInBuildToolsApi
    fun emitDiagnosticOnUnsupportedVersionAlongKotlinDslCustomVersionDeprecation(gradleVersion: GradleVersion) =
        emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(
            gradleVersion,
            btaVersion = "2.2.10",
            expectedSeverity = KotlinToolingDiagnosticsSeverity.WARNING,
            expectedSuggestedVersion = KotlinVersion.V2_0,
        )

    // Gradle 9.4.0 brings it Kotlin runtime 2.3.0 which metadata is not compatible with Kotlin compiler 2.1.20
    @GradleTestVersions(maxVersion = TestVersions.Gradle.G_9_3)
    @DisplayName("KT-79851: emit unsupported language version kotlin-dsl diagnostic, custom compiler via BTA without deprecation")
    @JvmGradlePluginTests
    @GradleTest
    @MustRunOnChangesInBuildToolsApi
    fun emitDiagnosticOnUnsupportedVersionAlongKotlinDslCustomVersion(gradleVersion: GradleVersion) =
        emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(gradleVersion, btaVersion = "2.1.20", expectedSeverity = null)

    @DisplayName("KT-92560: kotlin-dsl diagnostic names only apiVersion when languageVersion is supported")
    @JvmGradlePluginTests
    @GradleTest
    fun emitDiagnosticOnUnsupportedApiVersionAlongKotlinDsl(gradleVersion: GradleVersion) =
        emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(
            gradleVersion,
            btaVersion = null,
            expectedSeverity = KotlinToolingDiagnosticsSeverity.WARNING,
            customizedApiVersion = LanguageVersion.firstDeprecatedSupported.toBtaKotlinVersion(),
            customizedLanguageVersion = LanguageVersion.FIRST_NON_DEPRECATED.toBtaKotlinVersion(),
        )

    private fun emitDiagnosticOnUnsupportedVersionAlongKotlinDsl(
        gradleVersion: GradleVersion,
        btaVersion: String?,
        expectedSeverity: KotlinToolingDiagnosticsSeverity?,
        customizedApiVersion: KotlinVersion = KotlinVersion.V1_8,
        customizedLanguageVersion: KotlinVersion = customizedApiVersion,
        expectedSuggestedVersion: KotlinVersion = LanguageVersion.FIRST_NON_DEPRECATED.toBtaKotlinVersion(),
    ) {
        val project =
            project("emptyKts", gradleVersion, buildOptions = defaultBuildOptions.copy(runViaBuildToolsApi = btaVersion != null)) {
                plugins {
                    kotlin("jvm")
                    id("kotlin-dsl")
                }
                buildScriptInjection {
                    project.applyJvm {
                        jvmToolchain(17)
                        @OptIn(ExperimentalBuildToolsApi::class, ExperimentalKotlinGradlePluginApi::class)
                        if (btaVersion != null) {
                            useCompilerVersion(btaVersion)
                        }
                    }
                    // to make the test more reliable, fixate AV/LV. Those particular values are defaults for Gradle 8
                    val configureKotlin = {
                        project.tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
                            it.compilerOptions.apiVersion.set(customizedApiVersion)
                            it.compilerOptions.languageVersion.set(customizedLanguageVersion)
                        }
                    }
                    configureKotlin()
                }

                kotlinSourcesDir().source("main.kt") {
                    """
                |fun main() {}
                """.trimMargin()
                }
            }

        val expectFail = when (expectedSeverity) {
            KotlinToolingDiagnosticsSeverity.WARNING -> false
            KotlinToolingDiagnosticsSeverity.STRONG_WARNING -> true
            null -> false
            else -> error("Impossible expected severity: $expectedSeverity")
        }
        val assertions: BuildResult.() -> Unit = {
            val diagnostic = KotlinToolingDiagnostics.DeprecatedKotlinVersionKotlinDsl
            val suggestedVersion = expectedSuggestedVersion.stringValue
            if (expectedSeverity == null) {
                assertNoDiagnostic(diagnostic)
            } else if (customizedLanguageVersion == customizedApiVersion) {
                val expectedVersions = """
                    - API version: ${customizedApiVersion.stringValue} (set via `compilerOptions.apiVersion`)
                    - language version: ${customizedLanguageVersion.stringValue} (set via `compilerOptions.languageVersion`)
                """.trimIndent()
                val expectedProperties = "`compilerOptions.apiVersion` and `compilerOptions.languageVersion`"
                assertHasDiagnostic(diagnostic, expectedVersions, expectedSeverity)
                assertHasDiagnostic(diagnostic, "You can set $expectedProperties to $suggestedVersion or higher")
                assertHasDiagnostic(diagnostic, "Set $expectedProperties to $suggestedVersion or higher")
            } else {
                assertHasDiagnostic(diagnostic, "Set `compilerOptions.apiVersion` to $suggestedVersion or higher", expectedSeverity)
                assertNoDiagnostic(diagnostic, "languageVersion")
            }
        }
        if (expectFail) {
            project.buildAndFail("compileKotlin", assertions = assertions)
        } else {
            project.build("compileKotlin", assertions = assertions)
        }
    }

    @TestMetadata("native-simple-project")
    @GradleTest
    @OtherGradlePluginTests
    fun `karOrKarXZFilesInCompileClasspathAreReported - native`(gradleVersion: GradleVersion) {
        nativeProject("native-simple-project", gradleVersion) {
            val unsupportedLibraryPaths = listOf("foo.kar", "bar.kar.xz").map { fileName ->
                projectPath.resolve("libs").createDirectories().resolve(fileName).createFile().pathString
            }

            buildScriptInjection {
                val project = this.project
                @OptIn(ExperimentalKotlinGradlePluginApi::class)
                kotlinMultiplatform.dependencies {
                    implementation.invoke(project.files(unsupportedLibraryPaths))
                }
            }

            build(":compileKotlinLinuxX64") {
                assertHasDiagnostic(UnsupportedKotlinArchiveUsage)
                unsupportedLibraryPaths.forEach { libraryPath ->
                    assertOutputContains(libraryPath)
                }
            }
        }
    }

    @TestMetadata("kotlin-js-plugin-project")
    @GradleTest
    @OtherGradlePluginTests
    fun `karOrKarXZFilesInCompileClasspathAreReported - js`(gradleVersion: GradleVersion) {
        project(
            "kotlin-js-plugin-project", gradleVersion,
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        ) {
            val unsupportedLibraryPaths = listOf("foo.kar", "bar.kar.xz").map { fileName ->
                projectPath.resolve("libs").createDirectories().resolve(fileName).createFile().pathString
            }

            buildScriptInjection {
                val project = this.project
                @OptIn(ExperimentalKotlinGradlePluginApi::class)
                kotlinMultiplatform.dependencies {
                    implementation.invoke(project.files(unsupportedLibraryPaths))
                }
            }

            build(":compileKotlinJs") {
                assertHasDiagnostic(UnsupportedKotlinArchiveUsage)
                unsupportedLibraryPaths.forEach { libraryPath ->
                    assertOutputContains(libraryPath)
                }
            }
        }
    }

    @DisplayName("KT-69682: blank free compiler arguments are reported")
    @JvmGradlePluginTests
    @GradleTest
    fun blankFreeCompilerArgsAreReported(gradleVersion: GradleVersion) {
        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("jvm")
            }
            buildScriptInjection {
                project.applyJvm {
                    compilerOptions.freeCompilerArgs.add("")
                }
            }

            kotlinSourcesDir().source("main.kt") {
                """
                |fun main() {}
                """.trimMargin()
            }

            build("compileKotlin") {
                assertHasDiagnostic(KotlinToolingDiagnostics.BlankFreeCompilerArgs)
            }
        }
    }
}
