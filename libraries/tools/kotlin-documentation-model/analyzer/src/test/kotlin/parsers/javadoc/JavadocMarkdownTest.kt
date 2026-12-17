/*
 * Copyright 2014-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package parsers.javadoc

import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals

class JavadocMarkdownTest : BaseAbstractTest() {
    private val configuration = dokkaConfiguration {
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/")
                analysisPlatform = "jvm"
            }
        }
    }

    @Ignore // TODO: KT-90413 KDM: Handling of unresolved references
    @Test
    fun `should warn about unresolved links`() {
        testInline(
            """
            |/src/main/java/example/Test.java
            |package example
            |
            | /// [UnresolvedLink]
            | /// [java.util.HashMap] is resolved
            | public class Test {}
            """.trimMargin(),
            configuration,
        ) {
            documentablesMergingStage = { m ->
                val warn = logger.warnMessages.first()
                val path = m.sourceSets.first().sourceRoots.first().invariantSeparatorsPath

                assertEquals(
                    "Couldn't resolve JavaDoc link 'UnresolvedLink' in file:///PATH/main/java/example/Test.java:3:7",
                    warn.replace(path, "PATH")
                )
            }
        }
    }
}
