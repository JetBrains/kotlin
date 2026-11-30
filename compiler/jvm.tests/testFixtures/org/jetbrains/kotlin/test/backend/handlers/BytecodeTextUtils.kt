/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.backend.handlers

import org.jetbrains.kotlin.test.Assertions

private val AT_OUTPUT_FILE_PATTERN = Regex("^\\s*//\\s*@(.*):$")
private val EXPECTED_OCCURRENCES_PATTERN = Regex("^\\s*//\\s*(\\d+)\\s*(.*)$")
private const val JVM_IR_TEMPLATES = "// JVM_IR_TEMPLATES"
private const val JVM_IR_TEMPLATES_WITH_INLINE_SCOPES = "// JVM_IR_TEMPLATES_WITH_INLINE_SCOPES"

internal class OccurrenceInfo(
    private val numberOfOccurrences: Int,
    private val needle: String,
    val inlineScopesNumbersEnabled: Boolean
) {
    private val pattern = Regex("($needle)")

    fun getActualOccurrence(text: String): String {
        val actualCount = pattern.findAll(text).count()
        return "$actualCount $needle"
    }

    override fun toString(): String {
        return "$numberOfOccurrences $needle"
    }
}

internal fun readExpectedOccurrences(lines: List<String>): List<OccurrenceInfo> {
    val result = ArrayList<OccurrenceInfo>()
    var inlineScopesNumbersEnabled = false
    for (line in lines) {
        when {
            line.contains(JVM_IR_TEMPLATES_WITH_INLINE_SCOPES) -> inlineScopesNumbersEnabled = true
            line.contains(JVM_IR_TEMPLATES) -> inlineScopesNumbersEnabled = false
        }

        val match = EXPECTED_OCCURRENCES_PATTERN.find(line)
        if (match != null) {
            result.add(parseOccurrenceInfo(match, inlineScopesNumbersEnabled))
        }
    }

    return result
}

internal fun readExpectedOccurrencesForMultiFileTest(
    fileName: String,
    fileContent: String,
    withGeneratedFile: MutableMap<String, List<OccurrenceInfo>>,
    global: MutableList<OccurrenceInfo>
) {
    var currentOccurrenceInfos: MutableList<OccurrenceInfo> = global
    var inlineScopesNumbersEnabled = false
    for (line in fileContent.split("\n".toRegex()).dropLastWhile { it.isEmpty() }.toTypedArray()) {
        when {
            line.contains(JVM_IR_TEMPLATES_WITH_INLINE_SCOPES) -> inlineScopesNumbersEnabled = true
            line.contains(JVM_IR_TEMPLATES) -> inlineScopesNumbersEnabled = false
        }

        val atOutputFileMatch = AT_OUTPUT_FILE_PATTERN.find(line)
        if (atOutputFileMatch != null) {
            val outputFileName = atOutputFileMatch.groupValues[1]
            if (withGeneratedFile.containsKey(outputFileName)) {
                throw AssertionError("${fileName}: Expected occurrences for output file $outputFileName were already provided")
            }
            currentOccurrenceInfos = ArrayList()
            withGeneratedFile[outputFileName] = currentOccurrenceInfos
        }

        val expectedOccurrencesMatch = EXPECTED_OCCURRENCES_PATTERN.find(line)
        if (expectedOccurrencesMatch != null) {
            val occurrenceInfo = parseOccurrenceInfo(expectedOccurrencesMatch, inlineScopesNumbersEnabled)
            currentOccurrenceInfos.add(occurrenceInfo)
        }
    }
}

private fun parseOccurrenceInfo(match: MatchResult, inlineScopesNumbersEnabled: Boolean): OccurrenceInfo {
    val numberOfOccurrences = Integer.parseInt(match.groupValues[1])
    val needle = match.groupValues[2]
    return OccurrenceInfo(numberOfOccurrences, needle, inlineScopesNumbersEnabled)
}

internal fun checkGeneratedTextAgainstExpectedOccurrences(
    text: String,
    expectedOccurrences: List<OccurrenceInfo>,
    reportProblems: Boolean,
    assertions: Assertions,
    inlineScopesNumbersEnabled: Boolean,
) {
    val expected = StringBuilder()
    val actual = StringBuilder()
    val noScopesNumbersEntries = expectedOccurrences.none { it.inlineScopesNumbersEnabled }
    for (info in expectedOccurrences) {
        expected.append(info).append("\n")
        val hasAppropriateScopesNumbersSetting = info.inlineScopesNumbersEnabled == inlineScopesNumbersEnabled || noScopesNumbersEntries
        if (hasAppropriateScopesNumbersSetting) {
            actual.append(info.getActualOccurrence(text)).append("\n")
        } else {
            actual.append(info).append("\n")
        }
    }

    try {
        assertions.assertEquals(expected.toString(), actual.toString()) { text }
    } catch (e: Throwable) {
        if (reportProblems) {
            println(text)
        }
        throw e
    }
}

internal fun assertTextWasGenerated(expectedOutputFile: String, generated: Map<String, String>, assertions: Assertions) {
    if (!generated.containsKey(expectedOutputFile)) {
        val failMessage = StringBuilder()
        failMessage.append("Missing output file ").append(expectedOutputFile).append(", got ").append(generated.size).append(": ")
        for (generatedFile in generated.keys) {
            failMessage.append(generatedFile).append(" ")
        }
        assertions.fail { failMessage.toString() }
    }
}
