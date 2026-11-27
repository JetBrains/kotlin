/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package model

import org.jetbrains.dokka.Platform
import org.jetbrains.dokka.base.testApi.testRunner.BaseAbstractTest
import org.jetbrains.dokka.model.dfs
import org.jetbrains.dokka.model.withDescendants
import org.jetbrains.dokka.utilities.firstIsInstanceOrNull
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import kotlin.test.Test

@MustRunOnChangesInAnalysisApi
class MultiLanguageInheritanceTest : BaseAbstractTest() {
    @Test
    fun `should not try to find javadoc for non JVM source set`() {
        // Bug #3209 is actual for Dokka K1
        // Technical note: `KtPropertyAccessor`, i.e. `<get-withHintType>`,  is not KtCallableDeclaration so `findKDoc` returns null
        // Meanwhile, `getJavaDocs()` for KtPropertyAccessor tries to unexpectedly parse the KDoc documentation of property, i.e. `withHintType`

        val nonJvmConfiguration = dokkaConfiguration {
            suppressObviousFunctions = false
            sourceSets {
                sourceSet {
                    analysisPlatform = Platform.common.key
                    sourceRoots = listOf("src/main/kotlin")
                }
            }
        }

        testInline(
            """
            |/src/main/kotlin/sample/Parent.kt
            |package sample
            |
            |/**
            | * Sample description from parent
            | */
            |interface Parent {
            |    /**
            |    * Sample description from parent
            |    */  
            |    val withHintType: String
            |}
            |
            |/src/main/kotlin/sample/Child.kt
            |package sample
            |public class Child : Parent {
            |   override val withHintType: String 
            |    get() = ""
            |}
            """.trimIndent(),
            nonJvmConfiguration
        ) { }
    }
}
