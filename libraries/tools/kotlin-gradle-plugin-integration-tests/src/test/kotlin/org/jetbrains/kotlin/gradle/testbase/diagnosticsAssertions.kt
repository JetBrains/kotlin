/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.gradle.testkit.runner.BuildResult
import org.jetbrains.kotlin.gradle.internals.*
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnostic
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ToolingDiagnosticFactory
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun BuildResult.assertHasDiagnostic(
    diagnosticFactory: ToolingDiagnosticFactory<*>,
    withSubstring: String? = null,
    expectedSeverity: KotlinToolingDiagnosticsSeverity? = null,
) {
    output.assertHasDiagnostic(diagnosticFactory, withSubstring, expectedSeverity)
}

internal fun BuildResult.assertNoDiagnostic(diagnosticFactory: ToolingDiagnosticFactory<*>, withSubstring: String? = null) {
    output.assertNoDiagnostic(diagnosticFactory, withSubstring)
}

internal fun String.assertHasDiagnostic(
    diagnosticFactory: ToolingDiagnosticFactory<*>,
    withSubstring: String? = null,
    expectedSeverity: KotlinToolingDiagnosticsSeverity? = null,
) {
    val diagnosticsMessages = extractRenderedDiagnostics(diagnosticFactory, this, expectedSeverity)
    assertTrue(diagnosticsMessages.isNotEmpty(), "Diagnostic with id=${diagnosticFactory.id} not found. Full text output:\n\n" + this)
    if (withSubstring != null) {
        assertTrue(
            diagnosticsMessages.any { withSubstring in it },
            "Diagnostic ${diagnosticFactory.id} doesn't have expected substring $withSubstring. " +
                    "Actual diagnostic messages with that ID:\n" +
                    diagnosticsMessages.joinToString(separator = "\n") +
                    "\nFull text output:\n\n" +
                    this
        )
    }
}

internal fun String.assertNoDiagnostic(diagnosticFactory: ToolingDiagnosticFactory<*>, withSubstring: String? = null) {
    val diagnosticMessages = extractRenderedDiagnostics(diagnosticFactory, this)
    if (withSubstring != null) {
        val matchedWithSubstring = diagnosticMessages.find { withSubstring in it }
        assertNull(
            matchedWithSubstring,
            "Diagnostic with id=${diagnosticFactory.id} and substring '${withSubstring}' was expected to be absent, but was reported. " +
                    "Actual diagnostic message: \n" +
                    matchedWithSubstring +
                    "\nFull text output:\n\n" +
                    this
        )
    } else {
        assertTrue(
            diagnosticMessages.isEmpty(),
            "Expected no diagnostics with id=${diagnosticFactory.id}, but some were reported:\n" +
                    diagnosticMessages.joinToString(separator = "\n") +
                    "\nFull text output:\n\n" +
                    this
        )
    }
}

fun BuildResult.extractProjectsAndTheirDiagnostics(): String = extractProjectsAndTheirDiagnosticsInBlocks()
    .joinToString(separator = "\n")
    .trim()


/**
 * NB: Needs parsable formatting of diagnostics, see [org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.internalDiagnosticsUseParsableFormat]
 * Because this mode is enabled by the 'kotlin.internal'-property, actual output will always contain
 * [org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.InternalKotlinGradlePluginPropertiesUsed].
 * For the sake of clarity, this diagnostic is filtered by default.
 *
 * [org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.DisabledNativeTargetTaskWarning] is also
 * filtered because it is host-dependent and tested separately.
 * [org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.OldNativeVersionDiagnostic] and
 * [org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback] are also
 * filtered because local Kotlin/Native versions may differ from CI setup.
 * [org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.DeprecatedGradleVersionWarning] is also
 * filtered because it is a generic diagnostic that has a dedicated test.
 */
