/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer.Severity
import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer.SourceLocation
import org.jetbrains.kotlin.compilerRunner.btapi.ProblemsApiCompilerMessageRenderer
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnosticsProblemsReporter
import java.io.File
import kotlin.test.*

class ProblemsApiCompilerMessageRendererTest {

    private class RecordingCompilerDiagnosticsProblemsReporter : CompilerDiagnosticsProblemsReporter {
        val batches = mutableListOf<List<CompilerDiagnostic>>()
        val calls get() = batches.flatten()

        override fun reportCompilerMessages(diagnostics: Collection<CompilerDiagnostic>) {
            batches.add(diagnostics.toList())
        }
    }

    @Test
    fun `render with location returns URI with line and column`() {
        val renderer = ProblemsApiCompilerMessageRenderer()

        val path = "/tmp/src/Main.kt"
        val location = SourceLocation(path, 10, 5, -1, -1, null)
        val result = renderer.render(Severity.ERROR, "Unresolved reference", location)

        val expectedUri = File(path).toPath().toUri()
        assertNotNull(result)
        assertTrue(result.contains("${expectedUri}:10:5"), "Expected URI with line:column, got: $result")
        assertTrue(result.endsWith("Unresolved reference"), "Expected message at end, got: $result")
    }

    @Test
    fun `render with null location returns message only`() {
        val renderer = ProblemsApiCompilerMessageRenderer()

        val result = renderer.render(Severity.INFO, "Compilation completed", null)

        assertEquals("Compilation completed", result)
    }

    @Test
    fun `render in Xcode style with location`() {
        val renderer = ProblemsApiCompilerMessageRenderer(useXcodeMessageStyle = true)

        val result = renderer.render(Severity.ERROR, "Unresolved reference", SourceLocation("/tmp/src/Main.kt", 10, 5, -1, -1, null))

        assertEquals("/tmp/src/Main.kt:10:5: error: Unresolved reference", result)
    }

    @Test
    fun `messages in Xcode style are not suppressed`() {
        val renderer = ProblemsApiCompilerMessageRenderer(suppressLogForProblemsApi = true, useXcodeMessageStyle = true)

        assertEquals("warning: Something", renderer.render(Severity.WARNING, "Something", null))
    }

    @Test
    fun `render with zero line and column omits position`() {
        val renderer = ProblemsApiCompilerMessageRenderer()

        val path = "/tmp/src/Main.kt"
        val location = SourceLocation(path, 0, 0, -1, -1, null)
        val result = renderer.render(Severity.WARNING, "Something", location)

        val expectedUri = File(path).toPath().toUri().toString()
        assertNotNull(result)
        assertTrue(result.contains(expectedUri), "Expected file URI, got: $result")
        assertFalse(result.contains(":0:0"), "Should not contain :0:0, got: $result")
        assertTrue(result.endsWith("Something"), "Expected message at end, got: $result")
    }

    @Test
    fun `render with line and zero column omits position`() {
        val renderer = ProblemsApiCompilerMessageRenderer()

        val path = "/tmp/src/Main.kt"
        val location = SourceLocation(path, 10, 0, -1, -1, null)
        val result = renderer.render(Severity.WARNING, "Something", location)

        val expectedUri = File(path).toPath().toUri().toString()
        assertNotNull(result)
        assertTrue(result.contains(expectedUri), "Expected file URI, got: $result")
        assertFalse(result.contains(":10:0"), "Should not contain :10:0, got: $result")
        assertTrue(result.endsWith("Something"), "Expected message at end, got: $result")
    }

    @Test
    fun `render does not delegate to problems reporter immediately`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        val location = SourceLocation("/tmp/src/Main.kt", 10, 5, -1, -1, null)
        renderer.render(Severity.ERROR, "Unresolved reference", location)

        assertTrue(reporter.calls.isEmpty())
    }

    @Test
    fun `replay delegates buffered diagnostics to problems reporter with correct arguments`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        val location = SourceLocation("/tmp/src/Main.kt", 10, 5, -1, -1, null)
        renderer.render(Severity.ERROR, "Unresolved reference", location)
        renderer.replayTo(reporter)

        assertEquals(1, reporter.calls.size)
        val call = reporter.calls.first()
        assertEquals(Severity.ERROR, call.severity)
        assertEquals("Unresolved reference", call.message)
        assertEquals(location, call.location)
        assertNull(call.diagnosticId)
    }

    @Test
    fun `replay delegates all diagnostics to reporter`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        val severities = Severity.entries
        severities.forEach { severity ->
            renderer.render(severity, "message for $severity", null)
        }
        renderer.replayTo(reporter)

        assertEquals(severities.size, reporter.calls.size)
        severities.forEachIndexed { index, severity ->
            assertEquals(severity, reporter.calls[index].severity)
            assertEquals("message for $severity", reporter.calls[index].message)
        }
    }

    @Test
    fun `replay should drain buffered diagnostics`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        renderer.render(Severity.ERROR, "first", null)
        renderer.replayTo(reporter)
        renderer.replayTo(reporter)

        assertEquals(1, reporter.calls.size)
        assertEquals("first", reporter.calls.single().message)
    }

    @Test
    fun `diagnostic ID is buffered and forwarded to reporter`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        renderer.render(Severity.ERROR, "Redundant CLI argument", null, "REDUNDANT_CLI_ARG")
        renderer.replayTo(reporter)

        assertEquals(1, reporter.calls.size)
        assertEquals("REDUNDANT_CLI_ARG", reporter.calls.single().diagnosticId)
    }

    @Test
    fun `null diagnostic ID is forwarded as null`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        renderer.render(Severity.WARNING, "some warning", null, null)
        renderer.replayTo(reporter)

        assertEquals(1, reporter.calls.size)
        assertNull(reporter.calls.single().diagnosticId)
    }

    // KT-89618
    @Test
    fun `replay reports all diagnostics in a single batch`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        renderer.render(Severity.ERROR, "warnings found and -Werror specified", null)
        renderer.render(Severity.WARNING, "deprecated", null)
        renderer.render(Severity.ERROR, "second error", null)
        renderer.replayTo(reporter)

        assertEquals(1, reporter.batches.size)
        assertEquals(
            listOf("warnings found and -Werror specified", "deprecated", "second error"),
            reporter.batches.single().map { it.message }
        )
    }

    @Test
    fun `replay without buffered diagnostics does not call reporter`() {
        val reporter = RecordingCompilerDiagnosticsProblemsReporter()
        val renderer = ProblemsApiCompilerMessageRenderer()

        renderer.replayTo(reporter)

        assertTrue(reporter.batches.isEmpty())
    }
}
