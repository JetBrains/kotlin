/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import java.util.EnumSet

internal class JvmLoweringTriggerCollector {
    /**
     * Collect matches for the current file state. In [firstOnly] mode, return only the earliest
     * requested match in file phase order, regardless of the order in which the IR is visited.
     */
    fun collect(irFile: IrFile, requested: Set<JvmLoweringTrigger>, firstOnly: Boolean = false): Set<JvmLoweringTrigger> {
        val search = TriggerSearch(requested, firstOnly)
        irFile.acceptVoid(Visitor(search))
        return search.matches
    }

    internal class TriggerSearch(requested: Set<JvmLoweringTrigger>, private val firstOnly: Boolean) {
        val matches: EnumSet<JvmLoweringTrigger> = EnumSet.noneOf(JvmLoweringTrigger::class.java)

        // This lookup is on the hot path for every IR node. Keep the flags local to this traversal.
        private val pending = BooleanArray(JvmLoweringTrigger.entries.size).apply {
            for (trigger in requested) this[trigger.ordinal] = true
        }
        private val firstRequested = if (firstOnly) pending.indexOf(true) else -1
        private var limit = pending.size

        val canStop: Boolean get() = limit == firstRequested

        fun isPending(trigger: JvmLoweringTrigger): Boolean = pending[trigger.ordinal]

        fun recordMatch(trigger: JvmLoweringTrigger) {
            if (firstOnly) {
                // Running this lowering would invalidate all later matches. Keep looking for earlier ones.
                pending.fill(false, trigger.ordinal, limit)
                limit = trigger.ordinal
                matches.clear()
            } else {
                pending[trigger.ordinal] = false
            }
            matches.add(trigger)
        }
    }

    private class Visitor(
        private val search: TriggerSearch,
    ) : IrVisitorVoid() {
        private fun isPending(trigger: JvmLoweringTrigger): Boolean = search.isPending(trigger)

        // A predicate runs only until the first match for a requested trigger.
        private inline fun collect(trigger: JvmLoweringTrigger, matches: () -> Boolean = { true }) {
            if (isPending(trigger) && matches()) {
                search.recordMatch(trigger)
            }
        }

        override fun visitElement(element: IrElement) {
            if (!search.canStop) element.acceptChildrenVoid(this)
        }
    }
}