fun BuildResult.extractProjectsAndTheirDiagnosticsInBlocks(): List<String> {
    val blocks = mutableListOf<String>()
    var diagnosticStarted = false
    var stacktraceStarted = false
    val currentDiagnostic = mutableListOf<String>()

    fun startDiagnostic(line: String, lineIndex: Int) {
        require(!diagnosticStarted) {
            printBuildOutput()
            "Unexpected start of diagnostic $line on line ${lineIndex + 1}. The end of the previous diagnostic wasn't found yet"
        }

        currentDiagnostic += line
        diagnosticStarted = true
    }

    fun continueDiagnostic(line: String) {
        when {
            line == KOTLIN_DIAGNOSTIC_STACKTRACE_START -> {
                stacktraceStarted = true
                currentDiagnostic += line
                currentDiagnostic += DIAGNOSTIC_STACKTRACE_REPLACEMENT_STUB
            }

            line == KOTLIN_DIAGNOSTIC_STACKTRACE_END_SEPARATOR -> {
                stacktraceStarted = false
            }

            stacktraceStarted -> return // Omit stacktrace lines for tests stability

            else -> currentDiagnostic += line
        }
    }

    fun endDiagnostic(line: String, lineIndex: Int) {
        require(diagnosticStarted) {
            printBuildOutput()
            "Unexpected end of diagnostic $line on line ${lineIndex + 1}"
        }

        currentDiagnostic += line

        val firstDiagnosticLine = currentDiagnostic.first()
        when {
            KotlinToolingDiagnostics.DisabledNativeTargetTaskWarning.id in firstDiagnosticLine -> {
                // Host-dependent and asserted separately in dedicated integration tests.
            }

            KotlinToolingDiagnostics.OldNativeVersionDiagnostic.id in firstDiagnosticLine ||
                    KotlinToolingDiagnostics.KotlinNativeBuildToolsApiCompilationFallback.id in firstDiagnosticLine -> {
                // Environment-dependent and expected to differ between local and CI setups.
            }

            KotlinToolingDiagnostics.InternalKotlinGradlePluginPropertiesUsed.id in firstDiagnosticLine -> {
                val cleanedDiagnostic = filterKgpUtilityPropertiesFromDiagnostic(currentDiagnostic)
                if (cleanedDiagnostic.isNotEmpty()) blocks += cleanedDiagnostic.joinToString(separator = "\n", postfix = "\n")
            }

            else -> {
                blocks += currentDiagnostic.joinToString(separator = "\n", postfix = "\n")
            }
        }

        currentDiagnostic.clear()
        diagnosticStarted = false
    }


    for ((index, line) in output.lines().withIndex()) {
        when {
            line.trim() == VERBOSE_DIAGNOSTIC_SEPARATOR -> endDiagnostic(line, index)

            DIAGNOSTIC_START_REGEX.containsMatchIn(line) -> startDiagnostic(line, index)

            diagnosticStarted -> continueDiagnostic(line)

            line.startsWith(CONFIGURE_PROJECT_PREFIX)
                    || (line.contains(ENSURE_NO_KOTLIN_GRADLE_PLUGIN_ERRORS_TASK_NAME) && line.startsWith(TASK_EXECUTION_PREFIX)) -> {
                blocks += "\n$line"
            }
        }
    }

    return blocks
}

private const val EXPECTED_OUTPUT_BLOCK_SEPARATOR = "#block-separator"
fun File.extractBlocksFromExpectedOutput(blockSeparator: String = EXPECTED_OUTPUT_BLOCK_SEPARATOR): List<String> =
    readText().split(blockSeparator)

fun assertBlocksEqual(expected: List<String>, actual: List<String>) = assertContentEquals(
    expected.map { it.trim() }.sorted(),
    actual.map { it.trim() }.sorted(),
)

/**
 * Filters from the report all internal utility-properties that KGP uses in tests.
 * If no properties aside from utility-properties were reported, the whole report is hidden
 */
