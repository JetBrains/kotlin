/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower.test

import org.jetbrains.kotlin.backend.common.LoweringPrerequisitesTest
import org.jetbrains.kotlin.backend.jvm.getJvmLoweringPhaseListsForTests
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTrigger
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTriggerCollector
import org.jetbrains.kotlin.backend.jvm.lower.TypeAliasAnnotationMethodsLowering
import kotlin.test.Test
import kotlin.test.assertEquals

class JvmLoweringPrerequisitesTest : LoweringPrerequisitesTest() {
    @Test
    fun checkPrerequisites() {
        val allPhases = getJvmLoweringPhaseListsForTests().flatten()
        checkPrerequisites(allPhases)
    }

    @Test
    fun triggersFollowFilePhaseOrder() {
        val filePhases = getJvmLoweringPhaseListsForTests()[1].map { it.name }
        val afterCollector = filePhases.dropWhile { it != JvmLoweringTriggerCollector::class.java.simpleName }.drop(1)
        assertEquals(TypeAliasAnnotationMethodsLowering::class.java.simpleName, afterCollector.firstOrNull())

        val targets = JvmLoweringTrigger.entries.map { it.loweringClass.simpleName }
        assertEquals(targets, afterCollector.filter { it in targets })
    }
}
