/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalCompilerArgument::class, DelicateBuildToolsApi::class)

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.CompilerArgumentsParseException
import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JsCompilerKlibArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.*
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import java.lang.reflect.Proxy
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class BtaArgumentsHelpersTest {

    private data class Call(val key: Any, val value: Any?)

    private companion object {
        const val APPLY_COMMAND_LINE_ARGUMENTS = "applyCommandLineArguments"
    }

    private class RecordingBuilder<T : CommonToolArguments.Builder>(
        builderInterface: Class<T>,
        private val failingKeyIds: Set<String> = emptySet(),
        /** Simulates parsing of command-line arguments by the BTA implementation: updates argument values by id. */
        private val commandLineEffect: (arguments: List<String>, values: MutableMap<String, Any?>) -> Unit = { _, _ -> },
    ) {
        val calls = mutableListOf<Call>()
        val values = mutableMapOf<String, Any?>()

        val builder: T = builderInterface.cast(
            Proxy.newProxyInstance(builderInterface.classLoader, arrayOf(builderInterface)) { _, method, args ->
                when (method.name) {
                    "set" -> {
                        val key = args[0]
                        val id = key.id
                        if (id in failingKeyIds) throw IllegalStateException("$id is available only since 9.9.9")
                        calls += Call(key, args[1])
                        values[id] = args[1]
                        null
                    }
                    "get" -> values[args[0].id]
                    "applyCommandLineArguments" -> {
                        @Suppress("UNCHECKED_CAST")
                        val arguments = args[0] as List<String>
                        calls += Call(APPLY_COMMAND_LINE_ARGUMENTS, arguments)
                        commandLineEffect(arguments, values)
                        null
                    }
                    else -> throw UnsupportedOperationException(method.toString())
                }
            }
        )

        private val Any.id: String get() = javaClass.getMethod("getId").invoke(this) as String
    }

    private val compilerVersion = KotlinReleaseVersion(2, 5, 0)
    private val reportedDiagnostics = mutableListOf<ExecutionTimeDiagnostic>()
    private val reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit = { reportedDiagnostics += it }

    @Test
    fun `arguments are set with canonical keys`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonToolArguments.VERBOSE] = true
            this[JvmCompilerArguments.CLASSPATH] = listOf(Paths.get("/a.jar"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(CommonToolArguments.VERBOSE, true),
                Call(JvmCompilerArguments.CLASSPATH, listOf(Paths.get("/a.jar"))),
            ),
            recording.calls,
        )
        assertSame(JvmCompilerArguments.CLASSPATH, recording.calls[1].key)
    }

    @Test
    fun `command-line arguments are applied after typed arguments in a single call`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            applyCommandLineArguments(listOf("-Xfoo", "-Xbar=1"))
            this[CommonToolArguments.VERBOSE] = true
            applyCommandLineArguments(emptyList())
            applyCommandLineArguments(listOf("-Xbaz"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(CommonToolArguments.VERBOSE, true),
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xfoo", "-Xbar=1", "-Xbaz")),
            ),
            recording.calls,
        )
    }

    @Test
    fun `list argument present in command-line arguments is passed as command-line arguments before them`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonCompilerArguments.OPT_IN] = listOf("a.A")
            applyCommandLineArguments(listOf("-opt-in=b.B"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-opt-in=a.A", "-opt-in=b.B"))),
            recording.calls,
        )
    }

    @Test
    fun `list argument present in command-line arguments under deprecated name is passed as command-line arguments before them`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonCompilerArguments.OPT_IN] = listOf("a.A")
            applyCommandLineArguments(listOf("-Xopt-in=b.B"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-opt-in=a.A", "-Xopt-in=b.B"))),
            recording.calls,
        )
    }

    @Test
    fun `array argument present in command-line arguments is passed as command-line arguments before them`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonCompilerArguments.X_DISABLE_IR_CHECKERS] = arrayOf("a")
            applyCommandLineArguments(listOf("-Xdisable-ir-checkers=b"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xdisable-ir-checkers=a", "-Xdisable-ir-checkers=b"))),
            recording.calls,
        )
    }

    @Test
    fun `list argument not changed by command-line arguments is set once`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[CommonCompilerArguments.OPT_IN] = listOf("a.A")
            applyCommandLineArguments(listOf("-Xfoo"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(CommonCompilerArguments.OPT_IN, listOf("a.A")),
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xfoo")),
            ),
            recording.calls,
        )
    }

    @Test
    fun `single-valued list argument is overridden by command-line arguments without merging`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.CLASSPATH] = listOf(Paths.get("/a.jar"))
            applyCommandLineArguments(listOf("-classpath", "/a.jar:/b.jar"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java) { _, values ->
            values["CLASSPATH"] = listOf(Paths.get("/a.jar"), Paths.get("/b.jar"))
        }

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(JvmCompilerArguments.CLASSPATH, listOf(Paths.get("/a.jar"))),
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-classpath", "/a.jar:/b.jar")),
            ),
            recording.calls,
        )
        assertEquals(listOf(Paths.get("/a.jar"), Paths.get("/b.jar")), recording.values["CLASSPATH"])
    }

    @Test
    fun `scalar argument is overridden by command-line arguments`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.MODULE_NAME] = "typed"
            applyCommandLineArguments(listOf("-module-name", "commandLine"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java) { _, values ->
            values["MODULE_NAME"] = "commandLine"
        }

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(JvmCompilerArguments.MODULE_NAME, "typed"),
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-module-name", "commandLine")),
            ),
            recording.calls,
        )
        assertEquals("commandLine", recording.values["MODULE_NAME"])
    }

    @Test
    fun `list argument newer than the compiler is not merged with command-line arguments`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.X_ADD_EXPORTS] = listOf("typed")
            applyCommandLineArguments(listOf("-Xadd-exports=commandLine"))
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java) { _, values ->
            values["X_ADD_EXPORTS"] = listOf("commandLine")
        }

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(listOf(Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xadd-exports=commandLine"))), recording.calls)
        assertEquals(listOf("commandLine"), recording.values["X_ADD_EXPORTS"])
    }

    @Test
    fun `arguments newer than the compiler are skipped and reported`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.X_ADD_EXPORTS] = listOf("module/package=ALL-UNNAMED")
            this[CommonToolArguments.VERBOSE] = true
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(listOf(Call(CommonToolArguments.VERBOSE, true)), recording.calls)
        assertEquals(
            listOf(KotlinToolingDiagnostics.KotlinCompilerArgumentsUnavailable(mapOf("X_ADD_EXPORTS" to "2.5.20"), "2.5.0")),
            reportedDiagnostics,
        )
    }

    @Test
    fun `empty arguments newer than the compiler are skipped silently`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            this[JvmCompilerArguments.X_ADD_EXPORTS] = emptyList()
        }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(emptyList(), recording.calls)
        assertEquals(emptyList(), reportedDiagnostics)
    }

    @Test
    fun `argument rejected by the compiler fails with parse exception`() {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply { this[CommonCompilerArguments.OPT_IN] = listOf("a.A") }
        val recording = RecordingBuilder(JvmCompilerArguments.Builder::class.java, failingKeyIds = setOf("OPT_IN"))

        val exception = assertFailsWith<CompilerArgumentsParseException> {
            arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)
        }
        assertEquals("Failed to set compiler argument 'OPT_IN': OPT_IN is available only since 9.9.9", exception.message)
    }

    @Test
    fun `js klib arguments are applied to js klib builder`() {
        val arguments = KgpJsKlibArgumentsBuilder().apply {
            this[CommonJsAndWasmArguments.LIBRARIES] = listOf(Paths.get("/lib.klib"))
            this[CommonJsAndWasmArguments.IR_OUTPUT_NAME] = "module"
        }
        val recording = RecordingBuilder(JsCompilerKlibArguments.Builder::class.java)

        arguments.applyTo(recording.builder, compilerVersion, reportDiagnostic)

        assertEquals(
            listOf(
                Call(CommonJsAndWasmArguments.LIBRARIES, listOf(Paths.get("/lib.klib"))),
                Call(CommonJsAndWasmArguments.IR_OUTPUT_NAME, "module"),
            ),
            recording.calls,
        )
    }
}
