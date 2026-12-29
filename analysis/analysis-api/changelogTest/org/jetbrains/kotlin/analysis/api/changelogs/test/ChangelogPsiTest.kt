/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import com.intellij.psi.PsiFile
import org.jetbrains.kotlin.AbstractAnalysisApiCodebaseValidationTest
import org.jetbrains.kotlin.analysis.api.changelogs.ApiDeclaration
import org.jetbrains.kotlin.analysis.api.changelogs.ApiDeclarationCollector
import org.jetbrains.kotlin.analysis.api.changelogs.SinceTagStatus
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.SINCE_TAG
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.jetbrains.kotlin.analysis.api.changelogs.planTagInsertions
import org.jetbrains.kotlin.analysis.api.changelogs.presentableName
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals

/** The PSI side on files built in memory: the collection of the declarations, the `@since` tags, and the insertions planned. */
class ChangelogPsiTest : AbstractAnalysisApiCodebaseValidationTest() {
    override val sourceDirectories: List<SourceDirectory.ForValidation> = emptyList()

    private val current = ApiAvailability(version(Product.KOTLIN, "2.5.20"), version(Product.INTELLIJ_IDEA, "2027.1"))
    private val old = ApiAvailability(version(Product.KOTLIN, "2.4"), version(Product.INTELLIJ_IDEA, "2026.2"))

    private lateinit var psiFactory: KtPsiFactory

    override fun processFile(file: File, psiFile: PsiFile) {}

    @BeforeEach
    fun createPsiFactory() {
        psiFactory = KtPsiFactory(createProjectEnvironment().project)
    }

    private fun collect(text: String): ApiDeclarationCollector {
        val collector = ApiDeclarationCollector(current)
        collector.collect(psiFactory.createFile(FILE.name, text), FILE)
        return collector
    }

    private fun assertCollected(text: String, declarations: List<String>, problems: List<SinceTagProblem> = emptyList()) {
        val collection = collect(text)
        assertEquals(declarations, collection.declarations.map { describe(it) })
        assertEquals(problems, collection.problems)
    }

    /** Asserts that [text] needs no tag insertions for the [recorded] releases, and that planning them reports [problems]. */
    private fun assertPlanned(text: String, recorded: Map<DeclarationId, ApiAvailability>, problems: List<SinceTagProblem>) {
        val found = mutableListOf<SinceTagProblem>()
        assertEquals(emptyMap(), planTagInsertions(collect(text).declarations, recorded, found::add))
        assertEquals(problems, found)
    }

    @Test
    fun testCollectsPublicDeclarations() {
        assertCollected(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             */
            @KaExperimentalApi
            public abstract class Outer(public val value: Int) : Base() {
                public abstract fun member(): Int

                override fun toString(): String = ""

                public companion object {
                    public val shared: Int = 0
                }

                private fun hidden() {}
            }

            public enum class Kind { A, B { override fun toString(): String = "" } }

            public sealed class Sealed(public val payload: String)

            public fun top(): Unit = Unit
            """.trimIndent(),
            listOf(
                "`Outer` in `pkg`: Kotlin 2.4 and IntelliJ IDEA 2026.2, experimental",
                "`value: Int` in `pkg.Outer`: Kotlin 2.4 and IntelliJ IDEA 2026.2, no tag of its own",
                "`member(): Int` in `pkg.Outer`: Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "'pkg.Outer.toString' without id: Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "'pkg.Outer.Companion' without id: Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "`shared: Int` in `pkg.Outer.Companion`: Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "`Kind` in `pkg`: untagged",
                "`A` in `pkg.Kind`: untagged",
                "`B` in `pkg.Kind`: untagged",
                "`Sealed` in `pkg`: untagged",
                "`payload: String` in `pkg.Sealed`: untagged",
                "`top(): Unit` in `pkg`: untagged",
            ),
        )
    }

    @Test
    fun testImplementationDetailWithTag() {
        assertCollected(
            """
            package pkg

            @KaImplementationDetail
            public class Detail {
                /** @since Kotlin 2.4 and IntelliJ IDEA 2026.2 */
                public fun f() {}
            }

            public fun top(): Unit = Unit
            """.trimIndent(),
            listOf("`top(): Unit` in `pkg`: untagged"),
            listOf(SinceTagProblem.ImplementationDetailWithTag("'pkg.Detail.f'")),
        )
    }

    @Test
    fun testSimple() {
        assertCollected(
            """
            package pkg

            /** Doc. */
            public fun untagged() {}

            /**
             * Doc.
             *
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             */
            public fun tagged() {}
            """.trimIndent(),
            listOf("`untagged(): Unit` in `pkg`: untagged", "`tagged(): Unit` in `pkg`: Kotlin 2.4 and IntelliJ IDEA 2026.2"),
        )
    }

    @Test
    fun testMalformedTag() {
        assertCollected(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.4.0 and IntelliJ IDEA 2026.2
             */
            public fun malformed() {}
            """.trimIndent(),
            listOf("`malformed(): Unit` in `pkg`: invalid"),
            listOf(SinceTagProblem.MalformedTag("'pkg.malformed'", "Kotlin 2.4.0 and IntelliJ IDEA 2026.2")),
        )
    }

