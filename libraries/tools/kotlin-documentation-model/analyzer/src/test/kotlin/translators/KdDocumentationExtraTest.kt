/*
 * Copyright 2014-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package translators

import org.jetbrains.dokka.analysis.kotlin.symbols.kdoc.KdDocumentationExtra
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.model.DFunction
import org.jetbrains.dokka.model.childrenOfType
import org.jetbrains.kotlin.documentation.KdDocumentationLink
import org.jetbrains.kotlin.documentation.KdInlineCode
import org.jetbrains.kotlin.documentation.KdRawHtml
import org.jetbrains.kotlin.documentation.KdRawMarkdown
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@MustRunOnChangesInAnalysisApi
class KdDocumentationExtraTest : BaseAbstractTest() {
    private val configuration = dokkaConfiguration {
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/main/kotlin")
            }
        }
    }

    @Test
    fun `KdDocumentation extra embeds raw markdown description, semantic links and block tags`() {
        testInline(
            """
            |/src/main/kotlin/Test.kt
            |
            |/**
            | * Summary with a [Foo] link and `code`.
            | *
            | * @param x the parameter of type [Foo]
            | * @return the [Foo] value
            | */
            |fun f(x: Int) = Foo()
            |
            |class Foo
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { m ->
                val function = m.packages.single().functions.single { it.name == "f" }
                val extra = assertNotNull(function.extra[KdDocumentationExtra], "KdDocumentationExtra is missing")
                val documentation = extra.content.values.single()

                // the description is flat raw markdown with the link extracted as a semantic node
                val firstNode = assertIs<KdRawMarkdown>(documentation.content.first())
                assertTrue("Summary with a " in firstNode.content, "unexpected first content node: ${documentation.content}")
                val link = assertIs<KdDocumentationLink>(documentation.content[1])
                assertEquals("Foo", assertIs<KdRawMarkdown>(link.children.single()).content)
                assertTrue(
                    documentation.content.drop(2).any { it is KdRawMarkdown && "`code`" in it.content },
                    "raw markdown run with the code span is missing: ${documentation.content}"
                )

                val paramTag = documentation.tags.single { it.name == "param" }
                assertEquals("x", paramTag.subject)
                assertEquals("the parameter of type ", assertIs<KdRawMarkdown>(paramTag.content.first()).content)
                assertIs<KdDocumentationLink>(paramTag.content.last())

                val returnTag = documentation.tags.single { it.name == "return" }
                assertEquals("the ", assertIs<KdRawMarkdown>(returnTag.content[0]).content)
                assertEquals("Foo", assertIs<KdRawMarkdown>(assertIs<KdDocumentationLink>(returnTag.content[1]).children.single()).content)
                assertEquals(" value", assertIs<KdRawMarkdown>(returnTag.content[2]).content)
            }
        }
    }

    @Test
    fun `KdDocumentation extra is absent for declarations without KDoc`() {
        testInline(
            """
            |/src/main/kotlin/Test.kt
            |
            |fun f() = Unit
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { m ->
                val function = m.packages.single().functions.single()
                assertEquals(null, function.extra[KdDocumentationExtra])
            }
        }
    }

    @Test
    fun `KdDocumentation extra embeds raw JavaDoc with inline tags and block tags`() {
        val javaConfiguration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            |/src/main/java/Test.java
            |
            |public class Test {
            |    /**
            |     * Creates a {@link Bar} with the given name.
            |     * <b>Bold:</b> {@code create("John")}
            |     *
            |     * @param name the user's name
            |     * @return a new {@link Bar}
            |     */
            |    public Test create(String name) { return null; }
            |}
            |
            |class Bar {}
            """.trimIndent(),
            javaConfiguration
        ) {
            documentablesMergingStage = { m ->
                val testClass = m.packages.single().classlikes.single { it.name == "Test" }
                val function = testClass.childrenOfType<DFunction>().single { it.name == "create" }
                val documentation = assertNotNull(function.extra[KdDocumentationExtra]).content.values.single()

                val description = documentation.content
                assertTrue(
                    assertIs<KdRawHtml>(description[0]).content.contains("Creates a"),
                    "unexpected first description node: $description"
                )
                assertEquals("Bar", assertIs<KdRawHtml>(assertIs<KdDocumentationLink>(description[1]).children.single()).content)
                assertTrue(
                    description.any { it is KdRawHtml && "<b>Bold:</b>" in it.content },
                    "raw HTML run is missing: $description"
                )
                val code = description.filterIsInstance<KdInlineCode>().single()
                assertEquals("""create("John")""", assertIs<KdRawHtml>(code.children.single()).content)

                val paramTag = documentation.tags.single { it.name == "param" }
                assertEquals("name", paramTag.subject)
                assertEquals("the user's name", assertIs<KdRawHtml>(paramTag.content.single()).content)

                val returnTag = documentation.tags.single { it.name == "return" }
                assertEquals("a new ", assertIs<KdRawHtml>(returnTag.content[0]).content)
                assertEquals("Bar", assertIs<KdRawHtml>(assertIs<KdDocumentationLink>(returnTag.content[1]).children.single()).content)
            }
        }
    }

    @Test
    fun `KdDocumentation extra of a Kotlin override inherits the raw JavaDoc of the overridden Java declaration`() {
        val mixedConfiguration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/kotlin", "src/main/java")
                }
            }
        }

        testInline(
            """
            |/src/main/java/JBase.java
            |
            |public class JBase {
            |    /** Base doc with {@code inline} code. */
            |    public void foo() {}
            |}
            |
            |/src/main/kotlin/Test.kt
            |
            |class K : JBase() {
            |    override fun foo() {}
            |}
            """.trimIndent(),
            mixedConfiguration
        ) {
            documentablesMergingStage = { m ->
                val kClass = m.packages.single().classlikes.single { it.name == "K" }
                val function = kClass.childrenOfType<DFunction>().single { it.name == "foo" }
                val documentation = assertNotNull(function.extra[KdDocumentationExtra]).content.values.single()
                assertTrue(
                    documentation.content.any { it is KdRawHtml && "Base doc with" in it.content },
                    "inherited raw JavaDoc is missing: ${documentation.content}"
                )
                assertEquals(
                    "inline",
                    assertIs<KdRawHtml>(assertIs<KdInlineCode>(documentation.content.filterIsInstance<KdInlineCode>().single()).children.single()).content
                )
            }
        }
    }

    @Test
    fun `KdDocumentation extra of enum values, valueOf and entries holds the raw template markdown`() {
        testInline(
            """
            |/src/main/kotlin/Test.kt
            |
            |enum class E { A }
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { m ->
                val enum = m.packages.single().classlikes.single()
                val valuesFunction = enum.childrenOfType<DFunction>().single { it.name == "values" }
                val valueOfFunction = enum.childrenOfType<DFunction>().single { it.name == "valueOf" }

                for (documentable in listOf(valuesFunction, valueOfFunction)) {
                    val extra = documentable.extra[KdDocumentationExtra]
                    val name = documentable.name
                    val documentation = assertNotNull(extra, "missing extra on $name").content.values.single()
                    val raw = assertIs<KdRawMarkdown>(documentation.content.single())
                    assertTrue(raw.content.isNotBlank(), "empty template on $name")
                }
            }
        }
    }
}
