/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.services

import org.jetbrains.kotlin.test.WrappedException
import org.jetbrains.kotlin.test.directives.TestPhaseDirectives
import org.jetbrains.kotlin.test.directives.TestPhaseDirectives.DISABLE_NEXT_PHASE_SUGGESTION
import org.jetbrains.kotlin.test.directives.TestPhaseDirectives.LATEST_PHASE_IN_PIPELINE
import org.jetbrains.kotlin.test.directives.TestPhaseDirectives.RUN_PIPELINE_TILL
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.model.*
import org.jetbrains.kotlin.test.services.impl.RegisteredDirectivesParser
import org.jetbrains.kotlin.test.utils.*
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

class PhasedPipelineChecker(
    testServices: TestServices,
    val defaultRunPipelineTill: TestPhase? = null,
) : TestFailureSuppressor(testServices) {
    override val order: Order
        get() = Order.P4

    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(TestPhaseDirectives)

    override fun suppressIfNeeded(failedAssertions: List<WrappedException>): List<WrappedException> {
        return checkPhases(failedAssertions)
    }

    override fun isExpectedFailure(failure: WrappedException): Boolean {
        latestPhaseDirectiveOr { return false }
        val targetedPhase = getTargetedPhase() ?: return false
        return failure in sortFailures(listOf(failure), targetedPhase).suppressibleFailures
    }

    /**
     * [suppressIfNeeded] is called only if there were some failures, but the phase directives must be checked
     * for passing tests as well (e.g., to suggest promoting the phase of a test which passes the whole pipeline).
     */
    override fun checkIfTestShouldBeUnmuted() {
        testServices.assertions.failAll(checkPhases(emptyList()).map { it.cause })
    }

    private fun checkPhases(failedAssertions: List<WrappedException>): List<WrappedException> {
        latestPhaseDirectiveOr { return failedAssertions + it }
        val targetedPhase = getTargetedPhase()
        if (targetedPhase == null) {
            return failedAssertions + reportMissingDirective(failedAssertions)
        }

        val (suppressibleFailures, nonSuppressibleFailures, hasFailuresInNonLeafModule, hasNonSuppressibleFailuresFromFacade) =
            sortFailures(failedAssertions, targetedPhase)
        demoteNewVariant(
            failedAssertions = failedAssertions,
            targetedPhase = targetedPhase,
            expectedFailures = suppressibleFailures,
        )

        return nonSuppressibleFailures + when {
            suppressibleFailures.isEmpty() && !hasNonSuppressibleFailuresFromFacade && !hasFailuresInNonLeafModule -> checkPhaseConsistency()
            else -> emptyList()
        }
    }

    /**
     * Demotes the phase of the variant which `updateTestData` creates in this run, e.g., `.disabled.kt`, to the phase the test stopped
     * at on compilation errors, if it is earlier than [targetedPhase]. Such a variant copies the phase of the test data it falls back to,
     * so nobody chose it, while an intended error in existing test data needs its phase set by hand. The test still fails: its rerun
     * reads the variant, so its outputs follow the variant, e.g., the file name in the FIR dump.
     *
     * @param expectedFailures the failures expected at [targetedPhase]
     */
    private fun demoteNewVariant(
        failedAssertions: List<WrappedException>,
        targetedPhase: TestPhase,
        expectedFailures: List<WrappedException>,
    ) {
        val managedTestData = testServices.managedTestData ?: return
        val stopPhase = failedAssertions.mapNotNull { it.stopPhase }.minOrNull()?.takeIf { it < targetedPhase } ?: return
        val newlyExpectedFailures = sortFailures(failedAssertions, stopPhase).suppressibleFailures - expectedFailures.toSet()
        // Not, e.g., a crash, which fails the test at any phase, a failed check of the compiler's output, e.g., by a verifier, or a check
        // of the test data after all modules, e.g., of an unused `IGNORE_FIR_DIAGNOSTICS`
        val stoppedOnCompilationErrors = newlyExpectedFailures.isNotEmpty() && newlyExpectedFailures.all {
            it is WrappedException.FromHandler && it.failedModule != null && it.handler.failsByDesign
        }
        if (!stoppedOnCompilationErrors) return

        managedTestData.updateNewWriteTargetFile { it.withRunPipelineTill(targetedPhase, stopPhase) }
    }

    /**
     * The phase of a failure which stops the pipeline, as in [sortFailures].
     */
    private val WrappedException.stopPhase: TestPhase?
        get() = when (this) {
            is WrappedException.FromFacade -> facade.toPhase()
            is WrappedException.FromHandler if failureDisablesNextSteps -> phase ?: handler.toPhase()
            else -> null
        }

    private fun getTargetedPhase(): TestPhase? {
        return testServices.moduleStructure.allDirectives[RUN_PIPELINE_TILL].lastOrNull() ?: defaultRunPipelineTill
    }

    /**
     * Infers a test phase from its output artifact kind.
     */
    private fun TestArtifactKind<*>.toPhase(): TestPhase? = when (this) {
        is FrontendKind -> TestPhase.FRONTEND
        is BackendKind -> TestPhase.FIR2IR
        ArtifactKinds.Jvm -> TestPhase.CODEGEN
        ArtifactKinds.KLib -> TestPhase.CODEGEN
        else -> error("Cannot infer phase by output artifact kind `${this.javaClass.simpleName}`.")
    }

    private fun AbstractTestFacade<*, *>.toPhase(): TestPhase? =
        if (outputKind is BackendKind)
            when (inputKind) {
                is FrontendKind ->
                    TestPhase.FIR2IR
                is BackendKind -> {
                    require(this is IrPreSerializationLoweringFacade)
                    TestPhase.LOWERINGS
                }
                is ArtifactKinds.KLib -> {
                    require(this is DeserializerFacade)
                    TestPhase.CODEGEN
                }
                else -> error(
                    "Unexpected facade of type ${this.javaClass.simpleName} taking input artifact of kind=$this, " +
                            "producing output artifact of kind=${outputKind.javaClass.simpleName}"
                )
            }
        else
            outputKind.toPhase()

    private fun AnalysisHandler<*>.toPhase(): TestPhase? {
        // TODO KT-78539: Different phases must be derived for handlers of different handler steps, all having artifactKind=IrBackend
        return artifactKind.toPhase()
    }

    private inline fun latestPhaseDirectiveOr(otherwise: (WrappedException) -> Nothing): TestPhase {
        val latestPhases = testServices.moduleStructure.allDirectives[LATEST_PHASE_IN_PIPELINE].distinct()
        val message = when (latestPhases.size) {
            1 -> return latestPhases[0]
            0 -> "LATEST_PHASE_IN_PIPELINE directive is not specified for the test"
            else -> "LATEST_PHASE_IN_PIPELINE directive defined multiple times: $latestPhases"
        }
        otherwise(WrappedException.FromAfterAnalysisChecker(IllegalStateException(message)))
    }

    private fun checkPhaseConsistency(): List<WrappedException> {
        val directives = testServices.moduleStructure.allDirectives
        if (DISABLE_NEXT_PHASE_SUGGESTION in directives) return emptyList()
        val expectedLastPhase = directives[LATEST_PHASE_IN_PIPELINE].first()
        val targetedPhase = getTargetedPhase()
        if (targetedPhase == expectedLastPhase) {
            return emptyList()
        }
        if (targetedPhase != null && targetedPhase > expectedLastPhase) {
            val message = "RUN_PIPELINE_TILL ($targetedPhase) cannot be greater than $LATEST_PHASE_IN_PIPELINE ($expectedLastPhase)"
            return listOf(WrappedException.FromAfterAnalysisChecker(IllegalStateException(message)))
        }

        return createDiffsForAllTestDataFiles("Phase $targetedPhase could be promoted to $expectedLastPhase") {
            val proposedDirectiveDeclaration = when (targetedPhase) {
                defaultRunPipelineTill -> ""
                else -> "// RUN_PIPELINE_TILL: $expectedLastPhase"
            }
            it.replace("// RUN_PIPELINE_TILL: $targetedPhase", proposedDirectiveDeclaration)
        }
    }

    private fun reportMissingDirective(failedAssertions: List<WrappedException>): List<WrappedException> {
        val expectedLastPhase = latestPhaseDirectiveOr { return failedAssertions + it }
        val proposedPhase = failedAssertions.mapNotNull {
            when (it) {
                is WrappedException.FromFacade -> it.facade.outputKind
                is WrappedException.FromHandler if it.failureDisablesNextSteps -> it.handler.artifactKind
                else -> null
            }?.toPhase()
        }.minOrNull() ?: expectedLastPhase

        return createDiffsForAllTestDataFiles("Please specify the test phase in `// RUN_PIPELINE_TILL` directive") { content ->
            // A variant of the test data may declare its own phase, e.g., `.ll.kt` after its `LL_FIR_DIVERGENCE` directive
            val declaresPhase = content.lineSequence().any { line ->
                RegisteredDirectivesParser.parseDirective(line)?.name == RUN_PIPELINE_TILL.name
            }
            if (declaresPhase) return@createDiffsForAllTestDataFiles content

            @Suppress("ConvertToStringTemplate")
            "// RUN_PIPELINE_TILL: $proposedPhase\n" + content
        }
    }

    private fun createDiffsForAllTestDataFiles(
        message: String,
        newContent: (String) -> String
    ): List<WrappedException> {
        val testDataFile = testServices.moduleStructure.originalTestDataFiles.first()
        // The phase of a managed test with a variant belongs to its configuration, so it goes only into its own variant, e.g.,
        // `.disabled.kt`, which `updateTestData` creates or deletes like the variant of the inline diagnostics
        val managedVariantTestData = testServices.managedTestData?.takeIf { it.variantChain.isNotEmpty() }
        if (managedVariantTestData != null && testDataFile.extension != "nkt") {
            return listOfNotNull(
                try {
                    managedVariantTestData.assertWriteTargetFileUnchangedBy(newContent)
                    null
                } catch (e: AssertionError) {
                    WrappedException.FromAfterAnalysisChecker(e)
                }
            )
        }
        val filesList = when {
            // `.disabled` test data may declare a phase different from the original test data, see `LANGUAGE_FEATURE_TOGGLED`
            testDataFile.extension == "nkt" || testDataFile.isLfDisabledTestData -> listOf(testDataFile)
            // The variants with their own phase get it from their tests
            else -> testServices.baseTestDataFile.withPhaseSharingTestDataVariants
        }
        return filesList.filter { it.exists() }.mapNotNull { file ->
            try {
                testServices.assertFileUnchangedBy(file, { message }, newContent)
                null
            } catch (e: AssertionError) {
                WrappedException.FromAfterAnalysisChecker(e)
            }
        }
    }

    private data class SortedFailures(
        val suppressibleFailures: List<WrappedException>,
        val nonSuppressibleFailures: List<WrappedException>,
        val hasFailuresInNonLeafModule: Boolean,
        val hasNonSuppressibleFailuresFromFacade: Boolean,
    )

    private fun sortFailures(failedAssertions: List<WrappedException>, targetedPhase: TestPhase): SortedFailures {
        val suppressibleFailures = mutableListOf<WrappedException>()
        val nonSuppressibleFailures = mutableListOf<WrappedException>()
        var hasFailuresInNonLeafModule = false
        var hasNonSuppressibleFailuresFromFacade = false

        fun processFailure(module: TestModule?, actualPhase: TestPhase?, exception: WrappedException): MutableList<WrappedException> {
            return when {
                module != null && !module.isLeafModule(testServices) -> {
                    hasFailuresInNonLeafModule = true
                    nonSuppressibleFailures
                }
                actualPhase == null -> nonSuppressibleFailures
                actualPhase == targetedPhase -> when {
                    exception is WrappedException.FromHandler && exception.failureDisablesNextSteps -> suppressibleFailures
                    exception is WrappedException.FromFacade -> {
                        hasNonSuppressibleFailuresFromFacade = true
                        nonSuppressibleFailures
                    }
                    else -> nonSuppressibleFailures
                }
                actualPhase > targetedPhase -> suppressibleFailures
                actualPhase < targetedPhase -> {
                    if (exception is WrappedException.FromFacade) {
                        hasNonSuppressibleFailuresFromFacade = true
                    }
                    nonSuppressibleFailures
                }
                else -> shouldNotBeCalled()
            }
        }


        for (exception in failedAssertions) {
            val targetStorage = when (exception) {
                is WrappedException.FromMetaInfoHandler -> nonSuppressibleFailures
                is WrappedException.FromTestPipeline -> nonSuppressibleFailures
                is WrappedException.FromFacade ->
                    processFailure(exception.failedModule, exception.facade.toPhase(), exception)
                is WrappedException.WrappedExceptionWithoutModule -> nonSuppressibleFailures
                is WrappedException.FromHandler ->
                    processFailure(exception.failedModule, exception.phase ?: exception.handler.toPhase(), exception)
                is WrappedException.FromGroupingFacade,
                is WrappedException.FromGroupingHandler ->
                    processFailure(module = null, TestPhase.CODEGEN, exception)
            }
            targetStorage += exception
        }
        return SortedFailures(
            suppressibleFailures = suppressibleFailures,
            nonSuppressibleFailures = nonSuppressibleFailures,
            hasFailuresInNonLeafModule,
            hasNonSuppressibleFailuresFromFacade
        )
    }
}

/**
 * This test data with its `RUN_PIPELINE_TILL` directives of [targetedPhase] set to [phase]. Only those in the spelling which
 * `FirTestDataConsistencyHandler` lets differ between a variant and the test data it falls back to change, and not the directives of
 * other phases, which other modules may declare.
 */
internal fun String.withRunPipelineTill(targetedPhase: TestPhase, phase: TestPhase): String {
    val targetedPhaseDirective = Regex("^// ${RUN_PIPELINE_TILL.name}:[ \t]*$targetedPhase[ \t]*$", RegexOption.MULTILINE)
    return replace(targetedPhaseDirective, "// ${RUN_PIPELINE_TILL.name}: $phase")
}
