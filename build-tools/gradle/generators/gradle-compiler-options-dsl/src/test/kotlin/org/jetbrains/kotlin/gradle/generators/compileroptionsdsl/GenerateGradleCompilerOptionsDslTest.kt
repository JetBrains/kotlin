/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.generators.compileroptionsdsl

import org.jetbrains.kotlin.utils.Printer
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GenerateGradleCompilerOptionsDslTest {
    private val kgpApiSrcDir = File(System.getProperty("kgpApiSrcDir"))
    private val kgpSrcDir = File(System.getProperty("kgpSrcDir"))

    private var checkedFiles = 0

    private fun assertUpToDate(file: File, fn: Printer.() -> Unit) {
        assertTrue(file.exists(), "Generated file '$file' is missing. Run './gradlew generateGradleOptions'")
        assertEquals(
            file.readText().replace("\r\n", "\n"),
            printToString(fn),
            "File '$file' is outdated. Run './gradlew :gradle:generators:gradle-compiler-options-dsl:generateGradleOptions'"
        )
        checkedFiles++
    }

    @Test
    fun `generated Gradle compiler options are up to date`() {
        generateKotlinGradleOptions(kgpApiSrcDir, kgpSrcDir, ::assertUpToDate)
        assertTrue(checkedFiles > 0)
    }

    @Test
    fun `generated unsupported Kotlin language versions metadata is up to date`() {
        generateUnsupportedGradleLanguageVersionsMetadata(kgpSrcDir, ::assertUpToDate)
        assertTrue(checkedFiles > 0)
    }
}
