/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.generators.dsl.TestGroup.TestClass
import org.jetbrains.kotlin.generators.dsl.junit5.generateTestGroupSuiteWithJUnit5
import org.jetbrains.kotlin.generators.util.TestGeneratorUtil
import org.jetbrains.kotlin.generators.util.TestGeneratorUtil.canFreezeIDE
import org.jetbrains.kotlin.test.runners.*
import org.jetbrains.kotlin.test.runners.codegen.*
import org.jetbrains.kotlin.test.runners.codegen.inlineScopes.*
import org.jetbrains.kotlin.test.runners.ir.AbstractFirKmpTreeJvmIrSourceRangesTest
import org.jetbrains.kotlin.test.runners.ir.AbstractFirKmpTreeJvmIrTextTest
import org.jetbrains.kotlin.test.runners.ir.AbstractFirLightTreeJvmIrSourceRangesTest
import org.jetbrains.kotlin.test.runners.ir.AbstractFirLightTreeJvmIrTextTest

fun main(args: Array<String>) {
    val mainClassName = TestGeneratorUtil.getMainClassName()
    val testRoot = args[0]

    generateTestGroupSuiteWithJUnit5(args, mainClassName) {
        testGroup(testRoot, testDataRoot = "compiler/testData") {
            testClass<AbstractFirLightTreeWithActualizerDiagnosticsWithLatestLanguageVersionTest>(suiteTestClassName = "FirOldFrontendMPPDiagnosticsWithLightTreeWithLatestLanguageVersionTestGenerated") {
                model("diagnostics/tests/multiplatform", pattern = "^(.*)\\.kts?$")
            }

            run {
                val init: TestClass.() -> Unit = {
                    model(
                        "diagnostics/tests", pattern = TestGeneratorUtil.KT,
                        excludeDirsRecursively = listOf("multiplatform", "jvm"),
                    )
                    model(
                        "diagnostics/testsWithStdLib",
                    )
                }

                testClass<AbstractFirLightTreeDiagnosticsWithLatestLanguageVersionTest>(
                    init = init
                )

                testClass<AbstractFirLightTreeDiagnosticsWithLanguageFeatureDisabledTest>(
                    init = init
                )

                testClass<AbstractFirLightTreeDiagnosticsWithoutAliasExpansionTest>(
                    init = init
                )

                testClass<AbstractFirLightTreeDiagnosticsWithParallelFrontendTest>(
                    init = init
                )
            }

            testClass<AbstractFirLightTreeForeignAnnotationsSourceJavaTest>(
                suiteTestClassName = "FirPsiOldFrontendForeignAnnotationsSourceJavaTestGenerated"
            ) {
                model("diagnostics/foreignAnnotationsTests/tests")
                model("diagnostics/foreignAnnotationsTests/java8Tests")
                model("diagnostics/foreignAnnotationsTests/java11Tests")
            }

            testClass<AbstractFirLightTreeForeignAnnotationsCompiledJavaTest>(
                suiteTestClassName = "FirPsiOldFrontendForeignAnnotationsCompiledJavaTestGenerated"
            ) {
                model(
                    "diagnostics/foreignAnnotationsTests/tests",
                    excludeDirs = listOf("externalAnnotations"),
                )
                model("diagnostics/foreignAnnotationsTests/java8Tests")
                model("diagnostics/foreignAnnotationsTests/java11Tests")
            }

            testClass<AbstractFirLightTreeForeignAnnotationsCompiledJavaWithPsiClassReadingTest>(
                suiteTestClassName = "FirPsiOldFrontendForeignAnnotationsCompiledJavaWithPsiClassReadingTestGenerated"
            ) {
                model("diagnostics/foreignAnnotationsTests/tests")
                model("diagnostics/foreignAnnotationsTests/java8Tests")
                model("diagnostics/foreignAnnotationsTests/java11Tests")
            }
        }

        testGroup(testRoot, "compiler/testData") {
            testClass<AbstractFirLoadK2CompiledJvmKotlinTest> {
                model("loadJava/compiledKotlin", extension = "kt")
                model("loadJava/compiledKotlinWithStdlib", extension = "kt")
            }

            testClass<AbstractFirLoadCompiledJvmWithAnnotationsInMetadataKotlinTest> {
                model("loadJava/compiledKotlin", extension = "kt")
                model("loadJava/compiledKotlinWithStdlib", extension = "kt")
            }
        }

        testGroup(testRoot, "compiler/") {
            fun TestClass.phasedModel(allowKts: Boolean, excludeDirsRecursively: List<String> = emptyList()) {
                val relativeRootPaths = listOf(
                    "testData/diagnostics/tests",
                    "testData/diagnostics/testsWithAnyBackend",
                    "testData/diagnostics/testsWithStdLib",
                )
                val pattern = when (allowKts) {
                    true -> TestGeneratorUtil.KT_OR_KTS
                    false -> TestGeneratorUtil.KT
                }

                for (path in relativeRootPaths) {
                    model(
                        path,
                        excludeDirs = listOf("declarations/multiplatform/k1"),
                        skipTestAllFilesCheck = true,
                        pattern = pattern.canFreezeIDE,
                        excludeDirsRecursively = excludeDirsRecursively,
                    )
                }
            }
            testClass<AbstractPhasedJvmDiagnosticKmpTreeTest> {
                phasedModel(allowKts = false)
            }
            testClass<AbstractPhasedJvmDiagnosticLightTreeTest> {
                phasedModel(allowKts = false)
            }
        }

        testGroup(testRoot, "compiler/testData/diagnostics") {
            testClass<AbstractPhasedPipelineCheckerTest> {
                model("phasedPipelineChecker")
            }

            testClass<AbstractPhasedPipelineCheckerWithLanguageFeatureDisabledTest> {
                model("phasedPipelineChecker")
            }

            testClass<AbstractFirKmpTreeDiagnosticTestSpec> {
                model("specTests", excludeDirs = listOf("helpers"))
            }

            testClass<AbstractFirLightTreeDiagnosticTestSpec> {
                model("specTests", excludeDirs = listOf("helpers"))
            }
        }

        testGroup(testRoot, "compiler/testData/diagnostics/tests/contextSensitiveResolutionUsingExpectedType") {
            testClass<AbstractPhasedJvmDiagnosticLightTreeWithContextSensitiveEnabledTest> {
                model("ideHint")
            }
        }

        testGroup(testRoot, testDataRoot = "compiler/testData/codegen") {
            testClass<AbstractFirLightTreeBlackBoxCodegenTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirLightTreeBlackBoxCodegenWithVfsIndexTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirLightTreeBlackBoxCodegenWithParallelFrontendTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractValhallaBlackBoxSmokeTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirLightTreeHeaderModeCodegenTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirPsiBlackBoxCodegenTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirKmpTreeBlackBoxCodegenTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractJvmLightTreeBlackBoxCodegenWithSeparateKmpCompilationTest> {
                model("box/multiplatform/k2")
                model("boxJvm/multiplatform/k2")
            }

            testClass<AbstractReflectionLegacyImplementationTest> {
                model("box/reflection")
                model("boxJvm/reflection")
            }

            testClass<AbstractReflectionK1CollectionsImplementationTest> {
                model("box/reflection")
                model("boxJvm/reflection")
            }
        }

        testGroup(testRoot, testDataRoot = "compiler/testData") {
            testClass<AbstractFirLightTreeBlackBoxCodegenTest>("FirLightTreeBlackBoxModernJdkCodegenTestGenerated") {
                model("codegen/boxModernJdk")
            }

            testClass<AbstractFirLightTreeBlackBoxInlineCodegenTest> {
                model("codegen/boxInline")
                model("klib/syntheticAccessors")
            }

            testClass<AbstractFirKmpTreeSteppingTest> {
                model("debug/stepping")
            }

            testClass<AbstractFirLightTreeSteppingTest> {
                model("debug/stepping")
            }

            testClass<AbstractFirKmpTreeLocalVariableTest> {
                model("debug/localVariables")
            }

            testClass<AbstractFirLightTreeLocalVariableTest> {
                model("debug/localVariables")
            }

            testClass<AbstractLocalVariableTableTest> {
                model("checkLocalVariablesTable")
            }

            testClass<AbstractFirLightTreeBytecodeListingTest> {
                model("codegen/bytecodeListing")
            }

            testClass<AbstractFirLightTreeAsmLikeInstructionListingTest> {
                model("codegen/asmLike")
            }

            testClass<AbstractWriteSignatureTest> {
                model("writeSignature")
            }

            testClass<AbstractWriteFlagsTest> {
                model("writeFlags")
            }
        }

        testGroup(testRoot, testDataRoot = "compiler/testData") {
            testClass<AbstractFirKmpTreeJvmIrTextTest> {
                model(
                    "ir/irText",
                    excludeDirs = listOf("declarations/multiplatform/k1")
                )
            }

            testClass<AbstractFirLightTreeJvmIrTextTest> {
                model(
                    "ir/irText",
                    excludeDirs = listOf("declarations/multiplatform/k1")
                )
            }

            testClass<AbstractFirKmpTreeJvmIrSourceRangesTest> {
                model("ir/sourceRanges")
            }

            testClass<AbstractFirLightTreeJvmIrSourceRangesTest> {
                model("ir/sourceRanges")
            }

            testClass<AbstractFirLightTreeBytecodeTextTest> {
                model("codegen/bytecodeText")
            }
        }

        testGroup(testRoot, "compiler/tests-spec/testData") {

        }

        testGroup(testRoot, testDataRoot = "compiler/testData/codegen") {
            testClass<AbstractDirectivesValidatorTest> {
                model("box")
                model("boxJvm")
            }

            testClass<AbstractFirBlackBoxCodegenTestWithInlineScopes> {
                val excludedScriptDirs = listOf("script")
                model("box", excludeDirs = excludedScriptDirs)
                model("boxJvm", excludeDirs = excludedScriptDirs)
            }

            testClass<AbstractFirBlackBoxCodegenTestSpec> {
                model("boxSpec", excludeDirs = listOf("helpers", "templates"))
            }
        }

        testGroup(testRoot, testDataRoot = "compiler/testData") {
            testClass<AbstractCompileJavaAgainstKotlinTest> {
                model("compileJavaAgainstKotlin")
            }

            // ------------- Inline scopes tests duplication -------------

            testClass<AbstractFirBytecodeTextTestWithInlineScopes> {
                model("codegen/bytecodeText")
            }

            testClass<AbstractFirSteppingTestWithInlineScopes> {
                model("debug/stepping")
            }

            testClass<AbstractFirLocalVariableTestWithInlineScopes> {
                // We exclude the 'inlineScopes/newFormatToOld' directory from tests that have inline scopes enabled
                // by default, since we only want to test the scenario where code with inline scopes is inlined by the
                // old inliner with $iv suffixes.
                val inlineScopesNewFormatToOld = listOf("inlineScopes/newFormatToOld")

                model("debug/localVariables", excludeDirs = inlineScopesNewFormatToOld)
            }

            testClass<AbstractFirBlackBoxInlineCodegenTestWithInlineScopes> {
                model("codegen/boxInline", excludeDirs = listOf("multiplatform/k2"))
            }

            this.testClass<AbstractFirBlackBoxCodegenTestWithInlineScopes>("FirBlackBoxModernJdkCodegenTestGeneratedWithInlineScopes") {
                model("codegen/boxModernJdk")
            }
        }
    }
}
