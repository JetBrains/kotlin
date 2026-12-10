/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.cli.test

import com.intellij.openapi.util.SystemInfo
import org.jetbrains.kotlin.cli.common.arguments.readArgumentsFromArgFile
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.test.services.JUnit5Assertions
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.utils.StringUtilsKt.convertLineSeparators
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInfo
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.jvm.optionals.getOrNull

abstract class AbstractKaptToolIntegrationTest {
    private lateinit var tmpdir: File
    private lateinit var testInfo: TestInfo

    // The JDK of the processes, if not the default one: JDK 8 for `javac` and `java`, and `JAVA_HOME` of the test for `kotlinc` and `kapt`
    private var jdkHome: File? = null

    protected open val classfileApt: Boolean get() = false

    @BeforeEach
    @OptIn(ExperimentalStdlibApi::class)
    fun setUp(testInfo: TestInfo) {
        this.testInfo = testInfo
        tmpdir = KtTestUtil.tmpDirForTest(
            testInfo.testClass.getOrNull()?.simpleName ?: "TEST",
            testInfo.displayName
        )
    }

    fun runTest(filePath: String) {
        val testDir = ForTestCompileRuntime.transformTestDataPath(filePath)
        val testFile = File(testDir, "build.txt")
        assert(testFile.isFile) { "build.txt doesn't exist" }

        testDir.listFiles()?.forEach { it.copyRecursively(File(tmpdir, it.name)) }
        doTestInTempDirectory(testFile, File(tmpdir, testFile.name))
    }

    private class GotResult(val actual: String) : RuntimeException()

    private fun doTestInTempDirectory(originalTestFile: File, testFile: File) {
        val sections = Section.parse(testFile)

        // Value classes (JEP 401) need a JDK with them, and preview class files can only be read by the JDK of the same feature version
        if (sections.any { it.name == VALHALLA_SECTION }) {
            Assumptions.assumeTrue(KtTestUtil.isJdkValhallaAvailable(), "The Valhalla JDK is not provided via JDK_VALHALLA")
            jdkHome = KtTestUtil.getJdkValhallaHome()
        }

        if (classfileApt) {
            val skipReason = sections.firstOrNull { it.name == SKIP_CLASSFILE_APT_SECTION }?.content
            Assumptions.assumeTrue(skipReason == null, skipReason)
        }

        for (section in sections) {
            try {
                when (section.name) {
                    "mkdir" -> section.args.forEach { File(tmpdir, it).mkdirs() }
                    "copy" -> copyFile(originalTestFile.parentFile, section.args)
                    "kotlinc" -> runKotlinDistBinary("kotlinc", section.args)
                    "kapt" -> runKotlinDistBinary("kapt", if (classfileApt) section.args + "-Kapt-classfile-apt=true" else section.args)
                    "javac" -> runJavac(section.args)
                    "java" -> runJava(section.args)
                    "output" -> {
                        val output = convertLineSeparators(File(tmpdir, "processOutput.txt").readText().trim())
                        val expected = convertLineSeparators(section.content.trim())
                        JUnit5Assertions.assertEquals(expected, output) {
                            "Output\"$output\" is different from the expected string \"$expected\""
                        }
                    }
                    "after", VALHALLA_SECTION, SKIP_CLASSFILE_APT_SECTION -> {}
                    "check-file-is-absent" -> checkFileIsAbsent(section.args)
                    else -> error("Unknown section name ${section.name}")
                }
            } catch (e: GotResult) {
                val actual = sections.replacingSection("after", e.actual).render()
                JUnit5Assertions.assertEqualsToFile(originalTestFile, actual)
                return
            } catch (e: Throwable) {
                throw RuntimeException("Section ${section.name} failed:\n${section.content}", e)
            }
        }
    }

    private fun checkFileIsAbsent(args: List<String>) {
        assert(args.size == 1)
        assert(!File(tmpdir, args[0]).exists()) { "File ${args[0]} should not exist" }
    }

