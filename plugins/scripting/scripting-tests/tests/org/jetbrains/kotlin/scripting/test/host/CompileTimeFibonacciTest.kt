/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import kotlinx.coroutines.runBlocking
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerIsolated
import org.jetbrains.kotlin.scripting.compiler.test.CompileTimeFibonacci
import org.jetbrains.kotlin.scripting.test.captureOut
import org.jetbrains.kotlin.scripting.definitions.ScriptDefinition
import java.io.File
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.ScriptingHostConfiguration
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.dependenciesFromCurrentContext
import kotlin.script.experimental.jvm.jvm
import kotlin.test.Test
import kotlin.test.assertEquals


private const val testDataPath = "plugins/scripting/scripting-tests/testData/host/compiler/compileTimeFibonacci"

class CompileTimeFibonacciTest {
    @Test
    fun testFibonacciWithSupportedNumbersImplementsTheCorrectConstants() {
        val outputLines = runScript("supported.fib.kts")
            .valueOr { failure ->
                val message = failure.reports.joinToString("\n") { it.message }
                kotlin.test.fail("supported.fib.kts was expected to succeed:\n\n${message}")
            }
            .lines()
            .filter { it.isNotBlank() }

        assertEquals(4, outputLines.count())
        assertEquals("fib(1)=1", outputLines[0])
        assertEquals("fib(2)=1", outputLines[1])
        assertEquals("fib(3)=2", outputLines[2])
        assertEquals("fib(4)=3", outputLines[3])
    }

    // This tests if the annotations delivered with the correct location
    // and that scripts can return error messages at the location of the annotation
    @Test
    fun testFibonacciWithUnsupportedNumbersEmitsErrorAtLocation() {
        when (val result = runScript("unsupported.fib.kts")) {
            is ResultWithDiagnostics.Success ->
                kotlin.test.fail("supported.fib.kts was expected to fail with a compiler error from refinement")

            is ResultWithDiagnostics.Failure -> {
                val error = result.reports.first()

                val expectedFile =
                    ForTestCompileRuntime.transformTestDataPath("plugins/scripting/scripting-tests/testData/host/compiler/compileTimeFibonacci/unsupported.fib.kts")
                assertEquals("Fibonacci of non-positive numbers like 0 are not supported", error.message)
                assertEquals(expectedFile.canonicalPath, error.sourcePath?.let { File(it).canonicalPath })
                assertEquals(3, error.location?.start?.line)
                assertEquals(1, error.location?.start?.col)
                assertEquals(3, error.location?.end?.line)
                assertEquals(22, error.location?.end?.col) // the end of `@file:Fib(number = 0)`
            }
        }
    }

    private fun runScript(scriptPath: String): ResultWithDiagnostics<String> {
        val source = ForTestCompileRuntime.transformTestDataPath(testDataPath + File.separator + scriptPath).toScriptSource()
        return compileScript(source)
            .onSuccess { compiled ->
                captureOut {
                    val evaluator = BasicJvmScriptEvaluator()
                    runBlocking {
                        evaluator(compiled)
                    }
                }.asSuccess()
            }
    }

    private fun compileScript(
        script: SourceCode
    ): ResultWithDiagnostics<CompiledScript> {
        val scriptCompilationConfiguration = ScriptDefinition.FromTemplate(
            ScriptingHostConfiguration(defaultJvmScriptingHostConfiguration),
            CompileTimeFibonacci::class,
            ScriptDefinition::class
        ).compilationConfiguration.with {
            jvm {
                dependenciesFromCurrentContext(wholeClasspath = true)
            }
        }

        return ScriptJvmK2CompilerIsolated(defaultJvmScriptingHostConfiguration).compile(script, scriptCompilationConfiguration)
    }
}

// Test Script with Compile Time Fibonacci Computation
