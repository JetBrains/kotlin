/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import java.io.File
import java.net.URI
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal object ProblemsApiTestUtils {
    fun extractProblemReportUrl(output: String): String? {
        val urlRegex = """file:///[^\s]+problems-report\.html""".toRegex()
        return urlRegex.find(output)?.value
    }

    fun readProblemReportContent(urlString: String): String {
        val uri = URI(urlString)
        val file = File(uri)

        return if (file.exists()) {
            file.readText()
        } else {
            "File not found: $urlString"
        }
    }

    fun parseProblemReportFromScript(
        scriptContent: String,
        gradleVersion: GradleVersion,
    ): ProblemReport<*> {
        val json = Json {
            isLenient = true
            ignoreUnknownKeys = true
        }

        val legacyRegex = """// begin-report-data\s*(\{.*\})\s*// end-report-data""".toRegex(RegexOption.DOT_MATCHES_ALL)
        val legacyMatch = legacyRegex.find(scriptContent)
        if (legacyMatch != null) {
            val data = legacyMatch.groupValues[1]
            return if (gradleVersion < GradleVersion.version(TestVersions.Gradle.G_9_4)) {
                json.decodeFromString<ProblemReport<ProblemsApiDiagnosticG811>>(data)
            } else {
                json.decodeFromString<ProblemReport<ProblemsApiDiagnosticG94>>(data)
            }
        }

        // Since Gradle 9.9 the report data is stored in separate <script type="application/json"> elements
        val diagnostics = extractJsonScript(scriptContent, "diagnostics")
        val summary = extractJsonScript(scriptContent, "problems-summary")
        return ProblemReport(
            diagnostics = json.decodeFromString<List<ProblemsApiDiagnosticG94>>(diagnostics),
            problemsReport = json.decodeFromString<ProblemsReportSummary>(summary),
        )
    }

    private fun extractJsonScript(content: String, id: String): String {
        val regex = """<script type="application/json" id="${Regex.escape(id)}">\s*(.*?)\s*</script>""".toRegex(RegexOption.DOT_MATCHES_ALL)
        return regex.find(content)?.groupValues?.get(1)
            ?: throw IllegalArgumentException("Could not extract JSON from script")
    }
}

private fun BuildResult.readProblemsReport(gradleVersion: GradleVersion): ProblemReport<*> {
    val reportUrl = ProblemsApiTestUtils.extractProblemReportUrl(output)
    assertNotNull(reportUrl, "Problems API HTML report URL not found in build output")

    val reportContent = ProblemsApiTestUtils.readProblemReportContent(reportUrl)
    return ProblemsApiTestUtils.parseProblemReportFromScript(reportContent, gradleVersion)
}

/**
 * Returns the expected Problems API problem name for the Kotlin compiler diagnostic [diagnosticId].
 */
internal fun compilerProblemName(diagnosticId: String, gradleVersion: GradleVersion): String =
    if (gradleVersion >= GradleVersion.version(TestVersions.Gradle.G_9_9)) "kotlin-${diagnosticId.lowercase()}" else diagnosticId

private fun ProblemReport<*>.findDiagnostics(
    expectedProblemId: String,
    expectedMessageSubstring: String,
    taskPath: String?,
): List<ProblemDiagnostic> = diagnostics.filter { diagnostic ->
    diagnostic.problemId.any { it.name == expectedProblemId } &&
            (diagnostic.problemDetailsActual.contains(expectedMessageSubstring) ||
                    diagnostic.contextualLabel.contains(expectedMessageSubstring)) &&
            (taskPath == null || diagnostic.locations.any { it.taskPath == taskPath })
}

private fun ProblemReport<*>.describeDiagnostics(): String =
    diagnostics.joinToString(prefix = "[", postfix = "]") { d ->
        val taskPaths = d.locations.mapNotNull { it.taskPath }
        "${d.problemId.map { it.name }} -> details: ${d.problemDetailsActual}" +
                if (taskPaths.isNotEmpty()) ", tasks: $taskPaths" else ""
    }

private fun describeExpectation(expectedProblemId: String, expectedMessageSubstring: String, taskPath: String?): String =
    "a '$expectedProblemId' diagnostic with message containing '$expectedMessageSubstring'" +
            if (taskPath != null) " reported by '$taskPath' task" else ""

