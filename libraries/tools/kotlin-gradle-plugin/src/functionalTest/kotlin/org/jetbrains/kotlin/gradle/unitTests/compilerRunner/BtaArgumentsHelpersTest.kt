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
    ) {
        val calls = mutableListOf<Call>()

        val builder: T = builderInterface.cast(
            Proxy.newProxyInstance(builderInterface.classLoader, arrayOf(builderInterface)) { _, method, args ->
                when (method.name) {
                    "set" -> {
                        val key = args[0]
                        val id = key.javaClass.getMethod("getId").invoke(key)
                        if (id in failingKeyIds) throw IllegalStateException("$id is available only since 9.9.9")
                        calls += Call(key, args[1])
                        null
                    }
                    "applyCommandLineArguments" -> {
                        calls += Call(APPLY_COMMAND_LINE_ARGUMENTS, args[0])
                        null
                    }
                    else -> throw UnsupportedOperationException(method.toString())
                }
            }
        )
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
    fun `command-line arguments are applied after typed arguments in the order of calls`() {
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
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xfoo", "-Xbar=1")),
                Call(APPLY_COMMAND_LINE_ARGUMENTS, listOf("-Xbaz")),
            ),
            recording.calls,
        )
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