private fun filterKgpUtilityPropertiesFromDiagnostic(diagnosticLines: List<String>): List<String> {
    val diagnosticWithUtilityPropertiesFiltered = diagnosticLines.filter { line ->
        !utilityInternalProperties.any { line.startsWith(it) }
    }

    return if (diagnosticWithUtilityPropertiesFiltered.none { it.startsWith("kotlin.internal") }) {
        // all reported properties were utility-properties, so don't render this diagnostic at all
        emptyList()
    } else {
        diagnosticWithUtilityPropertiesFiltered
    }
}
private val utilityInternalProperties = listOf(
    KOTLIN_INTERNAL_DIAGNOSTICS_USE_PARSABLE_FORMATTING,
    KOTLIN_INTERNAL_DIAGNOSTICS_SHOW_STACKTRACE,
    KOTLIN_INTERNAL_DIAGNOSTICS_COMPILER_ARGUMENTS_LOG_LEVEL
)

/*
Expected format
      w: [DIAGNOSTIC_ID | WARNING] first line of diagnostic's text
or (fatals don't have 'w:' or 'e:' prefix):
      [DIAGNOSTIC_ID | FATAL] Fatal diagnostic
 */
private val DIAGNOSTIC_START_REGEX = """\s*([we]:)?\s*\[\w+ \| \w+].*""".toRegex()

/*
 Expected format:

       diagnosticStartIndex     diagnosticHeaderEndIndex
        |                        |
        v                        v
     w: [MyDiagnosticId | WARNING] Some
     Multiline
         Text
     #diagnostic-end
     ^
     |
     diagnosticSeparatorStartIndex

 Expected result for this case:
     "Some
     Multiline
         Text"
  */
private fun extractRenderedDiagnostics(
    diagnostic: ToolingDiagnosticFactory<*>,
    fromText: String,
    expectedSeverity: KotlinToolingDiagnosticsSeverity? = null,
): List<String> {
    var parsedPrefix = 0

    return generateSequence {
        extractNextDiagnosticAndIndex(diagnostic, fromText, startIndex = parsedPrefix, expectedSeverity = expectedSeverity)
            ?.also { (_, newPrefix) -> parsedPrefix = newPrefix }
            ?.first
    }.toList()
}

// Returns diagnostic substring + index of the first symbol after the diagnostic message
private fun extractNextDiagnosticAndIndex(
    diagnostic: ToolingDiagnosticFactory<*>,
    fromText: String,
    startIndex: Int,
    expectedSeverity: KotlinToolingDiagnosticsSeverity? = null,
): Pair<String, Int>? {
    val severitySuffix = expectedSeverity?.let { " | $it" } ?: ""
    val diagnosticStartIndex = fromText.indexOf("[${diagnostic.id}$severitySuffix", startIndex)
    if (diagnosticStartIndex == -1) return null

    val diagnosticHeaderEnd = fromText.indexOf("]", startIndex = diagnosticStartIndex)
    val diagnosticMessageStart = diagnosticHeaderEnd + 1

    val diagnosticSeparatorStartIndex = fromText.indexOf(VERBOSE_DIAGNOSTIC_SEPARATOR, startIndex = diagnosticStartIndex)
    // NB: substring's endIndex is exclusive, which gives us exactly the message
    val diagnosticMessage = fromText.substring(diagnosticMessageStart, diagnosticSeparatorStartIndex)
        .trim { it.isWhitespace() || it == '\n' }
    val diagnosticMessageSanitized = diagnosticMessage.replace(DIAGNOSTIC_STACKTRACE_REGEX, DIAGNOSTIC_STACKTRACE_REPLACEMENT_STUB)
    val indexOfFirstSymbolAfterSeparator = diagnosticSeparatorStartIndex + VERBOSE_DIAGNOSTIC_SEPARATOR.length
    return diagnosticMessageSanitized to indexOfFirstSymbolAfterSeparator
}

private const val CONFIGURE_PROJECT_PREFIX = "> Configure project"
private const val TASK_EXECUTION_PREFIX = "> Task"
private val DIAGNOSTIC_STACKTRACE_REGEX = Regex("""$KOTLIN_DIAGNOSTIC_STACKTRACE_START[^#]*$KOTLIN_DIAGNOSTIC_STACKTRACE_END_SEPARATOR""")
private const val DIAGNOSTIC_STACKTRACE_REPLACEMENT_STUB = """    <... stackframes are omitted for test stability ...>"""
