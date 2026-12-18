/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package translators

import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import kotlin.test.Ignore
import kotlin.test.Test


@MustRunOnChangesInAnalysisApi
class JavadocParserTest : BaseAbstractTest() {
    // TODO https://github.com/JetBrains/kotlin/pull/10795#discussion_r4970201713
    @Test
    @Ignore("https://github.com/Kotlin/dokka/issues/4572")
    fun `should resolve javadoc link to a method overriding a classpath method #4543`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                sourceSet {
                    sourceRoots = listOf("src/main/java")
                }
            }
        }

        testInline(
            """
            /src/main/java/sample/StringList.java
            package sample;
            import java.util.LinkedList;

            public class StringList extends LinkedList<String> {
                /**
                 * no class: {@link #getFirst() a}
                 * with class: {@link StringList#getFirst() b}
                 * parent: {@link LinkedList#getFirst() c}
                 */
                @Override
                public String getFirst() {
                    return super.getFirst();
                }
            }
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                /*   val getter = assertNotNull((module.dfs { it.name == "first" && it is DProperty } as DProperty).getter)
                 val description = getter.documentation.values.single().children
                     .filterIsInstance<Description>().single()

               val allLinks = mutableListOf<DocumentationLink>()
                 fun collect(node: DocTag) {
                     if (node is DocumentationLink) allLinks += node
                     node.children.forEach { collect(it) }
                 }
                 description.children.forEach { collect(it) }

                 // All three links must resolve, and the ones without an explicit parent class
                 // must point to the overriding (child) declaration in StringList, not the parent.
                 assertEquals(3, allLinks.size, "Expected all three @link references to resolve")

                 val noClassLink = allLinks.single { it.text().trim() == "a" }
                 val withClassLink = allLinks.single { it.text().trim() == "b" }
                 val parentLink = allLinks.single { it.text().trim() == "c" }

                 assertEquals(DRI("sample", "StringList", Callable("getFirst", null, emptyList())), noClassLink.dri)
                 assertEquals(DRI("sample", "StringList", Callable("getFirst", null, emptyList())), withClassLink.dri)
                 assertEquals(DRI("java.util", "LinkedList", Callable("getFirst", null, emptyList())), parentLink.dri)

                 assertEquals(
                     0,
                     logger.warningsCount,
                     "There should be no unresolved JavaDoc link warnings"
                 )*/
            }
        }
    }
}
