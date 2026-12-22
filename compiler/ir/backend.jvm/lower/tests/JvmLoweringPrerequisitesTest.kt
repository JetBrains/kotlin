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
        assertEquals(22, JvmLoweringTrigger.entries.size)
        assertEquals(filePhases.map { it.loweringClass.simpleName }, filePhases.map { it.name })
        val gated = filePhases.take(JvmLoweringTrigger.entries.size)
        assertEquals(gated.map { it.loweringClass }, JvmLoweringTrigger.entries.map { it.loweringClass })

        for (trigger in JvmLoweringTrigger.entries) {
            assertRun(listOf(trigger.loweringClass.simpleName)) { setOf(trigger) }
        }
    }

    @Test
    fun ungatedPhasesNeedNoCollection() {
        val disabled = PhaseSet.Enum(JvmLoweringTrigger.entries.map { it.loweringClass.simpleName }.toSet())
        assertRun(emptyList(), PhaseConfig(disabled)) { error("No enabled triggers") }
    }


    @Test
    fun firstMatchDiscardsLaterCandidates() {
        val search = TriggerSearch(setOf(CONST_EVALUATION, TYPE_ALIAS_ANNOTATION_METHODS), firstOnly = true)
        search.recordMatch(TYPE_ALIAS_ANNOTATION_METHODS)
        assertTrue(search.isPending(CONST_EVALUATION))
        search.recordMatch(CONST_EVALUATION)
        assertEquals(setOf(CONST_EVALUATION), search.matches)
        assertTrue(search.canStop)
    }

    @Test
    fun collectingAllMatchesKeepsLaterTriggersPending() {
        val requested = setOf(VARARG, JVM_LATEINIT, JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
        val search = TriggerSearch(requested, firstOnly = false)
        search.recordMatch(JVM_LATEINIT)
        assertFalse(search.isPending(JVM_LATEINIT))
        assertTrue(search.isPending(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES))
        search.recordMatch(VARARG)
        assertFalse(search.canStop)
        search.recordMatch(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
        assertEquals(requested, search.matches)
    }

    @Test
    fun fullAndEmptyTriggerSetsAreIndependent() {
        val all = JvmLoweringTrigger.entries.toSet()
        assertRun(filePhases.take(JvmLoweringTrigger.entries.size).map { it.name }) { all }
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
            "JvmOverloadsAnnotationLowering", "MarkEscapingPrivateInlineFunctions", "AnnotationLowering",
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
                    MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, ANNOTATION,
                ),
                setOf(
                    TYPE_ALIAS_ANNOTATION_METHODS, JVM_VERSION_OVERLOADS, JVM_OVERLOADS_ANNOTATION,
                    MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, ANNOTATION,
                ),
                setOf(JVM_OVERLOADS_ANNOTATION, MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, ANNOTATION),
                setOf(MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS, ANNOTATION),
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
        val unconditional = filePhases.drop(JvmLoweringTrigger.entries.size).filter(config::isEnabled)
        assertEquals(expected + unconditional.map { it.name }, executed)
    }
}