/**
 * Asserts the Problems API HTML report contains a diagnostic with [expectedProblemId] and [expectedMessageSubstring].
 *
 * @param taskPath if set, the diagnostic must be also reported by the task with the given path
 */
internal fun BuildResult.assertProblemsReportContainsDiagnostic(
    expectedProblemId: String,
    expectedMessageSubstring: String,
    gradleVersion: GradleVersion,
    taskPath: String? = null,
) {
    val report = readProblemsReport(gradleVersion)
    val matchingDiagnostics = report.findDiagnostics(expectedProblemId, expectedMessageSubstring, taskPath)

    assertTrue(
        matchingDiagnostics.isNotEmpty(),
        "Expected Problems API HTML report to contain ${describeExpectation(expectedProblemId, expectedMessageSubstring, taskPath)}, " +
                "but none found.\n" +
                "Report diagnostics: ${report.describeDiagnostics()}"
    )
}

/**
 * Asserts the Problems API HTML report does not contain a diagnostic with [expectedProblemId] and [expectedMessageSubstring].
 *
 * @param taskPath if set, only diagnostics reported by the task with the given path are considered
 */
internal fun BuildResult.assertProblemsReportDoesNotContainDiagnostic(
    expectedProblemId: String,
    expectedMessageSubstring: String,
    gradleVersion: GradleVersion,
    taskPath: String? = null,
) {
    val report = readProblemsReport(gradleVersion)
    val matchingDiagnostics = report.findDiagnostics(expectedProblemId, expectedMessageSubstring, taskPath)

    assertFalse(
        matchingDiagnostics.isNotEmpty(),
        "Expected Problems API HTML report not to contain ${describeExpectation(expectedProblemId, expectedMessageSubstring, taskPath)}.\n" +
                "Report diagnostics: ${report.describeDiagnostics()}"
    )
}

@Serializable
internal data class ProblemReport<PD : ProblemDiagnostic>(
    val diagnostics: List<PD>,
    val problemsReport: ProblemsReportSummary,
)

internal interface ProblemDiagnostic {
    val locations: List<ProblemsApiLocation>
    val problem: List<TextWrapper>
    val severity: String
    val problemDetailsActual: String
    val contextualLabel: String
    val problemId: List<ProblemIdentifier>
    val solutionsActual: List<String>
}

@Serializable
internal data class ProblemsApiDiagnosticG811(
    override val locations: List<ProblemsApiLocation> = emptyList(),
    override val problem: List<TextWrapper> = emptyList(),
    override val severity: String = "",
    private val problemDetails: List<TextWrapper> = emptyList(),
    override val contextualLabel: String = "",
    override val problemId: List<ProblemIdentifier> = emptyList(),
    private val solutions: List<List<TextWrapper>> = emptyList(),
) : ProblemDiagnostic {
    override val problemDetailsActual: String
        get() = problemDetails.firstOrNull()?.text ?: ""

    override val solutionsActual: List<String>
        get() = solutions.flatten().map { it.text }

}

@Serializable
internal data class ProblemsApiDiagnosticG94(
    override val locations: List<ProblemsApiLocation> = emptyList(),
    override val problem: List<TextWrapper> = emptyList(),
    override val severity: String = "",
    private val problemDetails: String = "",
    override val contextualLabel: String = "",
    override val problemId: List<ProblemIdentifier> = emptyList(),
    private val solutions: List<String> = emptyList(),
) : ProblemDiagnostic {
    override val problemDetailsActual: String
        get() = problemDetails

    override val solutionsActual: List<String>
        get() = solutions

}

@Serializable
internal data class TextWrapper(val text: String)

@Serializable
internal data class ProblemsApiLocation(
    val pluginId: String = "",
    val taskPath: String? = null,
)

@Serializable
internal data class ProblemIdentifier(
    val name: String,
    val displayName: String,
)

@Serializable
internal data class ProblemsReportSummary(
    // Missing since Gradle 9.9
    val totalProblemCount: Int = 0,
    // Missing in Gradle 8.14
    val buildName: String? = null,
    val requestedTasks: String = "",
    val documentationLink: String = "",
    // Missing since Gradle 9.4
    val documentationLinkCaption: String? = null,
    // Strings in older Gradle versions, objects in newer ones
    val summaries: List<JsonElement> = emptyList(),
)
