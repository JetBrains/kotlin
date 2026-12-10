/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm

import org.jetbrains.kotlin.utils.PathUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * An empty Java source root does not make java-direct read the Java sources of the working directory: they stay unresolved,
 * the same as with a root without them, while the `.` root resolves them.
 */
class EmptyJavaSourceRootTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun emptyJavaSourceRootDoesNotAddTheWorkingDirectory() {
        val workingDirectory = tempDir.resolve("cwd")
        workingDirectory.resolve("empty").createDirectories()
        workingDirectory.resolve("pkg").createDirectories().resolve("Surprise.java").writeText("package pkg; public class Surprise {}")
        workingDirectory.resolve("Use.kt").writeText("fun f(x: pkg.Surprise) = x")

        for (javaSourceRoots in listOf("empty", "empty,")) {
            val [exitCode, output] = compileInForkedJvm(workingDirectory, javaSourceRoots)
            assertEquals(1, exitCode) { "-Xjava-source-roots=$javaSourceRoots: expected a compilation error:\n$output" }
            assertTrue("unresolved reference 'pkg'" in output) { "-Xjava-source-roots=$javaSourceRoots: expected unresolved pkg:\n$output" }
        }
        val [exitCode, output] = compileInForkedJvm(workingDirectory, ".")
        assertEquals(0, exitCode) { "-Xjava-source-roots=.: expected a successful compilation:\n$output" }
    }

    /**
     * The test cannot change its own working directory, so the compiler runs in a forked JVM working in [workingDirectory].
     * Returns its exit code and output. The arguments go through an argument file, as the test classpath can exceed the
     * Windows command line length limit.
     */
    private fun compileInForkedJvm(workingDirectory: Path, javaSourceRoots: String): Pair<Int, String> {
        val javaHome = System.getProperty("java.home")
        val javaExecutable = File(javaHome, "bin/java.exe").takeIf(File::exists)
            ?: File(javaHome, "bin/java").takeIf(File::exists)
            ?: error("Can't find 'java' executable in $javaHome")
        val output = Files.createTempFile(tempDir, "forked-jvm", ".txt")
        val argumentFile = Files.createTempFile(tempDir, "forked-jvm", ".args.txt")
        val arguments = listOf(
            "-cp", System.getProperty("java.class.path"),
            K2JVMCompiler::class.java.name,
            "Use.kt",
            "-d", "out",
            "-kotlin-home", PathUtil.kotlinPathsForDistDirectory.homePath.absolutePath,
            "-Xjava-direct",
            "-Xjava-source-roots=$javaSourceRoots",
        )
        // Quoted, as the `java` launcher splits argument files at whitespace and treats backslashes in quotes as escapes
        argumentFile.writeText(arguments.joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" })
        val process = ProcessBuilder(javaExecutable.absolutePath, "@$argumentFile")
            .directory(workingDirectory.toFile())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile())
            .start()
        val finished = process.waitFor(3, TimeUnit.MINUTES)
        if (!finished) process.destroyForcibly()
        assertTrue(finished, "the forked JVM did not finish in 3 minutes")
        return process.exitValue() to output.readText()
    }
}
