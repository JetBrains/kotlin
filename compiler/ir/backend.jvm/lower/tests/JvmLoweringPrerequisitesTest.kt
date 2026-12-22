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
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTriggerCollector.TriggerSearch
import org.jetbrains.kotlin.backend.jvm.runJvmFilePhases
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaseSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JvmLoweringPrerequisitesTest : LoweringPrerequisitesTest() {
    private val filePhases = getJvmLoweringPhaseListsForTests()[1].map { it as LoweringPhase<*, *, *> }

    @Test
    fun checkPrerequisites() {
        val allPhases = getJvmLoweringPhaseListsForTests().flatten()
        checkPrerequisites(allPhases)
    }

    @Test
    fun triggersFollowFilePhaseOrder() {
        assertEquals(88, filePhases.size)
        assertEquals(filePhases.map { it.loweringClass.simpleName }, filePhases.map { it.name })
        assertEquals(filePhases.map { it.loweringClass }, JvmLoweringTrigger.entries.map { it.loweringClass })

        for (trigger in JvmLoweringTrigger.entries) {
            assertRun(listOf(trigger.loweringClass.simpleName)) { setOf(trigger) }
        }
    }

    @Test
    fun firstMatchFollowsPhaseOrderAcrossDisabledPhases() {
        val requested = setOf(TYPE_SWITCH, JVM_PROPERTIES, VARARG, POLYMORPHIC_SIGNATURE, JVM_LATEINIT)
        val search = TriggerSearch(requested, firstOnly = true)
        search.recordMatch(JVM_PROPERTIES)
        assertEquals(setOf(JVM_PROPERTIES), search.matches)
        assertFalse(search.isPending(TYPE_SWITCH))
        assertFalse(search.isPending(CONST_EVALUATION))
        assertTrue(search.needsCalleeName)

        search.recordMatch(VARARG)
        assertEquals(setOf(VARARG), search.matches)
        assertFalse(search.isPending(JVM_LATEINIT))
        assertFalse(search.needsCalleeName)
        assertFalse(search.needsArguments)
        assertTrue(search.needsCallee)
        assertFalse(search.canStop)

        search.recordMatch(POLYMORPHIC_SIGNATURE)
        assertEquals(setOf(POLYMORPHIC_SIGNATURE), search.matches)
        assertFalse(search.needsCallee)
        assertTrue(search.canStop)
    }

    @Test
    fun collectingAllMatchesKeepsLaterTriggersPending() {
        val requested = setOf(VARARG, JVM_LATEINIT, TYPE_SWITCH)
        val search = TriggerSearch(requested, firstOnly = false)
        search.recordMatch(JVM_LATEINIT)
        assertFalse(search.isPending(JVM_LATEINIT))
        assertTrue(search.isPending(TYPE_SWITCH))
        search.recordMatch(VARARG)
        assertFalse(search.canStop)
        search.recordMatch(TYPE_SWITCH)
        assertEquals(requested, search.matches)
    }

    @Test
    fun fullAndEmptyTriggerSetsAreIndependent() {
        val all = JvmLoweringTrigger.entries.toSet()
        assertRun(filePhases.map { it.name }) { all }
        assertRun(emptyList()) { emptySet() }
    }

    @Test
    fun executedPhasesCanIntroduceAndRemoveTriggers() {
        val expected = listOf("ConstEvaluationLowering", "TypeAliasAnnotationMethodsLowering", "JvmVersionOverloadsLowering")
        assertRun(expected) { previous ->
            when (previous) {
                null -> setOf(CONST_EVALUATION)
                "ConstEvaluationLowering" -> setOf(TYPE_ALIAS_ANNOTATION_METHODS, PATCH_LAMBDA_OFFSETS)
                "TypeAliasAnnotationMethodsLowering" -> setOf(JVM_VERSION_OVERLOADS)
                else -> emptySet()
            }
        }
    }

    @Test
    fun disabledAndSkippedPhasesDoNotRefreshTriggers() {
        val disabled = PhaseSet.Enum(setOf("ConstEvaluationLowering", "TypeAliasAnnotationMethodsLowering"))
        assertRun(listOf("PatchLambdaOffsetsLowering"), PhaseConfig(disabled)) {
            setOf(TYPE_ALIAS_ANNOTATION_METHODS, PATCH_LAMBDA_OFFSETS)
        }
    }

    @Test
    fun disabledFilePhasesNeedNoCollection() {
        val disabled = PhaseSet.Enum(filePhases.map { it.name }.toSet())
        assertRun(emptyList(), PhaseConfig(disabled)) { error("No enabled file phases") }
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
            remaining - setOf(TYPE_ALIAS_ANNOTATION_METHODS, MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS)
        }) {}

        assertEquals(
            listOf(
                setOf(
                    CONST_EVALUATION, TYPE_ALIAS_ANNOTATION_METHODS, JVM_VERSION_OVERLOADS, JVM_OVERLOADS_ANNOTATION,
                    MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, TYPE_SWITCH,
                ),
                setOf(
                    TYPE_ALIAS_ANNOTATION_METHODS, JVM_VERSION_OVERLOADS, JVM_OVERLOADS_ANNOTATION,
                    MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, TYPE_SWITCH,
                ),
                setOf(JVM_OVERLOADS_ANNOTATION, MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, TYPE_SWITCH),
                setOf(MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, TYPE_SWITCH),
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
