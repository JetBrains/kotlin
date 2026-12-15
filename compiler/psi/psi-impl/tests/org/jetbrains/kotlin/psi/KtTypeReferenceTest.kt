/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.psi

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KtTypeReferenceTest : KotlinTestWithEnvironment() {
    @Test
    fun testShortTypeTextWithoutTrailingCommas() {
        assertShortTypeText("(Int, String,) -> Unit", "(Int, String) -> Unit")
    }

    @Test
    fun testShortTypeTextWithBracket() {
        assertShortTypeText("@A([1, 2,],) (Int,) -> Unit", "@A([1, 2]) (Int) -> Unit")
    }

    @Test
    fun testSuspendFunctionWith22Parameters() {
        val parameters = List(22) { "Int" }.joinToString(", ")
        assertShortTypeText("suspend ($parameters,) -> Unit", "suspend ($parameters) -> Unit")
    }

    @Test
    fun testNestedTypesWithTrailingCommas() {
        assertShortTypeText(
            "suspend ((Int, String,) -> Unit, List<String,>,) -> Unit",
            "suspend ((Int, String) -> Unit, List<String>) -> Unit",
        )
    }

    @Test
    fun testCommentsAndWhitespaceAfterTrailingCommas() {
        assertShortTypeText(
            "(Int, /* trailing */\nString, /* last */\n) -> Unit",
            "(Int, /* trailing */\nString /* last */\n) -> Unit",
        )
    }

    @Test
    fun testAnnotationStringsKeepTheirCommas() {
        assertShortTypeText(
            """@A(",)", ",>", ",]",) (Int,) -> Unit""",
            """@A(",)", ",>", ",]") (Int) -> Unit""",
        )
    }

    @Test
    fun testQualifiedNamesKeepTheirQualifiers() {
        assertShortTypeText("(a.b.C, kotlin.Int,) -> foo.Bar", "(a.b.C, kotlin.Int) -> foo.Bar")
    }

    @Test
    fun testTypeWithoutTrailingCommas() {
        assertShortTypeText("(Int, String) -> Unit", "(Int, String) -> Unit")
    }

    private fun assertShortTypeText(source: String, expected: String) {
        val typeReference = KtPsiFactory(project).createType(source)
        assertEquals(expected, typeReference.getShortTypeText())
        assertEquals(source, typeReference.text)
    }
}
