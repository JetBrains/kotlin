/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.JavaVersion
import org.gradle.api.logging.LogLevel
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.writeText

@DisplayName("JVM tasks target validation")
@MustRunOnChangesInGradle
class JvmTargetValidationTest : KGPBaseTest() {
    // TODO: KT-92464 enable the build cache again when JVM target validation runs for tasks loaded from the build cache
    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.disableBuildCache(
            "JVM target validation runs in the compile task actions, so it is skipped for tasks loaded from the build cache"
        )

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should produce error if java and kotlin jvm targets are different")
    @GradleTest
    internal fun shouldFailIfJavaAndKotlinJvmTargetsAreDifferent(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.WARN)
        ) {
            setJavaCompilationCompatibility(JavaVersion.VERSION_1_8)
            useToolchainToCompile(11)

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            buildAndFail("assemble") {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should allow to override validation mode for specific task")
    @GradleTest
    internal fun overrideModeForTask(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.WARN)
        ) {
            setJavaCompilationCompatibility(JavaVersion.VERSION_1_8)
            useToolchainToCompile(11)

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            buildGradle.appendText(
                //language=groovy
                """
                |
                |tasks.named("compileKotlin", org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile.class) {
                |    jvmTargetValidationMode.set(org.jetbrains.kotlin.gradle.dsl.jvm.JvmTargetValidationMode.IGNORE)
                |}
                """.trimMargin()
            )

            build("assemble") {
                assertNoDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should warn in the build log if verification mode is 'warning' and kotlin and java targets are different")
    @GradleTest
    internal fun shouldWarnBuildIfJavaAndKotlinJvmTargetsAreDifferent(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            setJavaCompilationCompatibility(JavaVersion.VERSION_1_8)
            useToolchainToCompile(11)
            //language=properties
            gradleProperties.append(
                """
                # suppress inspection "UnusedProperty"
                kotlin.jvm.target.validation.mode = warning
                """.trimIndent()
            )

            build("assemble") {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should ignore if verification mode is 'ignore' and kotlin and java targets are different")
    @GradleTest
    internal fun shouldNotPrintAnythingIfJavaAndKotlinJvmTargetsAreDifferent(
        gradleVersion: GradleVersion,
    ) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            setJavaCompilationCompatibility(JavaVersion.VERSION_1_8)
            useToolchainToCompile(11)
            //language=properties
            gradleProperties.append(
                """
                # suppress inspection "UnusedProperty"
                kotlin.jvm.target.validation.mode = ignore
                """.trimIndent()
            )

            build("assemble") {
                assertNoDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should not produce warning when java and kotlin jvm targets are the same")
    @GradleTest
    internal fun shouldNotWarnOnJavaAndKotlinSameJvmTargets(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            useToolchainToCompile(11)

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            build("build") {
                assertNoDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should produce Java-Kotlin jvm target incompatibility warning only for related tasks")
    @GradleTest
    internal fun shouldProduceJavaKotlinJvmTargetDifferenceWarningOnlyForRelatedTasks(
        gradleVersion: GradleVersion,
    ) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            useToolchainToCompile(11)

            //language=properties
            gradleProperties.append(
                """
                # suppress inspection "UnusedProperty"
                kotlin.jvm.target.validation.mode = warning
                """.trimIndent()
            )

            //language=Groovy
            buildGradle.append(
                """
                
                tasks
                .matching {
                    it instanceof JavaCompile && it.name == "compileTestJava"
                }
                .configureEach {
                    sourceCompatibility = JavaVersion.VERSION_1_8
                    targetCompatibility = JavaVersion.VERSION_1_8
                }
                
                """.trimIndent()
            )

            build("build") {
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks,
                    withSubstring = "compileTestKotlin"
                )
                assertNoDiagnostic(
                    KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks,
                    withSubstring = "compileKotlin"
                )
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should correctly validate JVM targets in mixed Kotlin/Java projects that are using <JDK1.8")
    @GradleTest
    internal fun oldJdkMixedJavaKotlinTargetVerification(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            //language=groovy
            buildGradle.append(
                """
                
                java {
                    toolchain {
                        languageVersion.set(JavaLanguageVersion.of(8))
                    }
                }
                
                """.trimIndent()
            )

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            build("build")
        }
    }

    @TestMetadata("kotlin-java-toolchain/kotlinJavaProject")
    @JvmGradlePluginTests
    @DisplayName("Should skip JVM target validation if no Kotlin sources are available")
    @GradleTest
    internal fun shouldSkipJvmTargetValidationNoKotlinSources(gradleVersion: GradleVersion) {
        project(
            projectName = "kotlinJavaProject".fullProjectName,
            gradleVersion = gradleVersion
        ) {
            setJavaCompilationCompatibility(JavaVersion.VERSION_1_8)
            useToolchainToCompile(11)

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            kotlinSourcesDir().toFile().deleteRecursively()
            javaSourcesDir().resolve("demo/HelloWorld.java").deleteExisting()

            build("assemble") {
                assertNoDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }

            javaSourcesDir().resolve("demo/Greeter.java").modify {
                it.replace("myGreeting = greeting;", """myGreeting = greeting + "!";""")
            }

            build("assemble") {
                assertNoDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/simple")
    @JvmGradlePluginTests
    @DisplayName("Should still do JVM target validation if no java sources are available")
    @GradleTest
    internal fun shouldDoJvmTargetValidationOnNoJavaSources(gradleVersion: GradleVersion) {
        project(
            projectName = "simple".fullProjectName,
            gradleVersion = gradleVersion,
        ) {
            //language=properties
            gradleProperties.append(
                """
                # suppress inspection "UnusedProperty"
                kotlin.jvm.target.validation.mode = warning
                """.trimIndent()
            )

            buildGradle.appendText(
                """
                |
                |kotlin.jvmToolchain(11)
                |kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
                """.trimMargin()
            )

            build(":compileKotlin") {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kotlin-java-toolchain/simple")
    @JvmGradlePluginTests
    @DisplayName("Should do JVM target validation if java sources are added and configuration cache is reused")
    @GradleTest
    internal fun shouldDoJvmTargetValidationOnNewJavaSourcesAndConfigurationCacheReuse(gradleVersion: GradleVersion) {
        project(
            projectName = "simple".fullProjectName,
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.withConfigurationCache
        ) {
            // Validation mode should be 'warning' so the build succeeds and the configuration cache
            // is stored and then reused by the second build below
            //language=properties
            gradleProperties.append(
                """
                # suppress inspection "UnusedProperty"
                kotlin.jvm.target.validation.mode = warning
                """.trimIndent()
            )

            buildGradle.appendText(
                """
                |
                |kotlin.jvmToolchain(11)
                |kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
                """.trimMargin()
            )

            build(":compileKotlin") {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }

            javaSourcesDir().resolve("demo").run {
                createDirectories()
                resolve("HelloWorld.java").writeText(
                    //language=Java
                    """
                    package demo;

                    public class HelloWorld {
                        public static void main(String[] args) {
                            System.out.println("Hello world!");
                        }
                    }
                    """.trimIndent()
                )
            }

            build(":compileKotlin") {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kapt/simple")
    @OtherGradlePluginTests
    @DisplayName("Validation should work correctly for KaptGenerateStubs task")
    @GradleTest
    internal fun kaptGenerateStubsValidateCorrect(gradleVersion: GradleVersion) {
        project(
            projectName = "kapt/simple",
            gradleVersion = gradleVersion,
        ) {
            val toolchainJavaVersion = 17

            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                org.gradle.java.installations.paths=${jdk17Info.javaHome},${jdk11Info.javaHome}
                """.trimIndent()
            )

            buildGradle.append(
                """
                
                kotlin {
                    jvmToolchain {
                        languageVersion.set(JavaLanguageVersion.of($toolchainJavaVersion))
                    }
                }
                """.trimIndent()
            )

            build(":kaptGenerateStubsKotlin")
        }
    }

    @TestMetadata("kt-31468-multiple-jvm-targets-with-java")
    @MppGradlePluginTests
    @DisplayName("Validation should show error for MPP JVM target withJava")
    @GradleTest
    internal fun mppWithJavaFailValidation(gradleVersion: GradleVersion) {
        project("kt-31468-multiple-jvm-targets-with-java", gradleVersion) {
            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            subProject("lib").buildGradleKts.appendText(
                """
                |
                |java {
                |    targetCompatibility = JavaVersion.VERSION_11
                |    sourceCompatibility = JavaVersion.VERSION_11
                |}
                """.trimMargin()
            )

            buildAndFail(
                ":lib:compileKotlinJvmWithJava",
                buildOptions = buildOptions.suppressingGradlePluginErrors("KotlinTargetAlreadyDeclaredError")
            ) {
                assertHasDiagnostic(KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks)
            }
        }
    }

    @TestMetadata("kt-31468-multiple-jvm-targets-with-java")
    @MppGradlePluginTests
    @DisplayName("Validation should not run MPP JVM target without withJava")
    @GradleTest
    internal fun mppJvmNotFailValidation(gradleVersion: GradleVersion) {
        project("kt-31468-multiple-jvm-targets-with-java", gradleVersion) {
            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            subProject("lib").buildGradleKts.appendText(
                """
                |
                |java {
                |    targetCompatibility = JavaVersion.VERSION_17
                |    sourceCompatibility = JavaVersion.VERSION_17
                |}
                """.trimMargin()
            )

            build(
                ":lib:compileKotlinPlainJvm",
                buildOptions = buildOptions.suppressingGradlePluginErrors("KotlinTargetAlreadyDeclaredError")
            )
        }
    }

    @TestMetadata("mpp-single-jvm-target")
    @MppGradlePluginTests
    @DisplayName("Validation should not run in MPP on empty Java sources")
    @GradleTest
    internal fun testMppJvmNoValidationOnEmptyJavaSources(gradleVersion: GradleVersion) {
        project("mpp-single-jvm-target", gradleVersion) {
            gradleProperties.append(
                """
                kotlin.jvm.target.validation.mode = error
                """.trimIndent()
            )

            buildScriptInjection {
                java.targetCompatibility = JavaVersion.VERSION_11
                java.sourceCompatibility = JavaVersion.VERSION_11
            }

            build(":compileKotlinJvm") {
                assertTasksExecuted(":compileKotlinJvm")
            }
        }
    }

    private fun TestProject.setJavaCompilationCompatibility(
        target: JavaVersion,
    ) {
        //language=Groovy
        buildGradle.append(
            """

            tasks.withType(JavaCompile.class).configureEach {
                sourceCompatibility = JavaVersion.${target.name}
                targetCompatibility = JavaVersion.${target.name}
            }
            
            """.trimIndent()
        )
    }

    private fun TestProject.useToolchainToCompile(
        jdkVersion: Int,
    ) {
        //language=Groovy
        buildGradle.append(
            """
            import org.jetbrains.kotlin.gradle.tasks.UsesKotlinJavaToolchain
            
            def toolchain = project.extensions.getByType(JavaPluginExtension.class).toolchain
            toolchain.languageVersion.set(JavaLanguageVersion.of($jdkVersion))
            def service = project.extensions.getByType(JavaToolchainService.class)
            def defaultLauncher = service.launcherFor(toolchain)
                    
            project.tasks
                 .withType(UsesKotlinJavaToolchain.class)
                 .configureEach {
                      it.kotlinJavaToolchain.toolchain.use(
                          defaultLauncher
                      )
                 }

            """.trimIndent()
        )
    }

    private val String.fullProjectName get() = "kotlin-java-toolchain/$this"
}
