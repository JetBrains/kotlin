/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.js.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.lang.Boolean.getBoolean
import java.util.concurrent.TimeUnit

private val toolLogsEnabled: Boolean = getBoolean("kotlin.js.test.verbose")

class ExternalTool(val path: String) {
    fun run(vararg arguments: String, workingDirectory: File? = null): String {
        val command = arrayOf(path, *arguments)
        val processBuilder = ProcessBuilder(*command)

        if (workingDirectory != null) {
            processBuilder.directory(workingDirectory)
        }

        val process = processBuilder.start()

        val commandString = command.joinToString(" ") { escapeShellArgument(it) }
        if (toolLogsEnabled) {
            println(
                if (workingDirectory != null) {
                    "(cd '$workingDirectory' && $commandString)"
                } else {
                    commandString
                }
            )
        }

        val [stdout, stderr] = runBlocking(Dispatchers.IO) {
            // Read the streams concurrently: reading them one by one deadlocks if the process fills up the other pipe
            val stdout = async { dumpStream(process.inputStream) }
            val stderr = async { dumpStream(process.errorStream) }
            if (!process.waitFor(10, TimeUnit.MINUTES)) {
                process.destroyForcibly()
                error("Process has not finished in 10 minutes and was terminated: $commandString")
            }
            stdout.await() to stderr.await()
        }

        if (process.exitValue() != 0) {
            throw ScriptExecutionException(stdout, stderr)
        }

        return stdout
    }

    private fun dumpStream(stream: InputStream): String = buildString {
        val reader = BufferedReader(InputStreamReader(stream))
        while (true) {
            val line = reader.readLine() ?: break
            appendLine(line)
        }
    }
}

fun escapeShellArgument(arg: String): String =
    "'${arg.replace("'", "'\\''")}'"
