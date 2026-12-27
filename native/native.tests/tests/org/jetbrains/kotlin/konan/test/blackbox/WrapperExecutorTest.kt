/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox

import org.jetbrains.kotlin.konan.test.blackbox.support.settings.WrapperExecutor
import org.jetbrains.kotlin.native.executors.ExecuteRequest
import org.jetbrains.kotlin.test.TestInfrastructureException
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@Tag("infrastructure")
@EnabledOnOs(OS.LINUX, OS.MAC)
class WrapperExecutorTest {
    @TempDir
    lateinit var root: File

    private fun executor(script: String): WrapperExecutor {
        val wrapper = root.resolve("my wrapper")
        wrapper.writeText("#!/bin/sh\n" + script.trimIndent() + "\n")
        assertTrue(wrapper.setExecutable(true))
        return WrapperExecutor(wrapper)
    }

    @Test
    fun preservesTheRequestAndPassesAnArgumentVector() {
        val executor = executor("""
            printf '%s\n' "${'$'}PWD" "${'$'}SDK_TEST" "${'$'}@"
            cat
            echo stderr >&2
            exit 23
        """)
        val dir = root.resolve("working directory").apply { mkdir() }
        val binary = root.resolve("test binary")
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val args = listOf("two words", "a; exit 0", "\$variable", "", "a'b")
        val request = ExecuteRequest(
            executableAbsolutePath = binary.absolutePath,
            workingDirectory = dir,
            args = args.toMutableList(),
            environment = mutableMapOf("SDK_TEST" to "my value"),
            stdin = "input".byteInputStream(),
            stdout = stdout,
            stderr = stderr,
            timeout = 10.seconds,
        )
        val result = executor.execute(request)
        assertEquals(23, result.exitCode)
        assertEquals(listOf(dir.canonicalPath, "my value", binary.absolutePath) + args + "input", stdout.toString().lines())
        assertEquals("stderr\n", stderr.toString())
        assertEquals(args, request.args)
        assertEquals(binary.absolutePath, request.executableAbsolutePath)
    }

    @Test
    fun usesTheBinaryParentByDefault() {
        val dir = root.resolve("bin").apply { mkdir() }
        val output = ByteArrayOutputStream()
        val response = executor("pwd -P").execute(ExecuteRequest(dir.resolve("program").absolutePath, stdout = output))
        assertEquals(0, response.exitCode)
        assertEquals(dir.canonicalPath, output.toString().trim())
    }

    @Test
    fun rejectsMissingCommands() {
        assertFailsWith<IllegalArgumentException> { WrapperExecutor(root.resolve("missing")) }
        assertFailsWith<IllegalArgumentException> { WrapperExecutor(root) }
    }

    @Test
    fun cannotStartWrapperIsAnInfrastructureError() {
        val wrapper = root.resolve("unusable")
        wrapper.writeText("#!/missing/interpreter\n")
        assertTrue(wrapper.setExecutable(true))
        val executor = WrapperExecutor(wrapper)
        assertFailsWith<TestInfrastructureException> { executor.execute(ExecuteRequest(root.resolve("program").absolutePath)) }
    }
}
