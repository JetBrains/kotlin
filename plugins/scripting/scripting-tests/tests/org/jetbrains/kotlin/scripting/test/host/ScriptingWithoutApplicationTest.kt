/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import com.intellij.openapi.application.ApplicationManager
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.K2ReplCompiler
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptDiagnosticsMessageCollector
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptJvmK2CompilerImpl
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.convertScriptToFir
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.createIsolatedCompilerState
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.impl.internalScriptingRunSuspend
import kotlin.script.experimental.jvm.BasicJvmScriptEvaluator
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.updateClasspath
import kotlin.test.assertEquals

/**
 * Compiles and evaluates a script and compiles a REPL snippet in a fresh JVM, and checks that closing the compiler states releases
 * the IntelliJ application. The application is still created during the compilation, e.g., by the light tree parser and by the file
 * systems of the classpath environment.
 */
class ScriptingWithoutApplicationTest {
    @Test
    fun testIsolatedScriptAndReplStatesReleaseTheApplication() {
        val argFile = Files.createTempFile("scriptingWithoutApplication", ".args").toFile()
        val outputFile = Files.createTempFile("scriptingWithoutApplication", ".out").toFile()
        try {
            val systemProperties = System.getProperties().stringPropertyNames()
                .filter { it.startsWith("kotlin.") }
                .map { "-D$it=${System.getProperty(it)}" }
            argFile.writeText(
                (systemProperties + listOf("-cp", System.getProperty("java.class.path")))
                    .joinToString("\n") { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }
            )
            val java = File(System.getProperty("java.home"), "bin/java").path
            val process = ProcessBuilder(java, "@${argFile.path}", ScriptingWithoutApplicationMain::class.java.name)
                .redirectErrorStream(true)
                .redirectOutput(outputFile)
                .start()
            if (!process.waitFor(5, TimeUnit.MINUTES)) {
                process.destroyForcibly()
                error("The child JVM did not finish:\n${outputFile.readText()}")
            }
            val output = outputFile.readText()
            assertEquals(0, process.exitValue(), output)
            assertEquals("result=42, applicationAfterClose=false", output.lines().last { it.isNotBlank() }, output)
        } finally {
            argFile.delete()
            outputFile.delete()
        }
    }
}

object ScriptingWithoutApplicationMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val compilationConfiguration = ScriptCompilationConfiguration {
            updateClasspath(listOf(ForTestCompileRuntime.runtimeJarForTests()))
        }

        val compiledScript = createIsolatedCompilerState(
            ScriptDiagnosticsMessageCollector(null), compilationConfiguration, defaultJvmScriptingHostConfiguration
        ).use { state ->
            ScriptJvmK2CompilerImpl(state, SourceCode::convertScriptToFir)
                .compile("6 * 7".toScriptSource())
                .valueOrThrow()
        }
        @Suppress("DEPRECATION_ERROR")
        val result = internalScriptingRunSuspend {
            BasicJvmScriptEvaluator()(compiledScript, ScriptEvaluationConfiguration {}).valueOrThrow().returnValue
        }

        K2ReplCompiler.createCompilationState(ScriptDiagnosticsMessageCollector(null), compilationConfiguration).use { state ->
            @Suppress("DEPRECATION_ERROR")
            internalScriptingRunSuspend {
                K2ReplCompiler(state).compile("val x = 1".toScriptSource("snippet.repl.kts")).valueOrThrow()
            }
        }

        println("result=${(result as? ResultValue.Value)?.value}, applicationAfterClose=${ApplicationManager.getApplication() != null}")
    }
}
