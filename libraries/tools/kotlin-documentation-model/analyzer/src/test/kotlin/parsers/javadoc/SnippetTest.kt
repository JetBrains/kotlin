/*
 * Copyright 2014-2025 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package parsers.javadoc

import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.model.DModule
import org.jetbrains.dokka.model.doc.*
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@MustRunOnChangesInAnalysisApi
class SnippetTest : BaseAbstractTest() {
    private val testDataDir = getTestDataDir("parsers/javadoc").toAbsolutePath()

    private val configuration = dokkaConfiguration {
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/")
                analysisPlatform = "jvm"
            }
        }
    }

    private val snippetPathConfiguration = dokkaConfiguration {
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/")
                analysisPlatform = "jvm"
                samples = listOf(
                    Paths.get("$testDataDir/snippets").toString(),
                )
            }
        }
    }

    @Test
    fun `files in snippet-files directory are excluded from documentation`() {
        testInline(
            """
            |/src/main/java/example/Visible.java
            |package example;
            |public class Visible {}
            |
            |/src/main/java/example/snippet-files/Hidden.java
            |package example;
            |public class Hidden {}
            """.trimMargin(),
            configuration
        ) {
            documentablesCreationStage = { modules: List<DModule> ->
                val classNames = modules
                    .flatMap { it.packages }
                    .flatMap { it.classlikes }
                    .mapNotNull { it.name }
                    .toSet()

                assertTrue { "Visible" in classNames }
                assertFalse("Documentation should not be generated for files inside `snippet-files` directory") { "Hidden" in classNames }
            }
        }
    }

    @Test
    fun `external snippet from snippet-path using file attribute`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * {@snippet file="WholeFileSnippet.java"}
            | */
            | public class Test {}
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |/*
                                    | * Copyright 2014-2025 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
                                    | */
                                    |
                                    |public class WholeFileSnippet {
                                    |    public static void processData() {
                                    |        List<String> items = new ArrayList<>();
                                    |        items.add("item1");
                                    |        items.add("item2");
                                    |    }
                                    |}
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "java")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `external snippet from snippet-path using class attribute`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * {@snippet class="WholeFileSnippet"}
            | */
            | public class Test {}
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |/*
                                    | * Copyright 2014-2025 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
                                    | */
                                    |
                                    |public class WholeFileSnippet {
                                    |    public static void processData() {
                                    |        List<String> items = new ArrayList<>();
                                    |        items.add("item1");
                                    |        items.add("item2");
                                    |    }
                                    |}
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "java")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `external snippet from snippet-path with region using file attribute and @end with region name`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * {@snippet file="ExternalSnippets.java" region="configSetup"}
            | */
            | public class Test {}
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |Config config = new Config();
                                    |config.setEnabled(true);
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "java")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `external snippet from snippet-path with region using class attribute and anonymous @end`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * {@snippet class="ExternalSnippets" region="validation"}
            | */
            | public class Test {}
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |if (value != null && value.length() > 0) {
                                    |    return true;
                                    |}
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "java")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `properties snippets from different sources with lang attribute`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * Inline properties snippet:
            | * {@snippet lang="properties" :
            | * # inline properties
            | * app.name=MyApp
            | * app.version=1.0.0
            | * }
            | *
            | * External snippet from snippet-files:
            | * {@snippet lang="properties" file="app.properties"}
            | *
            | * External snippet from snippet-path:
            | * {@snippet lang="properties" file="config.properties" region="config"}
            | */
            | public class Test {}
            |
            |/src/main/java/example/snippet-files/app.properties
            |# snippet-files properties
            |db.host=localhost
            |db.port=5432
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        P(
                            children = listOf(
                                Text("Inline properties snippet: ")
                            )
                        ),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |# inline properties
                                    |app.name=MyApp
                                    |app.version=1.0.0
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "properties")
                        ),
                        Text(" External snippet from snippet-files: "),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |# snippet-files properties
                                    |db.host=localhost
                                    |db.port=5432
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "properties")
                        ),
                        Text(" External snippet from snippet-path: "),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |local.timezone=PST
                                    |local.zip=94123
                                    |local.area-code=415
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "properties")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `kotlin snippets from different sources with lang attribute`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * Inline Kotlin snippet:
            | * {@snippet lang="kotlin" :
            | * fun greet(name: String) {
            | *     println("Hello, ${'$'}name!")
            | * }
            | * }
            | *
            | * External snippet from snippet-files:
            | * {@snippet lang="kotlin" file="Extensions.kt"}
            | *
            | * External snippet from snippet-path:
            | * {@snippet lang="kotlin" file="KotlinSnippets.kt" region="dataClass"}
            | */
            | public class Test {}
            |
            |/src/main/java/example/snippet-files/Extensions.kt
            |// Extension function
            |fun String.capitalize(): String {
            |    return this.replaceFirstChar { it.uppercase() }
            |}
            """.trimMargin(),
            snippetPathConfiguration,
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        P(
                            children = listOf(
                                Text("Inline Kotlin snippet: ")
                            )
                        ),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |fun greet(name: String) {
                                    |    println("Hello, ${'$'}name!")
                                    |}
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "kotlin")
                        ),
                        Text(" External snippet from snippet-files: "),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |// Extension function
                                    |fun String.capitalize(): String {
                                    |    return this.replaceFirstChar { it.uppercase() }
                                    |}
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "kotlin")
                        ),
                        Text(" External snippet from snippet-path: "),
                        CodeBlock(
                            children = listOf(
                                Text(
                                    """
                                    |data class User(
                                    |    val name: String,
                                    |    val age: Int
                                    |)
                                    """.trimMargin()
                                )
                            ),
                            params = mapOf("lang" to "kotlin")
                        )
                    ),
                    root.children
                )
            }
        }
    }

    @Test
    fun `incorrect hybrid snippet`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example;
            |
            | /**
            | * {@snippet file="HybridSnippet.java" region="example" :
            | * String first = "first line is the same"
            | * System.out.println("second line is different")
            | * System.out.println("third line is the same")
            | * }
            | */
            | public class Test {}
            |
            |/src/main/java/example/snippet-files/HybridSnippet.java
            |package example;
            |
            |public class HybridSnippet {
            |    public void example() {
            |        // @start region="example"
            |        String first = "first line is the same"
            |        String second = "second line is different"
            |        System.out.println("third line is the same")
            |        // @end
            |    }
            |}
            """.trimMargin(),
            configuration
        ) {
            documentablesCreationStage = { modules ->
                val root = getFirstClassDocRoot(modules)

                assertEquals(
                    listOf(
                        CodeBlock(
                            children = listOf(
                                Text(
                                    "String first = \"first line is the same\"\n" +
                                            "System.out.println(\"second line is different\")\n" +
                                            "System.out.println(\"third line is the same\")"
                                )
                            ),
                            params = mapOf("lang" to "java")
                        )
                    ),
                    root.children,
                    "inline snippet is returned"
                )

                // with AA java analysis it's reported twice: once for constructor, once for class
                // with PSI: just once
                assertTrue { logger.warningsCount == 1 || logger.warningsCount == 2 }

                val warnMessage = logger.warnMessages.first()

                val path = modules.first().sourceSets.first().sourceRoots.first().invariantSeparatorsPath

                assertEquals(
                    warnMessage.replace(path, "PATH"),
                    """
                        @snippet (file:///PATH/main/java/example/Test.java:4:4): inline and external snippets are not the same in the hybrid snippet (after formatting and escaping are applied).
                        diff:
                        line 2:
                        inline: 'System.out.println(&quot;second line is different&quot;)'
                        external: 'String second = &quot;second line is different&quot;'
                    """.trimIndent()
                )
            }
        }
    }

    private fun getFirstClassDocRoot(modules: List<DModule>) =
        modules.single { it.packages.any { pkg -> pkg.classlikes.isNotEmpty() } }.packages.single { it.classlikes.isNotEmpty() }.classlikes.single().documentation.values.first().children.first().root
}
