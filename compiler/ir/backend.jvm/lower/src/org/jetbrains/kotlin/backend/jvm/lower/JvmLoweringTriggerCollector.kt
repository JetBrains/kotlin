/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.triggerOrdinalToLoweringIndex
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

internal class JvmLoweringTriggerCollector(private val context: JvmBackendContext) {
    fun collect(irFile: IrFile, firstPhaseIndex: Int): Int? {
        val state = SearchState(firstPhaseIndex)
        irFile.acceptVoid(Visitor(context, state))
        return state.firstMatchIndex
    }

    private class SearchState(private val firstRequestedIndex: Int) {
        private val pending = BooleanArray(JvmLoweringTrigger.entries.size).apply {
            fill(true, firstRequestedIndex)
        }
        var firstMatchIndex: Int? = null
            private set

        var canStop = false
            private set

        fun isPending(trigger: JvmLoweringTrigger): Boolean = pending[triggerOrdinalToLoweringIndex[trigger.ordinal]]

        fun recordMatch(trigger: JvmLoweringTrigger) {
            val index = triggerOrdinalToLoweringIndex[trigger.ordinal]
            pending.fill(false, index, firstMatchIndex ?: pending.size)
            firstMatchIndex = index
            canStop = index == firstRequestedIndex
        }
    }

    private class Visitor(
        private val context: JvmBackendContext,
        private val state: SearchState,
    ) : IrVisitorVoid() {
        private fun isPending(trigger: JvmLoweringTrigger): Boolean = state.isPending(trigger)

        private inline fun collect(trigger: JvmLoweringTrigger, matches: () -> Boolean = { true }) {
            if (isPending(trigger) && matches()) {
                state.recordMatch(trigger)
            }
        }

        override fun visitElement(element: IrElement) {
            if (!state.canStop) element.acceptChildrenVoid(this)
        }
    }
}
