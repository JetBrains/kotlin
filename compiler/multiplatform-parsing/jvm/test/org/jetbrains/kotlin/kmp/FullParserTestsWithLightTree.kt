/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kmp

import com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.kmp.infra.LightTreeTestParser
import org.jetbrains.kotlin.kmp.infra.ParseMode
import org.jetbrains.kotlin.kmp.infra.TestParseNode
import org.jetbrains.kotlin.kmp.infra.checkSyntaxElements
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.time.Duration
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FullParserTestsWithLightTree : AbstractParserTests<LighterASTNode>() {
    private val lightTreeTestParser = LightTreeTestParser(disposable)

    override val parseMode: ParseMode = ParseMode.NoKDoc

    override fun recognizeOldSyntaxElement(fileName: String, text: String): TestParseNode<LighterASTNode> =
        lightTreeTestParser.parse(fileName, text)

    override val oldRecognizerSuffix: String = " (LightTree)"

    private val declarationsWithoutContextParameters = listOf("typealias T = Int", "val (x, y) = p", "init {}", "constructor()")

    /**
     * The second parse of the modifier list of a class skips the tokens of its context parameter lists.
     * If it parsed the lists again, the parsing time would double with every level of nesting, and the test would time out.
     */
    @Test
    fun testDeeplyNestedClassesWithContextParameterLists() {
        val depth = 40
        assertParsedInTime("context(a: A = { ".repeat(depth) + "1" + " }) class C".repeat(depth))
    }

    /**
     * The second parse of the modifier list of a class parses its annotations again, but it parses the modifier list of a class
     * nested in an annotation argument once, not twice. Otherwise, the parsing time would double with every level of nesting,
     * and the test would time out.
     */
    @Test
    fun testDeeplyNestedClassesWithContextParameterListsInAnnotationArguments() {
        val depth = 40
        assertParsedInTime("@A(".repeat(depth) + "1" + ") context(a: A) class C".repeat(depth))
        assertParsedInTime("context(a: A) @A({ ".repeat(depth) + "1" + " }) class C".repeat(depth))
    }

    /**
     * A use-site target without a colon is parsed in the same way after a rollback, so the second parse of the modifier list
     * of a class ends at the class as the first one, and the list is remembered. Otherwise, the parsing time would double
     * with every level of nesting, and the test would time out.
     */
    @Test
    fun testDeeplyNestedClassesWithContextParameterListsAndUseSiteTargetsWithoutColon() {
        val depth = 40
        assertParsedInTime("fun f() {}\n" + "@A(".repeat(depth) + "1" + ") @get B context(a: A) class C".repeat(depth))
    }

    /**
     * Like the modifier list of a class, the modifier list of another declaration that can't have context parameters is parsed
     * twice if it has a context parameter list. The second parse either skips the tokens of the list or parses the declarations
     * nested in its default values, whose modifier lists are remembered, only once. If it parsed them twice, the parsing time would
     * double with every level of nesting, and the test would time out.
     */
    @Test
    fun testDeeplyNestedDeclarationsWithoutContextParametersWithContextParameterLists() {
        val depth = 40
        for (declaration in declarationsWithoutContextParameters) {
            assertParsedInTime("class C { " + "context(a: A = object { ".repeat(depth) + " }) $declaration".repeat(depth) + " }")
        }
    }

    /**
     * Like the modifier list of a class, the modifier list of another declaration that can't have context parameters is parsed
     * twice if it has a context parameter list, but the modifier list of such a declaration nested in an annotation argument
     * is parsed once, not twice. Otherwise, the parsing time would double with every level of nesting, and the test would time out.
     */
    @Test
    fun testDeeplyNestedDeclarationsWithoutContextParametersWithContextParameterListsInAnnotationArguments() {
        val depth = 40
        for (declaration in declarationsWithoutContextParameters) {
            assertParsedInTime("class C { " + "context(a: A) @A(object { ".repeat(depth) + " }) $declaration".repeat(depth) + " }")
        }
    }

    private fun assertParsedInTime(text: String) {
        assertTimeoutPreemptively(Duration.ofMinutes(1)) {
            assertTrue(
                checkSyntaxElements(lightTreeTestParser.parse("test.kt", text), recognizeNewSyntaxElement("test.kt", text)),
                "LightTree and KMP parsers produced different trees for nested declarations with context parameter lists"
            )
        }
    }

    @AfterAll
    fun cleanup() {
        dispose()
    }
}
