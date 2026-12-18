/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.wasm.test.tools

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.lang.Boolean.getBoolean
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private val toolLogsEnabled: Boolean = getBoolean("kotlin.js.test.verbose")

/** How long a single run of an external tool (e.g. a Wasm VM) may take before it is considered hanging and terminated. */
private const val PROCESS_TIMEOUT_MINUTES = 10L

/** How long to wait for the rest of the output of a terminated process. */
private const val OUTPUT_READER_JOIN_TIMEOUT_MILLIS = 10_000L

/** The export that runs box(). This function's behavior changes depending on the grouping test infrastructure. */
internal const val WASI_BOX_ENTRY_EXPORT = "startTest"

internal sealed class WasmVM(
    val property: String,
    val entryPointIsJsFile: Boolean
) {
    protected val tool = ExternalTool(System.getProperty(property))
    val vmName: String
        get() = javaClass.simpleName

    abstract fun run(
        entryFile: String,
        jsFiles: List<String>,
        workingDirectory: File?,
        useNewExceptionHandling: Boolean = false,
        useStackSwitching: Boolean = false,
        toolArgs: List<String> = emptyList(),
        wasiEntryExport: String = WASI_BOX_ENTRY_EXPORT,
    ): String

    object V8 : WasmVM(property = "javascript.engine.path.V8", entryPointIsJsFile = true) {
        override fun run(
            entryFile: String,
            jsFiles: List<String>,
            workingDirectory: File?,
            useNewExceptionHandling: Boolean,
            useStackSwitching: Boolean,
            toolArgs: List<String>,
            wasiEntryExport: String,
        ) =
            tool.run(
                *toolArgs.toTypedArray(),
                *jsFiles.toTypedArray(),
                "--module",
                *if (useNewExceptionHandling) arrayOf("--no-experimental-wasm-legacy-eh") else emptyArray(),
                *if (useStackSwitching) arrayOf("--experimental-wasm-wasmfx") else emptyArray(),
                entryFile,
                workingDirectory = workingDirectory,
            )
    }

    object SpiderMonkey : WasmVM(property = "javascript.engine.path.SpiderMonkey", entryPointIsJsFile = true) {
        override fun run(
            entryFile: String,
            jsFiles: List<String>,
            workingDirectory: File?,
            useNewExceptionHandling: Boolean,
            useStackSwitching: Boolean,
            toolArgs: List<String>,
            wasiEntryExport: String,
        ) =
            tool.run(
                *toolArgs.toTypedArray(),
                "--wasm-verbose",
                *jsFiles.flatMap { listOf("-f", it) }.toTypedArray(),
                "--module=$entryFile",
                workingDirectory = workingDirectory,
            )
    }

    object JavaScriptCore : WasmVM(property = "javascript.engine.path.JavaScriptCore", entryPointIsJsFile = true) {
        override fun run(
            entryFile: String,
            jsFiles: List<String>,
            workingDirectory: File?,
            useNewExceptionHandling: Boolean,
            useStackSwitching: Boolean,
            toolArgs: List<String>,
            wasiEntryExport: String,
        ) =
            tool.run(
                *toolArgs.toTypedArray(),
                *jsFiles.toTypedArray(),
                "--module-file=$entryFile",
                workingDirectory = workingDirectory,
            )
    }

    object Wasmtime : WasmVM(property = "wasm.engine.path.Wasmtime", entryPointIsJsFile = false) {
        override fun run(
            entryFile: String,
            jsFiles: List<String>,
            workingDirectory: File?,
            useNewExceptionHandling: Boolean,
            useStackSwitching: Boolean,
            toolArgs: List<String>,
            wasiEntryExport: String,
        ) =
            tool.run(
                *toolArgs.toTypedArray(),
                *if (useStackSwitching) arrayOf("-W", "stack-switching") else emptyArray(),
                "--invoke",
                wasiEntryExport,
                entryFile,
                workingDirectory = workingDirectory,
            )
    }

    object NodeJs : WasmVM(property = "wasm.javascript.engine.path.NodeJs", entryPointIsJsFile = true) {
        override fun run(
            entryFile: String,
            jsFiles: List<String>,
            workingDirectory: File?,
            useNewExceptionHandling: Boolean,
            useStackSwitching: Boolean,
            toolArgs: List<String>,
            wasiEntryExport: String,
        ) =
            tool.run(
                *toolArgs.toTypedArray(),
                *if (useNewExceptionHandling) arrayOf("--no-experimental-wasm-legacy-eh", "--experimental-wasm-exnref") else emptyArray(),
                *jsFiles.toTypedArray(),
                entryFile,
                workingDirectory = workingDirectory
            )
    }
}

internal class ExternalTool(val path: String) {
    fun run(vararg arguments: String, workingDirectory: File? = null): String {
        val command = arrayOf(path, *arguments)
        val processBuilder = ProcessBuilder(*command)
            .redirectErrorStream(true)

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

        // Read the output on a separate thread, so that a VM which hangs without closing its output cannot block the test
        // forever: the wait for the process below is bounded instead.
        val stdout = StringBuffer()
        val outputReader = thread(name = "ExternalTool output reader", isDaemon = true) {
            BufferedReader(InputStreamReader(process.inputStream)).forEachLine { stdout.appendLine(it) }
        }

        if (!process.waitFor(PROCESS_TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            outputReader.join(OUTPUT_READER_JOIN_TIMEOUT_MILLIS)
            throw ExternalToolFailure(
                "Command \"$commandString\" has not finished in $PROCESS_TIMEOUT_MINUTES minutes and was terminated " +
                        "in working dir \"$workingDirectory\"\nOUTPUT:\n$stdout\n---",
                output = stdout.toString(),
            )
        }
        // The JDK closes the output of a process once the process has exited, so the reader finishes promptly now.
        outputReader.join()

        val exitValue = process.exitValue()
        if (exitValue != 0) {
            throw ExternalToolFailure(
                "Command \"$commandString\" terminated with exit code $exitValue in working dir \"$workingDirectory\"\nOUTPUT:\n$stdout\n---",
                output = stdout.toString(),
            )
        }

        return stdout.toString()
    }
}

internal fun escapeShellArgument(arg: String): String =
    "'${arg.replace("'", "'\\''")}'"

/**
 * A process that exited with a non-zero code. [output] is what it printed before, as captured: a crashed VM's output is
 * still evidence of what ran, so it is kept apart from the message instead of having to be cut out of it again.
 */
internal class ExternalToolFailure(message: String, val output: String) : AssertionError(message)
