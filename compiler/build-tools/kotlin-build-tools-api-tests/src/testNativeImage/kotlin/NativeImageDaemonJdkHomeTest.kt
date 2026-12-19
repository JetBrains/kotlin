/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsSubstringExactlyTimes
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogDoesNotContainPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectFailWithError
import org.jetbrains.kotlin.buildtools.tests.compilation.model.CompilationOutcome
import org.jetbrains.kotlin.buildtools.tests.compilation.model.LogLevel
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.nio.file.Path

@DisplayName("JDK home selection in the native image daemon execution policy")
class NativeImageDaemonJdkHomeTest : BaseCompilationTest() {
    val nativeImageDistPath: Path = ForTestCompileRuntime.kotlinNativeImageDistForTests().toPath()

    @Test
    @DisplayName("Policies with different JDK homes use different daemons")
    @TestMetadata("jdk-home")
    fun testDifferentJdkHomesUseDifferentDaemons() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val jdk8Home = KtTestUtil.getJdk8Home().toPath()
        val jdk17Home = KtTestUtil.getJdk17Home().toPath()
        val jdk21Home = KtTestUtil.getJdk21Home().toPath()

        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            val jdk8Policy = daemonPolicy.withJdkHome(jdk8Home)
            val jdk17Policy = daemonPolicy.withJdkHome(jdk17Home)
            val jdk21Policy = daemonPolicy.withJdkHome(jdk21Home)
            val sameJdk21Policy = daemonPolicy.withJdkHome(
                jdk21Home.resolve("..").resolve(jdk21Home.fileName)
            )
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("jdk-home")

                module.compile(strategyConfig = jdk21Policy) {
                    assertNativeImageDaemonConnectionWasCreated(true)
                    assertNativeImageDaemonWasStarted(times = 1)
                    assertNativeImageDaemonWasStartedWithJavaHome(jdk21Home)
                }

                module.compile(strategyConfig = sameJdk21Policy) {
                    assertNativeImageDaemonWasStarted(times = 0)
                }

                module.compile(strategyConfig = jdk17Policy) {
                    assertNativeImageDaemonConnectionWasCreated(true)
                    assertNativeImageDaemonWasStarted(times = 1)
                    assertNativeImageDaemonWasStartedWithJavaHome(jdk17Home)
                    expectFailWithError(".*Unresolved reference 'SequencedCollection'.*".toRegex())
                }

                module.compile(strategyConfig = jdk8Policy) {
                    assertNativeImageDaemonConnectionWasCreated(true)
                    assertNativeImageDaemonWasStarted(times = 1)
                    assertNativeImageDaemonWasStartedWithJavaHome(jdk8Home)
                    expectFailWithError(".*Unresolved reference 'SequencedCollection'.*".toRegex())
                }

                module.compile(strategyConfig = jdk21Policy) {
                    assertNativeImageDaemonConnectionWasCreated(false)
                }
            }
        }
    }

    @Test
    @DisplayName("Warns when the -jdk-home compiler argument differs from the JDK home of the daemon")
    @TestMetadata("jdk-home")
    fun testJdkHomeCompilerArgumentMismatchWarning() {
        val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
        val jdk17Home = KtTestUtil.getJdk17Home().toPath()
        val jdk21Home = KtTestUtil.getJdk21Home().toPath()

        runSingleShotNativeImageDaemonTest(kotlinToolchains, nativeImageDistPath) { daemonPolicy, _ ->
            val jdk21Policy = daemonPolicy.withJdkHome(jdk21Home)
            jvmProject(kotlinToolchains to daemonPolicy) {
                val module = module("jdk-home")

                module.compile(strategyConfig = jdk21Policy) {
                    assertLogDoesNotContainPatterns(LogLevel.WARN, JDK_HOME_MISMATCH_WARNING)
                }

                module.compile(
                    strategyConfig = jdk21Policy,
                    compilationConfigAction = {
                        it.compilerArguments[JvmCompilerArguments.JDK_HOME] = jdk21Home.resolve("..").resolve(jdk21Home.fileName)
                    },
                ) {
                    assertLogDoesNotContainPatterns(LogLevel.WARN, JDK_HOME_MISMATCH_WARNING)
                }

                module.compile(
                    strategyConfig = jdk21Policy,
                    compilationConfigAction = { it.compilerArguments[JvmCompilerArguments.JDK_HOME] = jdk17Home },
                ) {
                    assertLogContainsPatterns(LogLevel.WARN, JDK_HOME_MISMATCH_WARNING)
                }
            }
        }
    }

    private fun ExecutionPolicy.NativeImageDaemon.withJdkHome(jdkHome: Path): ExecutionPolicy.NativeImageDaemon =
        toBuilder().apply { this[ExecutionPolicy.NativeImageDaemon.JDK_HOME] = jdkHome }.build()

    private fun CompilationOutcome.assertNativeImageDaemonConnectionWasCreated(wasCreated: Boolean) {
        assertLogContainsSubstringExactlyTimes(
            LogLevel.DEBUG,
            "successfully leased a compile session",
            if (wasCreated) 1 else 0,
        )
    }

    private fun CompilationOutcome.assertNativeImageDaemonWasStarted(times: Int) {
        assertLogContainsSubstringExactlyTimes(
            LogLevel.INFO,
            "starting the native image daemon as: ",
            times,
        )
    }

    private fun CompilationOutcome.assertNativeImageDaemonWasStartedWithJavaHome(javaHome: Path) {
        assertLogContainsSubstringExactlyTimes(
            LogLevel.INFO,
            "-Djava.home=${javaHome.toRealPath()} ",
            1,
        )
    }

    private companion object {
        val JDK_HOME_MISMATCH_WARNING =
            "(?s).*The '-jdk-home' compiler argument .* is ignored because the native image daemon runs with the JDK .*".toRegex()
    }
}
