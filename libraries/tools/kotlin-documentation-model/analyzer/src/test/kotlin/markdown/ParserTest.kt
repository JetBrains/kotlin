/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.tests

import org.jetbrains.dokka.analysis.kotlin.markdown.MARKDOWN_ELEMENT_FILE_NAME
import org.jetbrains.dokka.analysis.markdown.jb.MarkdownParser
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.model.doc.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue


class ParserTest : BaseAbstractTest() {

    private fun parseMarkdownToDocNode(text: String) =
        MarkdownParser({ null }, "").parseStringToDocNode(text)

    @Test
    fun `exception thrown by empty header should point to location of a file`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/kotlin/example/Test.kt")
                }
            }
        }
        val exception = runCatching {
            testInline(
                """
                |/src/main/kotlin/example/Test.kt
                |package example
                | /**
                | * ###
                | */
                |class Test
                """.trimMargin(),
                configuration
            ) {}
        }.exceptionOrNull()

        val expectedMessage = "Wrong AST Tree. Header does not contain expected content in Test.kt/example.Test, element starts from offset 0 and ends 3: ###"
        val messages = generateSequence(exception) { it.cause }.map { it.message }.toList()
        assertTrue(expectedMessage in messages, "Expected message not found in the exception cause chain: $messages")
    }

    @Test
    fun `should filter spaces in markdown`() {
        val markdown = """
        | sdsdds f,*()hhh
        |    dssd hf
        | 
        | sdsdsds sdd
        | 
        | 
        | eweww  
        | 
        | 
        | 
        """.trimMargin()
        val actualDocumentationNode = parseMarkdownToDocNode(markdown).children
        val expectedDocumentationNode = listOf(
            P(listOf(Text(" sdsdds f,*()hhh     dssd hf"))),
            P(listOf(Text(" sdsdsds sdd"))),
            P(listOf(Text(" eweww  ")))
        )
        assertEquals(actualDocumentationNode, expectedDocumentationNode)
    }

    @Test // exists due to #3231
    fun `should ignore the leading whitespace in header in-between the hash symbol and header text`() {
        val markdown = """
        | #   first header
        | ##     second header
        | ###                third header
        """.trimMargin()
        val actualDocumentationNode = parseMarkdownToDocNode(markdown).children
        val expectedDocumentationNode = listOf(
            H1(listOf(Text("first header"))),
            H2(listOf(Text("second header"))),
            H3(listOf(Text("third header"))),
        )
        assertEquals(actualDocumentationNode, expectedDocumentationNode)
    }

    @Test // exists due to #3231
    fun `should ignore trailing whitespace in header`() {
        val markdown = """
        | # first header     
        | ## second header        
        | ### third header                                          
        """.trimMargin()
        val actualDocumentationNode = parseMarkdownToDocNode(markdown).children
        val expectedDocumentationNode = listOf(
            H1(listOf(Text("first header"))),
            H2(listOf(Text("second header"))),
            H3(listOf(Text("third header"))),
        )
        assertEquals(actualDocumentationNode, expectedDocumentationNode)
    }

    @Test // exists due to #3231
    fun `should ignore leading and trailing whitespace in header, but not whitespace in the middle`() {
        val markdown = """
        | #          first header     
        | ##     second ~~header~~   in a **long** sentence ending     with whitespaces   
        | ###                third      header        
        """.trimMargin()
        val actualDocumentationNode = parseMarkdownToDocNode(markdown).children
        val expectedDocumentationNode = listOf(
            H1(listOf(Text("first header"))),
            H2(listOf(
                Text("second "),
                Strikethrough(listOf(Text("header"))),
                Text("   in a "),
                Strong(listOf(Text("long"))),
                Text(" sentence ending     with whitespaces")
            )),
            H3(listOf(Text("third      header"))),
        )
        assertEquals(actualDocumentationNode, expectedDocumentationNode)
    }

    @Test
    fun `Windows Carriage Return Line Feed`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/kotlin/example/Test.kt")
                }
            }
        }
        testInline(
            "/src/main/kotlin/example/Test.kt\n" +
                    "package example\n" +
                    " /**\n" +
                    " *text\r\n" +
                    " *text\n" +
                    " */\n" +
                    "class Test",
            configuration
        ) {
            documentablesMergingStage = { module ->
                val actualDocumentationNode = module.packages.single().classlikes.single().documentation.values.single()
                val expectedDocumentationNode = DocumentationNode(
                    listOf(Description(CustomDocTag(listOf(P(listOf(Text("text text")))), name = MARKDOWN_ELEMENT_FILE_NAME)))
                )
                assertEquals(expectedDocumentationNode, actualDocumentationNode)
            }
        }
    }
}
