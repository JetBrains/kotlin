/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata.UnsupportedKotlinLanguageVersionMetadata
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.DeprecatedKotlinVersionKotlinDsl
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity
import org.jetbrains.kotlin.gradle.tasks.DEPRECATION_WINDOW
import org.jetbrains.kotlin.gradle.tasks.firstNonDeprecatedVersion
import org.jetbrains.kotlin.gradle.tasks.kotlinDslDeprecationSeverity
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(DeprecatedCompilerArgument::class, RemovedCompilerArgument::class)
class KotlinDslDeprecatedKotlinVersionTest {
    private val pluginVersion = KotlinToolingVersion("2.5.0")
    private val newerCompilerVersion = KotlinToolingVersion("2.6.0")

    private val knownDeprecations = KotlinVersion.entries
        .filter { it < KotlinVersion.V2_3 }
        .associateWith { UnsupportedKotlinLanguageVersionMetadata(pluginVersion, null) }

    @Test
    fun testDeprecationUnknownToPluginIsReportedForNewerCompiler() {
        assertEquals(
            KotlinToolingDiagnosticsSeverity.WARNING,
            KotlinVersion.V2_3.kotlinDslDeprecationSeverity(newerCompilerVersion, pluginVersion, knownDeprecations),
        )
        assertNull(KotlinVersion.V2_4.kotlinDslDeprecationSeverity(newerCompilerVersion, pluginVersion, knownDeprecations))
    }

    @Test
    fun testSuggestedVersionIsNotDeprecatedByCompiler() {
        assertEquals(KotlinVersion.V2_4, firstNonDeprecatedVersion(newerCompilerVersion, pluginVersion, knownDeprecations))
        assertEquals(KotlinVersion.V2_3, firstNonDeprecatedVersion(pluginVersion, pluginVersion, knownDeprecations))
    }

    @Test
    fun testNoVersionIsSuggestedWhenCompilerDeprecatesAllVersions() {
        val latestVersion = KotlinToolingVersion(KotlinVersion.entries.last().stringValue)
        val farNewerCompilerVersion = KotlinToolingVersion(latestVersion.major, latestVersion.minor + DEPRECATION_WINDOW, 0, null)
        assertNull(firstNonDeprecatedVersion(farNewerCompilerVersion, pluginVersion, knownDeprecations))
    }

    @Test
    fun testSnippetOptsInToRemovedVersion() {
        assertEquals(
            "@OptIn(org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument::class) " +
                    "apiVersion.set(org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion.V2_0)",
            snippetLine(suggestedVersion = KotlinVersion.V2_0),
        )
    }

    @Test
    fun testSnippetOptsInToDeprecatedVersion() {
        assertEquals(
            "@OptIn(org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument::class) " +
                    "apiVersion.set(org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion.V2_2)",
            snippetLine(suggestedVersion = KotlinVersion.V2_2),
        )
    }

    @Test
    fun testSnippetHasNoOptInForSupportedVersion() {
        assertEquals(
            "apiVersion.set(org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion.V2_4)",
            snippetLine(suggestedVersion = KotlinVersion.V2_4),
        )
    }

    /**
     * The line of the suggested build script snippet that sets `apiVersion`.
     */
    private fun snippetLine(suggestedVersion: KotlinVersion): String {
        val deprecatedVersion = DeprecatedKotlinVersionKotlinDsl.VersionMetadata(
            KotlinVersion.V1_9, "API", "apiVersion", KotlinToolingDiagnosticsSeverity.WARNING,
        )
        val message = DeprecatedKotlinVersionKotlinDsl(listOf(deprecatedVersion), suggestedVersion).message
        return message.lines().map { it.trim() }.single { it.contains("apiVersion.set(") }
    }
}
