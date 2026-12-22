/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower.test

import org.jetbrains.kotlin.backend.common.LoweringPrerequisitesTest
import org.jetbrains.kotlin.backend.common.phaser.LoweringPhase
import org.jetbrains.kotlin.backend.jvm.getJvmLoweringPhaseListsForTests
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTrigger
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTrigger.*
import org.jetbrains.kotlin.backend.jvm.runJvmFilePhases
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaseSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JvmLoweringPrerequisitesTest : LoweringPrerequisitesTest() {
    private val filePhases = getJvmLoweringPhaseListsForTests()[1].map { it as LoweringPhase<*, *, *> }
    private val ungated = listOf(
        "ConstEvaluationLowering",
        "MarkEscapingPrivateInlineFunctions",
        "JvmInventNamesForLocalClasses",
        "FunctionReferenceLowering",
        "JvmPropertiesLowering",
        "JvmSharedVariablesLowering",
        "JvmLocalDeclarationPopupLowering",
        "InterfaceSuperCallsLowering",
        "SyntheticAccessorLowering",
        "JvmOptimizationLowering",
    )

    @Test
    fun checkPrerequisites() {
        val allPhases = getJvmLoweringPhaseListsForTests().flatten()
        checkPrerequisites(allPhases)
    }

    @Test
    fun triggersFollowFilePhaseOrder() {
        assertEquals(88, filePhases.size)
        assertEquals(filePhases.map { it.loweringClass.simpleName }, filePhases.map { it.name })
        val gated = filePhases.filterNot { it.name in ungated }
        assertEquals(gated.map { it.loweringClass }, JvmLoweringTrigger.entries.map { it.loweringClass })

        for (trigger in JvmLoweringTrigger.entries) {
            val expected = filePhases.filter { it.name in ungated || it.loweringClass == trigger.loweringClass }
            assertRun(expected.map { it.name }) { setOf(trigger) }
        }
    }

    @Test
    fun fullAndEmptyTriggerSetsAreIndependent() {
        val all = JvmLoweringTrigger.entries.toSet()
        assertRun(filePhases.map { it.name }) { all }
        assertRun(ungated) { emptySet() }
    }

    @Test
    fun executedPhasesCanIntroduceAndRemoveTriggers() {
        val expected = listOf("ConstEvaluationLowering", "TypeAliasAnnotationMethodsLowering", "JvmVersionOverloadsLowering")
        assertRun(expected + ungated.drop(1)) { previous ->
            when (previous) {
                "ConstEvaluationLowering" -> setOf(TYPE_ALIAS_ANNOTATION_METHODS, PATCH_LAMBDA_OFFSETS)
                "TypeAliasAnnotationMethodsLowering" -> setOf(JVM_VERSION_OVERLOADS)
                else -> emptySet()
            }
        }
    }

    @Test
    fun disabledAndSkippedPhasesDoNotRefreshTriggers() {
        val disabled = PhaseSet.Enum(setOf("ConstEvaluationLowering", "TypeAliasAnnotationMethodsLowering"))
        assertRun(listOf("PatchLambdaOffsetsLowering") + ungated.drop(1), PhaseConfig(disabled)) {
            setOf(TYPE_ALIAS_ANNOTATION_METHODS, PATCH_LAMBDA_OFFSETS)
        }
    }

    @Test
    fun collectsOnlyForRemainingEnabledPhases() {
        val enabled = setOf(
            "ConstEvaluationLowering", "TypeAliasAnnotationMethodsLowering", "JvmVersionOverloadsLowering",
            "JvmOverloadsAnnotationLowering", "MarkEscapingPrivateInlineFunctions", "TypeSwitchLowering",
        )
        val disabled = PhaseSet.Enum(filePhases.map { it.name }.toSet() - enabled)
        val requests = mutableListOf<Set<JvmLoweringTrigger>>()
        runJvmFilePhases(PhaseConfig(disabled), collectTriggers = { remaining ->
            requests += remaining.toSet()
            remaining - TYPE_ALIAS_ANNOTATION_METHODS
        }) {}

        assertEquals(
            listOf(
                setOf(TYPE_ALIAS_ANNOTATION_METHODS, JVM_VERSION_OVERLOADS, JVM_OVERLOADS_ANNOTATION, TYPE_SWITCH),
                setOf(JVM_OVERLOADS_ANNOTATION, TYPE_SWITCH),
                setOf(TYPE_SWITCH),
            ),
            requests
        )
    }

    private fun assertRun(
        expected: List<String>,
        config: PhaseConfig = PhaseConfig(),
        triggersAfter: (String?) -> Set<JvmLoweringTrigger>,
    ) {
        val executed = mutableListOf<String>()
        val collectedAfter = mutableSetOf<String?>()
        runJvmFilePhases(config, collectTriggers = {
            val previous = executed.lastOrNull()
            assertTrue(collectedAfter.add(previous), "Repeated collection after $previous")
            triggersAfter(previous)
        }) { phase ->
            executed += phase.name
        }
        assertEquals(expected, executed)
    }
}
