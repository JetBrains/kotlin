/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import com.intellij.openapi.util.Version
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SinceTagProblemTest {
    private val declaration = "'pkg.f'"
    private val id = DeclarationId("f(): Unit", "pkg")
    private val availability = ApiAvailability(version(Product.KOTLIN, "2.4"), version(Product.INTELLIJ_IDEA, "2026.2"))

    @Test
    fun testMessages() {
        assertMessage(SinceTagProblem.RepeatedTag(declaration), "'pkg.f' has more than one '@since' tag")
        assertMessage(
            SinceTagProblem.TagNotLast(declaration),
            "'pkg.f': the '@since' tag has to be the last line of its KDoc, after any other tags",
        )
        assertMessage(SinceTagProblem.TagWithoutEmptyLine(declaration), "'pkg.f': the '@since' tag has to be preceded by an empty line")
        assertMessage(
            SinceTagProblem.MalformedTag(declaration, "Kotlin 2.4.0 and IntelliJ IDEA 2026.2"),
            "'pkg.f' has a malformed tag '@since Kotlin 2.4.0 and IntelliJ IDEA 2026.2'; expected '@since Kotlin X.Y[.Z] and " +
                    "IntelliJ IDEA YYYY.N', e.g., '@since Kotlin 2.4 and IntelliJ IDEA 2026.2'",
        )
        assertMessage(
            SinceTagProblem.TooNewTag(
                declaration, Product.INTELLIJ_IDEA, version(Product.INTELLIJ_IDEA, "2027.2"), version(Product.INTELLIJ_IDEA, "2027.1"),
            ),
            "'pkg.f' has the IntelliJ IDEA version '2027.2' which is newer than the current '2027.1', the newest file of " +
                    "'api/changelog-intellij'; right after a release branch is cut, add an empty '<release>.md' file to both " +
                    "changelog directories; otherwise adjust the version of a backported declaration to the release of this branch",
        )
        assertMessage(
            SinceTagProblem.RedundantTag(declaration, availability),
            "'pkg.f' repeats the releases 'Kotlin 2.4 and IntelliJ IDEA 2026.2' inherited from its container; remove the " +
                    "redundant '@since' tag",
        )
        assertMessage(
            SinceTagProblem.ConstructorPropertyWithTag(declaration),
            "'pkg.f' is a property of the public primary constructor and shares the releases of the class; remove the '@since' tag",
        )
        assertMessage(
            SinceTagProblem.ConstructorPropertyAddedLater(declaration, availability),
            "'pkg.f' is a property of the public primary constructor and shares the releases of the class, but the changelogs " +
                    "record it as added in 'Kotlin 2.4 and IntelliJ IDEA 2026.2'; advance the '@since' tag of the class",
        )
        assertMessage(
            SinceTagProblem.ImplementationDetailWithTag(declaration),
            "'pkg.f' is an implementation detail and must not have a '@since' tag; remove the tag",
        )
        assertMessage(
            SinceTagProblem.TagAfterRecordedChange(id, Product.KOTLIN, version(Product.KOTLIN, "2.5"), version(Product.KOTLIN, "2.4")),
            "`f(): Unit` in `pkg` is tagged with Kotlin 2.5, but the changelog records a change of it in 2.4, so it cannot have " +
                    "appeared later than that; fix the tag or the changelog",
        )
        assertMessage(
            SinceTagProblem.TagNotAfterRemoval(id, Product.KOTLIN, version(Product.KOTLIN, "2.4")),
            "`f(): Unit` in `pkg` was removed in Kotlin 2.4 according to the changelog; a declaration added again is available " +
                    "since the release it reappears in, so tag it with a later release",
        )
    }

    private fun assertMessage(problem: SinceTagProblem, expected: String) {
        assertEquals(expected, problem.message)
    }

    private fun version(product: Product, text: String): Version = requireNotNull(product.parseVersion(text))
}
