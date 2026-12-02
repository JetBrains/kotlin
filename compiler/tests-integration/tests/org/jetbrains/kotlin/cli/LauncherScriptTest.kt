/*
 * Copyright 2010-2015 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.cli

import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.cli.metadata.KotlinMetadataCompiler
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.test.CompilerTestUtil
import org.jetbrains.kotlin.test.KotlinTestUtils
import org.jetbrains.kotlin.test.TestCaseWithTmpdir
import org.jetbrains.kotlin.test.testFramework.KtUsefulTestCase.assertExists
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.utils.PathUtil
import com.intellij.openapi.util.SystemInfo
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import kotlin.collections.mapOf

class LauncherScriptTest : TestCaseWithTmpdir() {
    private fun runProcess(
        executableName: String,
        vararg args: String,
        checkStdout: (String) -> Unit,
        checkStderr: (String) -> Unit,
        expectedExitCode: Int,
        workDirectory: File? = null,
        environment: Map<String, String> = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath),
        launcherFile: File? = null,
    ) {
        CliProcessUtils.runProcess(
            executableName,
            *args,
            checkStdout = checkStdout,
            checkStderr = checkStderr,
            expectedExitCode = expectedExitCode,
            workDirectory = workDirectory,
            environment = environment,
            testDataDirectory = testDataDirectory,
            tmpdir = tmpdir,
            launcherFile = launcherFile,
        )
    }

    private fun runProcess(
        executableName: String,
        vararg args: String,
        expectedStdout: String = "",
        expectedStderr: String = "",
        expectedExitCode: Int = 0,
        workDirectory: File? = null,
        environment: Map<String, String> = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath),
        launcherFile: File? = null,
    ): Unit = runProcess(
        executableName,
        *args,
        expectedStdout = expectedStdout,
        expectedStderr = CliProcessUtils.ExpectedText.ExactMatch(expectedStderr),
        expectedExitCode = expectedExitCode,
        workDirectory = workDirectory,
        environment = environment,
        launcherFile = launcherFile,
    )

    private fun runProcess(
        executableName: String,
        vararg args: String,
        expectedStdout: String = "",
        expectedStderr: CliProcessUtils.ExpectedText,
        expectedExitCode: Int = 0,
        workDirectory: File? = null,
        environment: Map<String, String> = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath),
        launcherFile: File? = null,
    ): Unit = CliProcessUtils.runProcess(
        executableName,
        *args,
        expectedStdout = expectedStdout,
        expectedStderr = expectedStderr,
        expectedExitCode = expectedExitCode,
        workDirectory = workDirectory,
        environment = environment,
        testDataDirectory = testDataDirectory,
        tmpdir = tmpdir,
        launcherFile = launcherFile,
    )

    private fun String.toPattern(): CliProcessUtils.ExpectedText.Pattern =
        CliProcessUtils.ExpectedText.Pattern(trimMargin().toRegex())

    private val testDataDirectory: String
        get() = ForTestCompileRuntime.transformTestDataPath("compiler/tests-integration/testData/launcher").absolutePath

    private fun kotlincInProcess(vararg args: String) {
        val [output, exitCode] = AbstractCliTest.executeCompilerGrabOutput(K2JVMCompiler(), args.toList())
        if (exitCode != ExitCode.OK) error("Failed to compile: ${args.joinToString(" ")}\nOutput:\n$output")
    }

    private fun metadataCompilerInProcess(vararg args: String) {
        val [output, exitCode] = AbstractCliTest.executeCompilerGrabOutput(KotlinMetadataCompiler(), args.toList())
        if (exitCode != ExitCode.OK) error("Failed to compile: ${args.joinToString(" ")}\nOutput:\n$output")
    }

    @Test
    fun testKotlincSimple() {
        runProcess(
            "kotlinc",
            "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path
        )
    }

    @Test
    fun testKotlincJvmSimple() {
        runProcess(
            "kotlinc-jvm",
            "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path
        )
    }

    @Test
    fun testKotlinJvmContextClassLoader() {
        val kotlinTestJar = File(PathUtil.kotlinPathsForDistDirectory.homePath, "lib/kotlin-test.jar")
        assertTrue(kotlinTestJar.exists()) { "kotlin-main-kts.jar not found, run dist task: ${kotlinTestJar.absolutePath}" }
        kotlincInProcess(
            K2JVMCompilerArguments::classpath.cliArgument, kotlinTestJar.path,
            "$testDataDirectory/contextClassLoaderTester.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path
        )

        runProcess(
            "kotlinr",
            K2JVMCompilerArguments::classpath.cliArgument, listOf(tmpdir.path, kotlinTestJar.path).joinToString(File.pathSeparator),
            "ContextClassLoaderTester",
            expectedStdout = "${kotlinTestJar.name}\n"
        )
    }

    @Test
    fun testKotlincJsSimple() {
        runProcess(
            "kotlinc-js",
            "$testDataDirectory/emptyMain.kt",
            K2JSCompilerArguments::suppressWarnings.cliArgument,
            K2JSCompilerArguments::libraries.cliArgument,
            PathUtil.kotlinPathsForCompiler.jsStdLibKlibPath.absolutePath,
            K2JSCompilerArguments::nopack.cliArgument,
            K2JSCompilerArguments::outputDir.cliArgument,
            tmpdir.path,
            K2JSCompilerArguments::moduleName.cliArgument,
            "out",
            environment = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        )
    }

    @Test
    fun testKotlincWasmSimple() {
        runProcess(
            "kotlinc-wasm",
            "$testDataDirectory/emptyMain.kt",
            KotlinWasmCompilerArguments::suppressWarnings.cliArgument,
            KotlinWasmCompilerArguments::libraries.cliArgument(PathUtil.kotlinPathsForCompiler.wasmJsStdLibKlibPath.absolutePath),
            KotlinWasmCompilerArguments::nopack.cliArgument,
            KotlinWasmCompilerArguments::outputDir.cliArgument(tmpdir.path),
            KotlinWasmCompilerArguments::moduleName.cliArgument("out"),
            environment = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        )
    }

    @Test
    fun testKotlinNoReflect() {
        kotlincInProcess("$testDataDirectory/reflectionUsage.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)

        runProcess(
            "kotlinr",
            K2JVMCompilerArguments::classpath.cliArgument, tmpdir.path,
            K2JVMCompilerArguments::noReflect.cliArgument,
            "ReflectionUsageKt",
            expectedStdout = "no reflection"
        )
    }

    @Test
    fun testDoNotAppendCurrentDirToNonEmptyClasspath() {
        kotlincInProcess("$testDataDirectory/helloWorld.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)

        runProcess("kotlinr", "test.HelloWorldKt", expectedStdout = "Hello!\n", workDirectory = tmpdir)

        val emptyDir = KotlinTestUtils.tmpDirForTest(testInfo)
        runProcess(
            "kotlinr",
            K2JVMCompilerArguments::classpath.cliArgument, emptyDir.path,
            "test.HelloWorldKt",
            expectedStderr = "error: could not find or load main class test.HelloWorldKt\n",
            expectedExitCode = 1,
            workDirectory = tmpdir
        )
    }

    @Test
    fun testLegacyAssert() {
        kotlincInProcess(
            "$testDataDirectory/legacyAssertDisabled.kt",
            K2JVMCompilerArguments::assertionsMode.cliArgument("legacy"),
            K2JVMCompilerArguments::destination.cliArgument,
            tmpdir.path
        )

        runProcess("kotlinr", "LegacyAssertDisabledKt", "-J-da:kotlin._Assertions", workDirectory = tmpdir)

        kotlincInProcess(
            "$testDataDirectory/legacyAssertEnabled.kt",
            K2JVMCompilerArguments::assertionsMode.cliArgument("legacy"),
            K2JVMCompilerArguments::destination.cliArgument,
            tmpdir.path
        )

        runProcess("kotlinr", "LegacyAssertEnabledKt", "-J-ea:kotlin._Assertions", workDirectory = tmpdir)
    }

    @Test
    fun testProperty() {
        kotlincInProcess("$testDataDirectory/property.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)

        runProcess(
            "kotlinr", "PropertyKt", "-Dresult=OK",
            workDirectory = tmpdir, expectedStdout = "OK\n"
        )
    }

    @Test
    fun testHowToRunClassFile() {
        kotlincInProcess("$testDataDirectory/helloWorld.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)

        runProcess(
            "kotlinr", "-howtorun", "jar", "test.HelloWorldKt", workDirectory = tmpdir,
            expectedExitCode = 1,
            expectedStderr = "error: could not read manifest from test.HelloWorldKt: test.HelloWorldKt\n"
        )
        runProcess("kotlinr", "-howtorun", "classfile", "test.HelloWorldKt", expectedStdout = "Hello!\n", workDirectory = tmpdir)
    }

    @Test
    fun testKotlincJdk17() {
        val jdk17 = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        runProcess(
            "kotlinc", "$testDataDirectory/helloWorld.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            environment = jdk17,
        )

        runProcess(
            "kotlinr", "-e", "listOf('O'.toString() + 'K')",
            expectedStdout = "[OK]\n", environment = jdk17,
        )
    }

    @Test
    fun testEmptyJArgument() {
        runProcess(
            "kotlinc",
            "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            "-J", expectedStdout = "error: empty -J argument\n",
            expectedExitCode = 1
        )
    }

    /**
     * See: [org.jetbrains.kotlin.cli.common.messages.MessageRenderer.GRADLE_STYLE]
     */
    @Test
    fun testCompilerErrorUseSitePreview() {
        runProcess(
            "kotlinc",
            "$testDataDirectory/typeMismatch.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            "-J-Dorg.jetbrains.kotlin.cliMessageRenderer=GradleStyle",
            expectedStderr = $$"""
                e: file://$TESTDATA_DIR$/typeMismatch.kt:3:31 initializer type mismatch: expected 'String', actual 'Int'.
                fun main() { val text: String = 42 }
                                              ^
            """.trimIndent(),
            expectedExitCode = 1
        )
    }

    @Test
    fun testNoClassDefFoundErrorWhenClassInDefaultPackage() {
        val testDir = File("$tmpdir/test")

        kotlincInProcess("$testDataDirectory/defaultPackage.kt", K2JVMCompilerArguments::destination.cliArgument, testDir.path)
        assertExists(File("${testDir.path}/DefaultPackageKt.class"))

        runProcess(
            "kotlinr", "test.DefaultPackageKt", workDirectory = tmpdir, expectedExitCode = 1,
            expectedStderr = """
            |error: could not find or load main class test\.DefaultPackageKt
            |Caused by: java\.lang\.NoClassDefFoundError: .*DefaultPackageKt \(wrong name: .*DefaultPackageKt\)
        """.toPattern()
        )
    }

    @Test
    fun testNoClassDefFoundErrorWhenClassNotInDefaultPackage() {
        val testDir = File("$tmpdir/test")

        kotlincInProcess("$testDataDirectory/helloWorld.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)
        assertExists(File("${testDir.path}/HelloWorldKt.class"))

        runProcess(
            "kotlinr", "HelloWorldKt", workDirectory = testDir, expectedExitCode = 1,
            expectedStderr = """
            |error: could not find or load main class HelloWorldKt
            |Caused by: java\.lang\.NoClassDefFoundError: .*HelloWorldKt \(wrong name: .*HelloWorldKt\)
        """.toPattern()
        )
    }

    /**
     * A class whose full qualified name is `DefaultPackageKt` and is located in path `$tmpdir/test/DefaultPackageKt.class`
     */
    @Test
    fun testRunClassFileWithExtensionInDefaultPackage() {
        val subDir = File("$tmpdir/test/sub").apply { mkdirs() }
        val testDir = File("$tmpdir/test")

        kotlincInProcess("$testDataDirectory/defaultPackage.kt", K2JVMCompilerArguments::destination.cliArgument, testDir.path)
        assertExists(File("${testDir.path}/DefaultPackageKt.class"))

        runProcess(
            "kotlinr", "test/DefaultPackageKt.class", workDirectory = tmpdir, expectedExitCode = 1,
            expectedStderr = """
            |error: could not find or load main class test\.DefaultPackageKt
            |Caused by: java\.lang\.NoClassDefFoundError: .*DefaultPackageKt \(wrong name: .*DefaultPackageKt\)
        """.toPattern()
        )

        runProcess("kotlinr", "DefaultPackageKt.class", expectedStdout = "ok", workDirectory = testDir)
        runProcess("kotlinr", "./sub/../DefaultPackageKt.class", expectedStdout = "ok", workDirectory = testDir)
        runProcess(
            "kotlinr", "../DefaultPackageKt.class", expectedExitCode = 1,
            expectedStderr = "error: could not find or load main class ../DefaultPackageKt.class\n",
            workDirectory = subDir
        )
    }

    /**
     * A class whose full qualified name is `test.HelloWorldKt` and is located in path `$tmpdir/test/HelloWorldKt.class`
     */
    @Test
    fun testRunClassFileWithExtensionNotInDefaultPackage() {
        val subDir = File("$tmpdir/test/sub").apply { mkdirs() }
        val testDir = File("$tmpdir/test")

        kotlincInProcess("$testDataDirectory/helloWorld.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path)
        assertExists(File("${testDir.path}/HelloWorldKt.class"))

        runProcess("kotlinr", "test/HelloWorldKt.class", expectedStdout = "Hello!\n", workDirectory = tmpdir)
        runProcess(
            "kotlinr", "test.HelloWorldKt.class", expectedExitCode = 1,
            expectedStderr = "error: could not find or load main class test.HelloWorldKt.class\n",
            workDirectory = tmpdir
        )
        runProcess("kotlinr", "test/sub/../../test/HelloWorldKt.class", expectedStdout = "Hello!\n", workDirectory = tmpdir)
        runProcess(
            "kotlinr", "./HelloWorldKt.class", workDirectory = testDir, expectedExitCode = 1,
            expectedStderr = """
            |error: could not find or load main class HelloWorldKt
            |Caused by: java\.lang\.NoClassDefFoundError: .*HelloWorldKt \(wrong name: .*HelloWorldKt\)
        """.toPattern()
        )
        runProcess(
            "kotlinr", "HelloWorldKt.class", workDirectory = testDir, expectedExitCode = 1,
            expectedStderr = """
            |error: could not find or load main class HelloWorldKt
            |Caused by: java\.lang\.NoClassDefFoundError: .*HelloWorldKt \(wrong name: .*HelloWorldKt\)
        """.toPattern()
        )
        runProcess(
            "kotlinr", "../HelloWorldKt.class", expectedExitCode = 1,
            expectedStderr = "error: could not find or load main class ../HelloWorldKt.class\n",
            workDirectory = subDir
        )
    }

    @Test
    fun testKotlinUseJdkModuleFromMainClass() {
        val jdk17 = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        runProcess(
            "kotlinc", "$testDataDirectory/jdkModuleUsage.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            environment = jdk17,
        )
        runProcess(
            "kotlinr", K2JVMCompilerArguments::classpath.cliArgument, tmpdir.path, "test.JdkModuleUsageKt",
            expectedStdout = "interface java.sql.Driver\n",
            environment = jdk17,
        )
    }

    @Test
    fun testKotlinUseJdkModuleFromJar() {
        val jdk17 = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        val output = tmpdir.resolve("out.jar")
        runProcess(
            "kotlinc", "$testDataDirectory/jdkModuleUsage.kt", K2JVMCompilerArguments::destination.cliArgument, output.path,
            environment = jdk17,
        )
        runProcess(
            "kotlinr", output.path,
            expectedStdout = "interface java.sql.Driver\n",
            environment = jdk17,
        )
    }

    @Test
    fun testInterpreterClassLoader() {
        runProcess(
            "kotlinc", "$testDataDirectory/interpreterClassLoader.kt", K2JVMCompilerArguments::destination.cliArgument, tmpdir.path
        )
    }

    @Test
    fun testImplicitModularJdk() {
        // see KT-54337
        val moduleInfo = tmpdir.resolve("module-info.java").apply {
            writeText(
                """
                    module test {
                        requires kotlin.stdlib;
                    }
                """.trimIndent()
            )
        }
        val testKt = tmpdir.resolve("test.kt").apply {
            writeText("fun main() {}")
        }
        val jdk17 = mapOf("JAVA_HOME" to KtTestUtil.getJdk17Home().absolutePath)
        runProcess(
            "kotlinc", moduleInfo.absolutePath, testKt.absolutePath, K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            environment = jdk17,
            expectedExitCode = 0,
            expectedStdout = "",
            expectedStderr = ""
        )
    }

    @Test
    fun testPre17RuntimeJdk() {
        runProcess(
            "kotlinc",
            "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            environment = mapOf("JAVA_HOME" to KtTestUtil.getJdk11Home().absolutePath),
            expectedStderr = "error: running Kotlin compiler using JDK 11 will not be supported in future versions of Kotlin. Consider upgrading to at least JDK 17. See https://jb.gg/kotlin-compiler-jdk-17-migration for more details.",
            expectedExitCode = 1,
        )
    }

    @Test
    fun testPre17RuntimeJdkTemporarilyPreserved() {
        runProcess(
            "kotlinc",
            "-Xallow-pre-17-runtime-jdk", "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            environment = mapOf("JAVA_HOME" to KtTestUtil.getJdk11Home().absolutePath),
            expectedStderr = "error: running Kotlin compiler using JDK 11 will not be supported in future versions of Kotlin. Consider upgrading to at least JDK 17. See https://jb.gg/kotlin-compiler-jdk-17-migration for more details.\n" +
                    "warning: the argument '-Xallow-pre-17-runtime-jdk' was removed in Kotlin 2.5.20. It has no effect.",
            expectedExitCode = 1,
        )
    }

    @Test
    fun testK2ClassPathWithRelativeDir() {
        val file1kt = tmpdir.resolve("file1.kt").apply {
            writeText("class C")
        }
        CompilerTestUtil.executeCompilerAssertSuccessful(
            K2JVMCompiler(),
            listOf(
                K2JVMCompilerArguments::destination.cliArgument,
                tmpdir.absolutePath,
                CommonCompilerArguments::languageVersion.cliArgument,
                LanguageVersion.FIRST_NON_DEPRECATED.versionString,
                file1kt.absolutePath
            )
        )
        val file2kt = tmpdir.resolve("file1.kt").apply {
            writeText("val c = C()")
        }
        runProcess(
            "kotlinc",
            K2JVMCompilerArguments::classpath.cliArgument,
            ".",
            K2JVMCompilerArguments::destination.cliArgument,
            ".",
            CommonCompilerArguments::languageVersion.cliArgument,
            LanguageVersion.FIRST_NON_DEPRECATED.versionString,
            file2kt.absolutePath,
            workDirectory = tmpdir,
            expectedStdout = "",
        )
    }

    @Test
    fun testKotlinSimple() {
        runProcess("kotlinc", "$testDataDirectory/helloWorld.kt", "-d", tmpdir.path)
        runProcess(
            "kotlinr",
            "-cp", tmpdir.path,
            "test.HelloWorldKt",
            expectedStdout = "Hello!\n"
        )
    }

    @Test
    fun testKotlinExecutableIsdeprecated() {
        runProcess("kotlinc", "$testDataDirectory/helloWorld.kt", "-d", tmpdir.path)
        runProcess(
            "kotlin",
            "-cp", tmpdir.path,
            "test.HelloWorldKt",
            expectedStdout = "Hello!\n",
            expectedStderr = "warning: the 'kotlin' executable is deprecated; use 'kotlinr' instead to avoid ambiguity with the Kotlin toolchain's 'kotlin' command.\n"
        )
    }

    @Test
    fun testKotlinFromJar() {
        val jarFile = File(tmpdir, "out.jar").path
        runProcess("kotlinc", "$testDataDirectory/helloWorld.kt", "-d", jarFile)
        runProcess(
            "kotlinr",
            "-cp", jarFile,
            "test.HelloWorldKt",
            expectedStdout = "Hello!\n"
        )
    }

    @Test
    fun testPassSystemProperties() {
        runProcess("kotlinc", "$testDataDirectory/systemProperties.kt", "-d", tmpdir.path)
        runProcess(
            "kotlinr",
            "-cp", tmpdir.path,
            "-Dfoo.name=foo.value",
            "-J-Dbar.name=bar.value",
            "test.SystemPropertiesKt",
            expectedStdout = "foo.name=foo.value\nbar.name=bar.value\n"
        )
    }

    @Test
    fun testSanitizedStackTrace() {
        runProcess("kotlinc", "$testDataDirectory/throwException.kt", "-d", tmpdir.path)
        runProcess(
            "kotlinr",
            "-cp", tmpdir.path,
            "test.ThrowExceptionKt",
            expectedExitCode = 1,
            expectedStderr = """
Exception in thread "main" java.lang.RuntimeException: RE
	at test.ThrowExceptionKt.f7(throwException.kt:40)
	at test.ThrowExceptionKt.f8(throwException.kt:45)
	at test.ThrowExceptionKt.f9(throwException.kt:49)
	at test.ThrowExceptionKt.main(throwException.kt:53)
Caused by: java.lang.IllegalStateException: ISE
	at test.ThrowExceptionKt.f4(throwException.kt:23)
	at test.ThrowExceptionKt.f5(throwException.kt:28)
	at test.ThrowExceptionKt.f6(throwException.kt:32)
	at test.ThrowExceptionKt.f7(throwException.kt:37)
	... 3 more
Caused by: java.lang.AssertionError: assert
	at test.ThrowExceptionKt.f1(throwException.kt:7)
	at test.ThrowExceptionKt.f2(throwException.kt:11)
	at test.ThrowExceptionKt.f3(throwException.kt:15)
	at test.ThrowExceptionKt.f4(throwException.kt:20)
	... 6 more
""".trimStart()
        )
    }

    @Test
    fun testColorAlwaysProperty() {
        val testKt = tmpdir.resolve("test.kt").apply {
            writeText("val result: String = 42")
        }
        runProcess(
            "kotlinc", "-Dkotlin.colors.enabled=always", testKt.absolutePath, K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            expectedExitCode = 1,
            expectedStdout = "",
            expectedStderr = $$"""
                $TMP_DIR$/test.kt:1:20: [1;31merror: [0;0m[1minitializer type mismatch: expected 'String', actual 'Int'.[m
                val result: String = 42
                                   ^
                
            """.trimIndent(),
        )
    }

    @Test
    fun testKaptVersion() {
        val info = $$"info: kotlinc-jvm $VERSION$ (JRE $JVM_VERSION$)\n"
        runProcess("kapt", "-version", expectedStderr = info)
    }

    @Test
    fun testStackOverflowWithBigLimit() {
        val code = buildString {
            appendLine("class Foo() {")
            append("    val i = ")
            val pluses = (1..700).joinToString(separator = " + ") { "1" }
            appendLine(pluses)
            appendLine("}")
        }
        val file = tmpdir.resolve("test.kt").also { it.writeText(code) }
        runProcess(
            "kotlinc", "-J-Xss1m", file.absolutePath,
            expectedExitCode = 2,
            checkStdout = { stdOut -> assertTrue(stdOut.isBlank()) },
            checkStderr = { stdErr ->
                assertFalse(stdErr.contains("java.lang.NoClassDefFoundError"))
                assertTrue(stdErr.contains("java.lang.StackOverflowError"))
            },
        )
    }

    /**
     * A classpath entry containing a space must reach the compiler as a plain path, not percent-encoded.
     *
     * The runner keeps the classpath as a list of [java.net.URL]s, so a space becomes `%20`; if that encoding is not undone
     * before the classpath is passed to the compiler, every affected entry is reported as a non-existent location.
     */
    @Test
    fun testClasspathEntryWithSpaces() {
        val dirWithSpaces = tmpdir.resolve("dir with spaces")
        kotlincInProcess(
            "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, dirWithSpaces.path
        )

        // `-e` goes through the compiler, unlike running a main class, which loads the classpath URLs directly.
        runProcess(
            "kotlinr",
            K2JVMCompilerArguments::classpath.cliArgument, dirWithSpaces.path,
            "-e", "test.main()",
            expectedStdout = "Hello!\n",
        )
    }

    /**
     * `findKotlinHome` in the launcher script resolves symlinks by hand, and must not break if the path of the symlink
     * itself contains a space.
     */
    @Test
    fun testLauncherSymlinkedIntoDirectoryWithSpaces() {
        assumeFalse(SystemInfo.isWindows, "The launcher is a bash script")

        val symlink = tmpdir.resolve("dir with spaces").apply { mkdirs() }.resolve("kotlinc")
        Files.createSymbolicLink(
            symlink.toPath(),
            File(PathUtil.kotlinPathsForDistDirectory.homePath, "bin/kotlinc").absoluteFile.toPath()
        )

        runProcess(
            "kotlinc", "$testDataDirectory/helloWorld.kt",
            K2JVMCompilerArguments::destination.cliArgument, tmpdir.path,
            launcherFile = symlink,
        )
    }

    @Test
    fun testSeparateCompilationWithMismatchedDependencies() {
        val libCommonSource = tmpdir.resolve("libCommon.kt").apply {
            writeText(
                """
                    expect class Some {
                        fun foo(x: Any)
                    }
                """.trimIndent()
            )
        }
        val libCommonKlib = tmpdir.resolve("libCommon.klib")
        metadataCompilerInProcess(
            libCommonSource.path,
            CommonCompilerArguments::multiPlatform.cliArgument,
            K2MetadataCompilerArguments::classpath.cliArgument, ForTestCompileRuntime.stdlibCommonForTests().path,
            K2MetadataCompilerArguments::destination.cliArgument, libCommonKlib.path,
        )

        val libCommonForPlatformSource = tmpdir.resolve("libCommonForPlatform.kt").apply {
            writeText(
                """
                    expect class Some {
                        fun foo(x: String)
                    }
                """.trimIndent()
            )
        }
        val libPlatformSource = tmpdir.resolve("libPlatform.kt").apply {
            writeText(
                """
                    actual class Some {
                        actual fun foo(x: String) {}
                    }
                """.trimIndent()
            )
        }
        val libPlatformJar = tmpdir.resolve("libPlatform.jar")
        kotlincInProcess(
            libCommonForPlatformSource.path,
            libPlatformSource.path,
            CommonCompilerArguments::multiPlatform.cliArgument,
            CommonCompilerArguments::commonSources.cliArgument(libCommonForPlatformSource.path),
            K2JVMCompilerArguments::destination.cliArgument, libPlatformJar.path,
        )

        val commonSource = tmpdir.resolve("common.kt").apply {
            writeText(
                """
                    fun test(s: Some) {
                        s.foo("hello")
                    }
                """.trimIndent()
            )
        }

        val [output, exitCode] = AbstractCliTest.executeCompilerGrabOutput(
            K2JVMCompiler(),
            listOf(
                commonSource.path,
                CommonCompilerArguments::multiPlatform.cliArgument,
                CommonCompilerArguments::separateKmpCompilationScheme.cliArgument,
                CommonCompilerArguments::fragments.cliArgument("common"),
                CommonCompilerArguments::fragments.cliArgument("platform"),
                CommonCompilerArguments::fragmentSources.cliArgument("common:${commonSource.path}"),
                CommonCompilerArguments::fragmentRefines.cliArgument("platform:common"),
                CommonCompilerArguments::fragmentDependencies.cliArgument("common:${libCommonKlib.path}"),
                CommonCompilerArguments::fragmentDependencies.cliArgument("common:${ForTestCompileRuntime.stdlibCommonForTests().path}"),
                K2JVMCompilerArguments::classpath.cliArgument, libPlatformJar.path,
                K2JVMCompilerArguments::destination.cliArgument, File(tmpdir, "out").path,
            )
        )

        assertTrue(exitCode != ExitCode.OK) {
            "Expected compilation to fail due to mismatched common/platform dependencies, but it succeeded.\nOutput:\n$output"
        }

        val exceptionMessage = "exception: java.lang.IllegalStateException: Actualization of common dependencies failed on"
        assertFalse(exceptionMessage in output) { "Output:\n$output" }
        val errorMessage = "error: the binary declaration 'Some.foo' from '<regular dependencies of <common>>' doesn't match the binary declaration 'Some.foo' from '<regular dependencies of main>' because parameter types are different."
        assertTrue(errorMessage in output) { "Output:\n$output" }
    }
}
