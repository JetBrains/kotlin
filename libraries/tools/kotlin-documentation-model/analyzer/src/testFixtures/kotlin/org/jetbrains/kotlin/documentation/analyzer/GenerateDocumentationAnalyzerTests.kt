/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5
import org.jetbrains.kotlin.generators.model.annotation
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi

fun main(args: Array<String>) {
    generateTestGroupSuiteWithJUnit5(args) {
        testGroup(
            testsRoot = args[0],
            testDataRoot = "libraries/tools/kotlin-documentation-model/analyzer/src/testData",
        ) {
            testClass<AbstractProjectsGoldenTest> {
                model("projects")
            }
            testClass<AbstractTypesGoldenTest> {
                model("elementFields/types")
            }
            testClass<AbstractAnnotationsGoldenTest> {
                model("elementFields/annotations")
            }
            testClass<AbstractDeprecatedGoldenTest> {
                model("elementFields/deprecated")
            }
            testClass<AbstractSinceGoldenTest> {
                model("elementFields/since")
            }
            testClass<AbstractThrowsGoldenTest> {
                model("elementFields/throws")
            }
            testClass<AbstractOverridensGoldenTest> {
                model("elementFields/overridens")
            }
            testClass<AbstractKdmDocumentationGoldenTest> {
                model("elementFields/documentation", excludeDirs = listOf("links"))
            }
            testClass<AbstractKdmDocumentationGoldenTest>(
                suiteTestClassName = "KdmDocumentationLinksGoldenTestGenerated",
                annotations = listOf(annotation(MustRunOnChangesInAnalysisApi::class.java))
            ) {
                model("elementFields/documentation/links")
            }
            testClass<AbstractKdmKotlinSourceRoundTripTest> {
                model("roundTrip")
            }
            testClass<AbstractUniqueDeclarationIdGoldenTest> {
                model("declarationIds")
            }
        }
    }
}
