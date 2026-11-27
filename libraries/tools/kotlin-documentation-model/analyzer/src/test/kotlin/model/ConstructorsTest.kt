/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package model

import org.jetbrains.dokka.model.*
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import kotlin.test.Test
import utils.*

@MustRunOnChangesInAnalysisApi
class ConstructorsTest : AbstractModelTest("/src/main/kotlin/constructors/Test.kt", "constructors") {

    @Test
    fun `should have actual constructor`() {
        val configuration = dokkaConfiguration {
            sourceSets {
                val common = sourceSet {
                    name = "common"
                    displayName = "common"
                    analysisPlatform = "common"
                    sourceRoots = listOf("src/main/kotlin/common/Test.kt")
                }

                sourceSet {
                    name = "jvm"
                    displayName = "jvm"
                    analysisPlatform = "jvm"
                    sourceRoots = listOf("src/main/kotlin/jvm/Test.kt")
                    dependentSourceSets = setOf(common.value.sourceSetID)
                }
            }
        }

        testInline(
            """
            |/src/main/kotlin/common/Test.kt
            |package multiplatform
            |
            |expect class A()
            |
            |/src/main/kotlin/jvm/Test.kt
            |package multiplatform
            |actual class A{
            |    actual constructor(){}
            |}
        """.trimMargin(),
            configuration
        ) {
            preMergeDocumentablesTransformationStage = {
                val actualClasslike = it.first { it.sourceSets.single().displayName == "common" }.packages.flatMap { it.classlikes }.first() as DClass
                actualClasslike.name equals "A"
                val actualConstructor = actualClasslike.constructors.first { it.sourceSets.single().displayName == "common" }
                actualConstructor.isExpectActual equals true

                val expectClasslike = it.first { it.sourceSets.single().displayName == "jvm" }.packages.flatMap { it.classlikes }.first() as DClass
                expectClasslike.name equals "A"
                val expectConstructor = expectClasslike.constructors.first { it.sourceSets.single().displayName == "jvm" }
                expectConstructor.isExpectActual equals true
            }
            documentablesMergingStage = {
                val classlike = it.packages.flatMap { it.classlikes }.first() as DClass
                classlike.name equals "A"
                val constructor = classlike.constructors.single()
                constructor.isExpectActual equals true
                constructor.sourceSets counts 2
            }
        }
    }
}