    private fun copyFile(testDir: File, args: List<String>) {
        assert(args.size == 2)
        val source = File(testDir, args[0])
        val target = File(tmpdir, args[1]).also { it.parentFile.mkdirs() }
        source.copyRecursively(target)
    }

    private fun runKotlinDistBinary(name: String, args: List<String>) {
        val executableName = if (SystemInfo.isWindows) "$name.bat" else name
        val executablePath = File(ForTestCompileRuntime.distKotlincForTests(), "bin/$executableName").absolutePath
        runProcess(executablePath, args)
    }

    private fun runJavac(args: List<String>) {
        val executableName = if (SystemInfo.isWindows) "javac.exe" else "javac"
        val executablePath = File(jdkHome ?: KtTestUtil.getJdk8Home(), "bin/$executableName").absolutePath
        runProcess(executablePath, args)
    }

    private fun runJava(args: List<String>) {
        val outputFile = File(tmpdir, "javaOutput.txt")

        val executableName = if (SystemInfo.isWindows) "java.exe" else "java"
        val executablePath = File(jdkHome ?: KtTestUtil.getJdk8Home(), "bin/$executableName").absolutePath
        runProcess(executablePath, args, outputFile)

        throw GotResult(outputFile.takeIf { it.isFile }?.readText() ?: "")
    }

    private fun runProcess(executablePath: String, args: List<String>, outputFile: File = File(tmpdir, "processOutput.txt")) {
        fun err(message: String): Nothing = error("$message: ${testInfo.displayName} (${args.joinToString(" ")})")

        outputFile.delete()

        val transformedArgs = transformArguments(args).toTypedArray()
        val process = ProcessBuilder(executablePath, *transformedArgs).directory(tmpdir)
            .apply { jdkHome?.let { environment()["JAVA_HOME"] = it.absolutePath } }
            .inheritIO()
            .redirectError(ProcessBuilder.Redirect.to(outputFile))
            .redirectOutput(ProcessBuilder.Redirect.to(outputFile))
            .start()

        if (!process.waitFor(2, TimeUnit.MINUTES)) err("Process is still alive")
        if (process.exitValue() != 0) {
            throw GotResult(buildString {
                append("Return code: ").appendLine(process.exitValue()).appendLine()
                appendLine(outputFile.readText())
            })
        }
    }

    private fun transformArguments(args: List<String>): List<String> {
        return args.map {
            val arg = it
                .replace("%KOTLIN_STDLIB%", File(ForTestCompileRuntime.distKotlincForTests(), "lib/kotlin-stdlib.jar").absolutePath)
                .replace("%KOTLIN_COMPILER%", File(ForTestCompileRuntime.distKotlincForTests(), "lib/kotlin-compiler.jar").absolutePath)
            if (SystemInfo.isWindows && (arg.contains("=") || arg.contains(":") || arg.contains(";"))) {
                "\"" + arg + "\""
            } else {
                arg
            }
        }
    }
}

abstract class AbstractKaptToolClassfileAptIntegrationTest : AbstractKaptToolIntegrationTest() {
    override val classfileApt: Boolean get() = true
}

/**
 * Runs all the processes of a test on the Valhalla JDK (`JDK_VALHALLA`), and skips the test if it's not provided.
 */
private const val VALHALLA_SECTION = "valhalla"

/**
 * Skips the test in [AbstractKaptToolClassfileAptIntegrationTest]. The section's content is the reason.
 */
private const val SKIP_CLASSFILE_APT_SECTION = "skip-classfile-apt"

private val Section.args get() = readArgumentsFromArgFile(preprocessPathSeparators(content))

private fun preprocessPathSeparators(text: String): String = buildString {
    for (line in text.lineSequence()) {
        val transformed = if (line.startsWith("-cp ")) line.replace(':', File.pathSeparatorChar) else line
        appendLine(transformed)
    }
}
