/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.frontend.fir

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TagsGeneratorCheckerTest {
    private val tags = """
        /* GENERATED_FIR_TAGS: classDeclaration,
        functionDeclaration */
    """.trimIndent()

    @Test
    fun `generatedFirTags is the footer of the test data`() {
        assertEquals(tags, "fun foo() {}\n\n$tags\n".generatedFirTags)
        assertEquals(tags, "fun foo() {}\n\n$tags<!SYNTAX!><!>\n".generatedFirTags)
        assertEquals(
            "/* GENERATED_FIR_TAGS: functionDeclaration*/",
            "fun foo() {}\n\n/* GENERATED_FIR_TAGS: functionDeclaration*/\n".generatedFirTags,
        )
        assertNull("fun foo() {}\n".generatedFirTags)
    }

    @Test
    fun `withGeneratedFirTags adds the footer after the content of test data without one`() {
        assertEquals("fun foo() {}\n\n$tags\n", "\nfun foo() {}\n\n".withGeneratedFirTags(tags))
    }

    @Test
    fun `withGeneratedFirTags adds the footer after the given separator`() {
        val fallback = "fun foo() {}\n$tags\n"
        assertEquals("\n", fallback.generatedFirTagsSeparator)
        assertEquals(fallback, "fun foo() {}\n".withGeneratedFirTags(tags, fallback.generatedFirTagsSeparator))
    }

    @Test
    fun `withGeneratedFirTags replaces the footer of the test data and keeps the rest`() {
        assertEquals(
            "fun foo() {}\n\n$tags<!SYNTAX!><!>\n",
            "fun foo() {}\n\n/* GENERATED_FIR_TAGS: functionDeclaration */<!SYNTAX!><!>\n".withGeneratedFirTags(tags),
        )
    }

    @Test
    fun `withGeneratedFirTags replaces the separator before the footer of the test data`() {
        val fallback = "fun foo() {}\n\n$tags\n"
        assertEquals(
            fallback,
            "fun foo() {}\n/* GENERATED_FIR_TAGS: functionDeclaration */\n".withGeneratedFirTags(tags, fallback.generatedFirTagsSeparator),
        )
    }

    @Test
    fun `withGeneratedFirTags keeps test data with the same footer`() {
        val testData = "fun foo() {}\n$tags"
        assertEquals(testData, testData.withGeneratedFirTags(tags, testData.generatedFirTagsSeparator))
    }
}
