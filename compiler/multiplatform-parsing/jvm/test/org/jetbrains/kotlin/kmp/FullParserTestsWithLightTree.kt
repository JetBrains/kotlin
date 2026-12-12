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

    private fun assertParsedInTime(text: String) {
        assertTimeoutPreemptively(Duration.ofMinutes(1)) {
            assertTrue(
                checkSyntaxElements(lightTreeTestParser.parse("test.kt", text), recognizeNewSyntaxElement("test.kt", text)),
                "LightTree and KMP parsers produced different trees for nested classes with context parameter lists"
            )
        }
    }

    @AfterAll
    fun cleanup() {
        dispose()
    }
}