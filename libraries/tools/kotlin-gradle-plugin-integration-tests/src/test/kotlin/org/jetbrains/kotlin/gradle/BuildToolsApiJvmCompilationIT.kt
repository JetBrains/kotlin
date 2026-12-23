/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.api.logging.LogLevel
import org.gradle.api.logging.configuration.WarningMode
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.internals.asFinishLogMessage
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.tasks.USING_JVM_INCREMENTAL_COMPILATION_MESSAGE
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.writeText

@DisplayName("JVM compilation via the Build Tools API")
@JvmGradlePluginTests
@MustRunOnChangesInGradle
@MustRunOnChangesInBuildToolsApi
class BuildToolsApiJvmCompilationIT : KGPBaseTest() {
    override val defaultBuildOptions = super.defaultBuildOptions.copy(runViaBuildToolsApi = true)

    @TestMetadata("incrementalMultiproject")
    @GradleTest
    @DisplayName("Classpath snapshotting works with a compiler older than the snapshotting options known to KGP")
    fun classpathSnapshottingWithOlderCompilerVersion(gradleVersion: GradleVersion) {
        project(
            "incrementalMultiproject", gradleVersion,
            buildOptions = defaultBuildOptions.copy(expandTypeAliasesInClasspathSnapshots = true),
        ) {
            listOf("lib", "app").forEach { subProjectName ->
                subProject(subProjectName).buildGradle.append(
                    // language=Gradle
                    """
                    kotlin {
                        compilerVersion.set("${"2.4.20-RC"}")
                        coreKotlinLibrariesVersion.set("${"2.4.20-RC"}")
                    }
                    """.trimIndent()
                )
            }

            build("assemble") {
                assertTasksExecuted(":lib:compileKotlin", ":app:compileKotlin")
            }
        }
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("Simple project non-incremental in-process compilation")
    fun compileJvmInProcessNonIncremental(gradleVersion: GradleVersion) = testSimpleProject(
        gradleVersion, defaultBuildOptions.copy(
            compilerExecutionStrategy = KotlinCompilerExecutionStrategy.IN_PROCESS,
            incremental = false,
        )
    ) {
        assertOutputContains(KotlinCompilerExecutionStrategy.IN_PROCESS.asFinishLogMessage)
        assertOutputDoesNotContain(USING_JVM_INCREMENTAL_COMPILATION_MESSAGE)
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("Simple project incremental in-process compilation")
    fun compileJvmInProcessIncremental(gradleVersion: GradleVersion) = testSimpleProject(
        gradleVersion, defaultBuildOptions.copy(
            compilerExecutionStrategy = KotlinCompilerExecutionStrategy.IN_PROCESS,
            incremental = true,
        )
    ) {
        assertOutputContains(KotlinCompilerExecutionStrategy.IN_PROCESS.asFinishLogMessage)
        assertOutputContains(USING_JVM_INCREMENTAL_COMPILATION_MESSAGE)
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("Simple project non-incremental compilation within the daemon")
    fun compileJvmNonIncrementalWithinDaemon(gradleVersion: GradleVersion) = testSimpleProject(
        gradleVersion, defaultBuildOptions.copy(
            compilerExecutionStrategy = KotlinCompilerExecutionStrategy.DAEMON,
            incremental = false,
        )
    ) {
        assertOutputContains(KotlinCompilerExecutionStrategy.DAEMON.asFinishLogMessage)
        assertOutputDoesNotContain(USING_JVM_INCREMENTAL_COMPILATION_MESSAGE)
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("Simple project incremental compilation within the daemon")
    fun compileJvmIncrementalWithinDaemon(gradleVersion: GradleVersion) = testSimpleProject(
        gradleVersion, defaultBuildOptions.copy(
            compilerExecutionStrategy = KotlinCompilerExecutionStrategy.DAEMON,
            incremental = true,
        )
    ) {
        assertOutputContains(KotlinCompilerExecutionStrategy.DAEMON.asFinishLogMessage)
        assertOutputContains(USING_JVM_INCREMENTAL_COMPILATION_MESSAGE)
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("Test logging produces errors with e: prefix and no [KOTLIN] prefix")
    fun compileErrorCorrectPrefix(gradleVersion: GradleVersion) {
        project(
            "simpleProject",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(warningMode = WarningMode.Fail),
        ) {
            writeUnresolvedReference()
            buildAndFail("assemble", forwardBuildOutput = true) {
                assertOutputContainsExactlyTimes(
                    Regex("\ne: file://.*/src/main/kotlin/helloWorld.kt:1:11 Unresolved reference '$UNRESOLVED_REFERENCE'."),
                    1
                )
            }
        }
    }

    @TestMetadata("simpleProject")
    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = ["2.2.0", "2.1.0"])
    @DisplayName("KT-80932: Compiler warnings have a single w: prefix")
    fun compileWarningHasSinglePrefix(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            kotlinSourcesDir().resolve("src.kt").writeText(
                """
                @Deprecated("Use bar() instead", ReplaceWith("bar()"))
                fun foo() {}

                fun bar() {}

                fun baz() {
                    foo()
                }
                """.trimIndent()
            )
            build("compileKotlin") {
                val srcKtUri = kotlinSourcesDir().resolve("src.kt").toRealPath().toUri()
                assertOutputContainsExactlyTimes(
                    "\nw: $srcKtUri:7:5 'fun foo(): Unit' is deprecated. Use bar() instead."
                )
            }
        }
    }

    @GradleTest
    @DisplayName("Unsupported compiler flag with an older compiler does not trigger the daemon fallback")
    fun compileWithUnsupportedFlagAndOlderCompilerVersionWithFallback(gradleVersion: GradleVersion) =
        testUnsupportedFlagWithPinnedCompiler(gradleVersion, THROWING_COMPILER, KotlinCompilerExecutionStrategy.DAEMON, useFallback = true)

    @GradleTest
    @DisplayName("Unsupported compiler flag with an older compiler fails with a version hint in-process")
    fun compileWithUnsupportedFlagAndOlderCompilerVersionInProcess(gradleVersion: GradleVersion) =
        testUnsupportedFlagWithPinnedCompiler(gradleVersion, THROWING_COMPILER, KotlinCompilerExecutionStrategy.IN_PROCESS)

    @GradleTest
    @DisplayName("Unsupported compiler flag with a compiler that logs argument errors fails with a version hint")
    fun compileWithUnsupportedFlagAndCompilerLoggingArgumentErrors(gradleVersion: GradleVersion) =
        testUnsupportedFlagWithPinnedCompiler(gradleVersion, COMPILER_BEFORE_2_5_0, KotlinCompilerExecutionStrategy.DAEMON)

    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = [COMPILER_BEFORE_2_5_0])
    @DisplayName("Unknown flag with pinned pre-2.5.0 compiler: version hint")
    fun unknownFlagWithPinnedCompilerHasVersionHint(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            addFreeCompilerArg(UNKNOWN_FLAG)
            writeUnresolvedReference()
            buildAndFail("compileKotlin") {
                assertUnresolvedReferenceError()
                assertUnsupportedFlagReported(UNKNOWN_FLAG)
                assertUnsupportedFlagVersionHint(compilerVersion, UNKNOWN_FLAG)
            }
        }
    }

    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = [COMPILER_BEFORE_2_5_0])
    @DisplayName("Unknown flag with pinned pre-2.5.0 compiler, successful build reports flag, no hint")
    fun unknownFlagWithPinnedCompilerSuccessfulBuildReportsFlagWithoutVersionHint(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            addFreeCompilerArg(UNKNOWN_FLAG)
            build("compileKotlin") {
                assertUnsupportedFlagReported(UNKNOWN_FLAG)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsIgnored)
            }
        }
    }

    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = [THROWING_COMPILER])
    @DisplayName("Several unknown flags with pinned older compiler: version hint names all")
    fun severalUnknownFlagsWithPinnedCompilerHaveVersionHintNamingAll(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            addFreeCompilerArg(UNKNOWN_FLAG)
            addFreeCompilerArg(OTHER_UNKNOWN_FLAG)
            writeUnresolvedReference()
            buildAndFail("compileKotlin") {
                assertUnresolvedReferenceError()
                assertUnsupportedFlagReported(UNKNOWN_FLAG)
                assertUnsupportedFlagReported(OTHER_UNKNOWN_FLAG)
                assertUnsupportedFlagVersionHint(compilerVersion, UNKNOWN_FLAG, OTHER_UNKNOWN_FLAG)
            }
        }
    }

    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = [THROWING_COMPILER])
    @DisplayName("Flag newer than pinned compiler: local type aliases get version hint")
    fun localTypeAliasesFlagWithOlderCompilerHasVersionHint(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            addFreeCompilerArg(LOCAL_TYPE_ALIASES_FLAG)
            kotlinSourcesDir().resolve("helloWorld.kt").writeText("fun f() { typealias T = String }")
            buildAndFail("compileKotlin") {
                assertOutputContains("Local type aliases are unsupported")
                assertUnsupportedFlagReported(LOCAL_TYPE_ALIASES_FLAG)
                assertUnsupportedFlagVersionHint(compilerVersion, LOCAL_TYPE_ALIASES_FLAG)
            }
        }
    }

    @GradleTest
    @DisplayName("Unknown flag with default compiler: flag reported, no hint")
    fun unknownFlagWithDefaultCompilerHasNoVersionHint(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            addFreeCompilerArg(UNKNOWN_FLAG)
            writeUnresolvedReference()
            buildAndFail("compileKotlin") {
                assertUnresolvedReferenceError()
                assertUnsupportedFlagReported(UNKNOWN_FLAG)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsIgnored)
            }
        }
    }

    @GradleWithCompilerVersionTest
    @CompilerVersions(versions = [THROWING_COMPILER, COMPILER_BEFORE_2_5_0])
    @DisplayName("Known flag with pinned compiler: no flag message, no hint")
    fun knownFlagWithPinnedCompilerHasNoFlagMessageOrVersionHint(gradleVersion: GradleVersion, compilerVersion: String) {
        project("simpleProject", gradleVersion, compilerVersion = compilerVersion) {
            addFreeCompilerArg("-Xno-call-assertions")
            writeUnresolvedReference()
            buildAndFail("compileKotlin") {
                assertUnresolvedReferenceError()
                assertOutputDoesNotContain(UNSUPPORTED_FLAG_MESSAGE)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsIgnored)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsRejected)
            }
        }
    }

    @GradleTest
    @DisplayName("Unsupported compiler flag with the compiler matching KGP has no version hint")
    fun compileWithUnsupportedFlagAndDefaultCompilerVersion(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion) {
            addFreeCompilerArg("-no-such-flag")
            buildAndFail("compileKotlin") {
                assertOutputContains("Invalid argument: '-no-such-flag'.")
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsRejected)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
            }
        }
    }

    @GradleTest
    @DisplayName("Compiler version requested via free compiler arguments is logged by KGP and not passed to the compiler")
    fun versionFreeCompilerArgumentIsLoggedByKgp(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion, buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.INFO)) {
            addFreeCompilerArg("-version")
            build("compileKotlin") {
                assertOutputContains(Regex("Kotlin version \\S+ \\(JRE "))
                // The compiler reports its version as 'kotlinc-jvm <version> (JRE <version>)'
                assertOutputDoesNotContain("kotlinc-jvm ")
                // Matches only a whole '-version' argument, not e.g. '-language-version'
                assertOutputDoesNotContain(Regex("Kotlin compiler args: .*(?<!\\S)-version(=\\S*)?(?!\\S)"))
            }
        }
    }

    private fun testUnsupportedFlagWithPinnedCompiler(
        gradleVersion: GradleVersion,
        compilerVersion: String,
        strategy: KotlinCompilerExecutionStrategy,
        useFallback: Boolean = false,
    ) {
        val buildOptions = defaultBuildOptions.copy(
            compilerExecutionStrategy = strategy,
            useDaemonFallbackStrategy = useFallback,
            stacktraceMode = null,
        )
        project("simpleProject", gradleVersion, buildOptions = buildOptions, compilerVersion = compilerVersion) {
            addFreeCompilerArg("-no-such-flag")
            buildAndFail("compileKotlin") {
                assertHasDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsRejected)
                assertNoDiagnostic(KotlinToolingDiagnostics.KotlinCompilationInDaemonHasFailed)
                assertOutputDoesNotContain("Using fallback strategy")
                assertOutputDoesNotContain("CompilerArgumentsParseException")
                assertOutputContains("Invalid argument: -no-such-flag")
                assertOutputContains("This build uses Kotlin compiler $compilerVersion with Kotlin Gradle Plugin ${buildOptions.kotlinVersion}.")
            }
        }
    }

    private fun TestProject.addFreeCompilerArg(argument: String) {
        buildGradle.append("kotlin { compilerOptions.freeCompilerArgs.add(\"$argument\") }")
    }

    private fun TestProject.writeUnresolvedReference() {
        kotlinSourcesDir().resolve("helloWorld.kt").writeText("fun f() = $UNRESOLVED_REFERENCE")
    }

    private fun BuildResult.assertUnresolvedReferenceError() {
        assertOutputContains("Unresolved reference '$UNRESOLVED_REFERENCE'")
    }

    private fun BuildResult.assertUnsupportedFlagReported(flag: String) {
        assertOutputContains("$UNSUPPORTED_FLAG_MESSAGE: '$flag'.")
    }

    private fun BuildResult.assertUnsupportedFlagVersionHint(compilerVersion: String, vararg flags: String) {
        assertHasDiagnostic(KotlinToolingDiagnostics.KotlinCompilerArgumentsIgnored)
        assertOutputContains("Kotlin compiler ignored unsupported arguments: ${flags.joinToString { "'$it'" }}.")
        assertOutputContains("This build uses Kotlin compiler $compilerVersion with Kotlin Gradle Plugin ${defaultBuildOptions.kotlinVersion}.")
    }

    private fun testSimpleProject(gradleVersion: GradleVersion, buildOptions: BuildOptions, assertions: BuildResult.() -> Unit) {
        project("simpleProject", gradleVersion, buildOptions = buildOptions) {
            build("assemble", "compileDeployKotlin") {
                assertFileExists(kotlinClassesDir("main").resolve("demo/KotlinGreetingJoiner.class"))
                assertFileExists(javaClassesDir("main").resolve("demo/Greeter.class"))
                assertFileExists(javaClassesDir("main").resolve("demo/HelloWorld.class"))
                assertFileExists(kotlinClassesDir("deploy").resolve("demo/ExampleSource.class"))
                assertions()
            }
        }
    }

    @TestMetadata("simpleProject")
    @GradleTest
    @DisplayName("IC event reporting with a compiler predating the IC event collector option does not break compilation")
    fun icEventReportingWithOlderCompilerVersion(gradleVersion: GradleVersion) {
        project("simpleProject", gradleVersion, compilerVersion = COMPILER_WITHOUT_IC_EVENT_COLLECTOR) {
            build("compileKotlin", "-Pkotlin.build.report.ic_event=true") {
                assertTasksExecuted(":compileKotlin")
                assertFileExists(kotlinClassesDir("main").resolve("demo/KotlinGreetingJoiner.class"))
            }
        }
    }
}

private const val THROWING_COMPILER = "2.2.21"

private const val COMPILER_BEFORE_2_5_0 = "2.4.20"

private const val UNKNOWN_FLAG = "-Xnot-a-real-flag"

private const val OTHER_UNKNOWN_FLAG = "-Xanother-not-a-real-flag"

private const val LOCAL_TYPE_ALIASES_FLAG = "-Xlocal-type-aliases"

private const val UNRESOLVED_REFERENCE = "fffffffffffffffff"

private const val UNSUPPORTED_FLAG_MESSAGE = "Flag is not supported by this version of the compiler"

private const val COMPILER_WITHOUT_IC_EVENT_COLLECTOR = "2.4.20-RC"
