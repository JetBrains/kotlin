/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.tests

import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import utils.comments
import kotlin.test.Test
import kotlin.test.assertEquals

class ParserTest : BaseAbstractTest() {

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
                val documentedClass = module.packages.single().classlikes.single()
                assertEquals("text\ntext", documentedClass.comments())
            }
        }
    }
}
