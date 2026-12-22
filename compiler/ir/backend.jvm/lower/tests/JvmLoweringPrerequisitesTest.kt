/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower.test

import org.jetbrains.kotlin.backend.common.LoweringPrerequisitesTest
import org.jetbrains.kotlin.backend.common.phaser.LoweringPhase
import org.jetbrains.kotlin.backend.jvm.getJvmLoweringPhaseListsForTests
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTrigger
import org.jetbrains.kotlin.backend.jvm.runJvmFilePhases
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaseSet
import kotlin.test.Test
import kotlin.test.assertEquals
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
        assertEquals(1, JvmLoweringTrigger.entries.size)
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
    fun fullAndEmptyTriggerSetsAreIndependent() {
        val all = JvmLoweringTrigger.entries.toSet()
        assertRun(filePhases.take(JvmLoweringTrigger.entries.size).map { it.name }) { all }
        assertRun(emptyList()) { emptySet() }
    }

    @Test
    fun disabledFilePhasesNeedNoCollection() {
        val disabled = PhaseSet.Enum(filePhases.map { it.name }.toSet())
        assertRun(emptyList(), PhaseConfig(disabled)) { error("No enabled file phases") }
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