    @Test
    fun testMisplacedTag() {
        assertCollected(
            """
            package pkg

            /**
             * Doc.
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             * @see misplaced
             */
            public fun misplaced() {}
            """.trimIndent(),
            listOf("`misplaced(): Unit` in `pkg`: Kotlin 2.4 and IntelliJ IDEA 2026.2"),
            listOf(SinceTagProblem.TagNotLast("'pkg.misplaced'"), SinceTagProblem.TagWithoutEmptyLine("'pkg.misplaced'")),
        )
    }

    @Test
    fun testRepeatedTag() {
        assertCollected(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             */
            public fun repeated() {}
            """.trimIndent(),
            listOf("`repeated(): Unit` in `pkg`: Kotlin 2.4 and IntelliJ IDEA 2026.2"),
            listOf(SinceTagProblem.RepeatedTag("'pkg.repeated'"), SinceTagProblem.TagWithoutEmptyLine("'pkg.repeated'")),
        )
    }

    @Test
    fun testTooNewTag() {
        assertCollected(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.6 and IntelliJ IDEA 2027.2
             */
            public fun tooNew() {}
            """.trimIndent(),
            listOf("`tooNew(): Unit` in `pkg`: invalid"),
            listOf(
                SinceTagProblem.TooNewTag("'pkg.tooNew'", Product.KOTLIN, version(Product.KOTLIN, "2.6"), current.kotlin),
                SinceTagProblem.TooNewTag(
                    "'pkg.tooNew'", Product.INTELLIJ_IDEA, version(Product.INTELLIJ_IDEA, "2027.2"), current.intellij,
                ),
            ),
        )
    }

    @Test
    fun testInsertsMissingTags() {
        val collection = collect(
            """
            package pkg

            /** Doc. */
            public class Fresh(public val value: Int) {
                /** Doc. */
                public fun same(): Int = value

                /**
                 * Doc.
                 *
                 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
                 */
                public fun later(): Int = value
            }

            /** Doc. */
            public fun top(): Int = 0
            """.trimIndent()
        )
        val recorded = mapOf(
            DeclarationId("Fresh", "pkg") to old,
            DeclarationId("value: Int", "pkg.Fresh") to old,
            DeclarationId("same(): Int", "pkg.Fresh") to old,
            DeclarationId("later(): Int", "pkg.Fresh") to current,
            DeclarationId("top(): Int", "pkg") to current,
        )
        val problems = mutableListOf<SinceTagProblem>()
        val insertions = planTagInsertions(collection.declarations, recorded, problems::add)
        assertEquals(setOf(FILE), insertions.keys)
        assertEquals(
            listOf(
                "'pkg.Fresh': $SINCE_TAG Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "'pkg.top': $SINCE_TAG Kotlin 2.5.20 and IntelliJ IDEA 2027.1",
            ),
            insertions.getValue(FILE).map { (declaration, tag) -> "${declaration.presentableName()}: $tag" },
        )
        assertEquals(emptyList(), problems)

        val rewritten = collect(fileTextWithKDocTags(insertions.getValue(FILE)))
        assertEquals(
            listOf(
                "`Fresh` in `pkg`: Kotlin 2.4 and IntelliJ IDEA 2026.2",
                "`top(): Int` in `pkg`: Kotlin 2.5.20 and IntelliJ IDEA 2027.1",
            ),
            rewritten.declarations.filter { it.container == null }.map { describe(it) },
        )
        assertEquals(emptyMap(), planTagInsertions(rewritten.declarations, recorded, problems::add))
        assertEquals(emptyList(), problems)
    }

