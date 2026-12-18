/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower.test

import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.phaser.LoweringPhase
import org.jetbrains.kotlin.backend.jvm.getJvmLoweringPhaseListsForTests
import org.jetbrains.kotlin.backend.jvm.lower.AssertionLowering
import org.jetbrains.kotlin.backend.jvm.lower.JvmAnnotationImplementationLowering
import org.jetbrains.kotlin.backend.jvm.lower.LoweringTrigger
import org.jetbrains.kotlin.backend.jvm.lower.gatingTriggersOf
import org.jetbrains.kotlin.backend.jvm.lower.productionRulesOf
import kotlin.test.Test
import kotlin.test.assertEquals

class JvmLoweringTriggersTest {
    private val allLoweringClasses: List<Class<*>> =
        getJvmLoweringPhaseListsForTests().flatten().mapNotNull { (it as? LoweringPhase<*, *, *>)?.loweringClass }

    @Test
    fun productionRulesAreRead() {
        assertEquals("[ASSERT_CALL] -> RETURNABLE_BLOCK", productionRulesOf(AssertionLowering::class.java).joinToString())
        assertEquals(
            "-> DEFAULT_PARAMETER, -> NESTED_CLASS, -> STRING_CONCATENATION, -> LOOP, -> VARARG, -> JVM_BUILTIN_CALL",
            productionRulesOf(JvmAnnotationImplementationLowering::class.java).joinToString(),
        )
        assertEquals("-> RETURNABLE_BLOCK, -> LOOP", productionRulesOf(ArrayConstructorLowering::class.java).joinToString())
    }

    @Test
    fun ungatedLoweringsProduceTriggersOnlyConditionally() {
        val unconditionalRules = allLoweringClasses.filter { gatingTriggersOf(it).isEmpty() }.flatMap { loweringClass ->
            productionRulesOf(loweringClass).filter { it.from.isEmpty() }.map { "${loweringClass.simpleName}: $it" }
        }
        assertEquals(emptyList(), unconditionalRules)
    }

    @Test
    fun allTriggersAreUsed() {
        val usedTriggers = allLoweringClasses.flatMapTo(mutableSetOf()) { loweringClass ->
            gatingTriggersOf(loweringClass) + productionRulesOf(loweringClass).flatMap { it.from }
        }
        assertEquals(emptyList(), LoweringTrigger.entries.filter { it !in usedTriggers })
    }
}
