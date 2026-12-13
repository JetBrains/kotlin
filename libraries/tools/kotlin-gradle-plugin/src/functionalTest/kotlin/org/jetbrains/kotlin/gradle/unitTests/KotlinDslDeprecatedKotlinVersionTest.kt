/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata.UnsupportedKotlinLanguageVersionMetadata
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity
import org.jetbrains.kotlin.gradle.tasks.DEPRECATION_WINDOW
import org.jetbrains.kotlin.gradle.tasks.firstNonDeprecatedVersion
import org.jetbrains.kotlin.gradle.tasks.kotlinDslDeprecationSeverity
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KotlinDslDeprecatedKotlinVersionTest {
    private val pluginVersion = KotlinToolingVersion("2.5.0")
    private val newerCompilerVersion = KotlinToolingVersion("2.6.0")

    private val knownDeprecations = KotlinVersion.entries
        .filter { it < KotlinVersion.KOTLIN_2_3 }
        .associateWith { UnsupportedKotlinLanguageVersionMetadata(pluginVersion, null) }

    @Test
    fun testDeprecationUnknownToPluginIsReportedForNewerCompiler() {
        assertEquals(
            KotlinToolingDiagnosticsSeverity.WARNING,
            KotlinVersion.KOTLIN_2_3.kotlinDslDeprecationSeverity(newerCompilerVersion, pluginVersion, knownDeprecations),
        )
        assertNull(KotlinVersion.KOTLIN_2_4.kotlinDslDeprecationSeverity(newerCompilerVersion, pluginVersion, knownDeprecations))
    }

    @Test
    fun testSuggestedVersionIsNotDeprecatedByCompiler() {
        assertEquals(KotlinVersion.KOTLIN_2_4, firstNonDeprecatedVersion(newerCompilerVersion, pluginVersion, knownDeprecations))
        assertEquals(KotlinVersion.KOTLIN_2_3, firstNonDeprecatedVersion(pluginVersion, pluginVersion, knownDeprecations))
    }

    @Test
    fun testNoVersionIsSuggestedWhenCompilerDeprecatesAllVersions() {
        val latestVersion = KotlinToolingVersion(KotlinVersion.entries.last().version)
        val farNewerCompilerVersion = KotlinToolingVersion(latestVersion.major, latestVersion.minor + DEPRECATION_WINDOW, 0, null)
        assertNull(firstNonDeprecatedVersion(farNewerCompilerVersion, pluginVersion, knownDeprecations))
    }
}