    @Test
    fun testConstructorPropertyAddedLater() {
        assertPlanned(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             */
            public class Fresh(public val value: Int)
            """.trimIndent(),
            mapOf(DeclarationId("Fresh", "pkg") to old, DeclarationId("value: Int", "pkg.Fresh") to current),
            listOf(SinceTagProblem.ConstructorPropertyAddedLater("'pkg.Fresh.value'", current)),
        )
    }

    @Test
    fun testRedundantTag() {
        assertPlanned(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
             */
            public class Fresh {
                /**
                 * Doc.
                 *
                 * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
                 */
                public fun redundant(): Int = 0
            }
            """.trimIndent(),
            mapOf(DeclarationId("Fresh", "pkg") to old, DeclarationId("redundant(): Int", "pkg.Fresh") to old),
            listOf(SinceTagProblem.RedundantTag("'pkg.Fresh.redundant'", old)),
        )
    }

    @Test
    fun testInvalidContainerTag() {
        assertPlanned(
            """
            package pkg

            /**
             * Doc.
             *
             * @since Kotlin 2.4.0 and IntelliJ IDEA 2026.2
             */
            public class Broken {
                /**
                 * Doc.
                 *
                 * @since Kotlin 2.4 and IntelliJ IDEA 2026.2
                 */
                public fun child(): Int = 0
            }
            """.trimIndent(),
            mapOf(DeclarationId("Broken", "pkg") to old, DeclarationId("child(): Int", "pkg.Broken") to old),
            emptyList(),
        )
    }

    @Test
    fun testKDocLayouts() {
        val tag = "$SINCE_TAG Kotlin 2.4 and IntelliJ IDEA 2026.2"
        val collection = collect(
            """
            package pkg

            /** Doc. */
            public fun oneLine() {}

            /**
             * Doc.
             */
            public fun separateLines() {}

            /** Doc.
             */
            public fun textAfterTheOpening() {}

            /**
             * Doc. */
            public fun textBeforeTheClosing() {}

            public fun undocumented() {}
            """.trimIndent()
        )
        val rewritten = fileTextWithKDocTags(collection.declarations.map { CodebaseDeclarationKDocTag(it.declaration, tag) })
        assertEquals(
            """
            package pkg

            /**
             * Doc.
             *
             * $tag
             */
            public fun oneLine() {}

            /**
             * Doc.
             *
             * $tag
             */
            public fun separateLines() {}

            /** Doc.
             *
             * $tag
             */
            public fun textAfterTheOpening() {}

            /**
             * Doc.
             *
             * $tag
             */
            public fun textBeforeTheClosing() {}

            /**
             * $tag
             */
            public fun undocumented() {}
            """.trimIndent(),
            rewritten,
        )
        assertEquals(emptyList(), collect(rewritten).problems)
    }

    private fun describe(declaration: ApiDeclaration): String = buildString {
        append(declaration.id?.toString() ?: "${declaration.presentableName} without id")
        append(": ")
        append(
            when (val status = declaration.status) {
                is SinceTagStatus.Tagged -> status.availability.toString()
                SinceTagStatus.Untagged -> "untagged"
                SinceTagStatus.Invalid -> "invalid"
            }
        )
        for (marker in declaration.markers) append(", ").append(marker.qualifier)
        if (!declaration.canCarryTag) append(", no tag of its own")
    }

    private fun version(product: Product, text: String) = requireNotNull(product.parseVersion(text))

    companion object {
        private val FILE = File("Test.kt")
    }
}
