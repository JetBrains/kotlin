/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.codeMetaInfo.CodeMetaInfoParser
import org.jetbrains.kotlin.codeMetaInfo.CodeMetaInfoRenderer
import org.jetbrains.kotlin.codeMetaInfo.clearTextFromDiagnosticMarkup
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Identical meta infos (the same range and tag) are rendered as a single one with the concatenated attributes.
 * Checks that such a meta info is parsed back to the same meta infos, including the ones with several attributes.
 */
class CodeMetaInfoAttributesRoundTripTest {
    @Test
    fun testNoAttributes() {
        assertRoundTrip("<!TAG!>code<!>", listOf())
    }

    @Test
    fun testSingleInfoWithSeveralAttributes() {
        assertRoundTrip("<!TAG{PSI;KMP}!>code<!>", listOf("PSI", "KMP"))
    }

    @Test
    fun testIdenticalInfosWithSingleAttribute() {
        assertRoundTrip("<!TAG{PSI;PSI}!>code<!>", listOf("PSI"), listOf("PSI"))
    }

    @Test
    fun testIdenticalInfosWithSeveralAttributes() {
        assertRoundTrip("<!TAG{PSI;KMP;PSI;KMP}!>code<!>", listOf("PSI", "KMP"), listOf("PSI", "KMP"))
    }

    @Test
    fun testThreeIdenticalInfosWithSeveralAttributes() {
        assertRoundTrip(
            "<!TAG{PSI;KMP;PSI;KMP;PSI;KMP}!>code<!>",
            listOf("PSI", "KMP"), listOf("PSI", "KMP"), listOf("PSI", "KMP"),
        )
    }

    @Test
    fun testIdenticalInfosWithDifferentAttributes() {
        assertRoundTrip("<!TAG{PSI;KMP;PSI}!>code<!>", listOf("PSI", "KMP"), listOf("PSI"))
    }

    @Test
    fun testIdenticalInfosDoNotAffectOtherInfos() {
        val text = "<!OTHER{LT}, TAG{PSI;KMP;PSI;KMP}!>code<!>"
        val infos = CodeMetaInfoParser.getCodeMetaInfoFromText(text)
        assertEquals(
            listOf("OTHER" to listOf("LT"), "TAG" to listOf("PSI", "KMP"), "TAG" to listOf("PSI", "KMP")),
            infos.map { it.tag to it.attributes.toList() }.sortedBy { it.first },
        )
        assertEquals(text, render(text))
    }

    private fun assertRoundTrip(text: String, vararg expectedAttributes: List<String>) {
        val infos = CodeMetaInfoParser.getCodeMetaInfoFromText(text)
        assertEquals(expectedAttributes.toList(), infos.map { it.attributes.toList() }, "Parsed attributes of $text")
        assertEquals(text, render(text), "Rendered text")
    }

    private fun render(text: String): String {
        val infos = CodeMetaInfoParser.getCodeMetaInfoFromText(text)
        return CodeMetaInfoRenderer.renderTagsToText(infos, clearTextFromDiagnosticMarkup(text)).toString()
    }
}
