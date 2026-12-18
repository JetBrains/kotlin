/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir

import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.lazy.IrLazyDeclarationBase

/**
 * Experiment-only registry of IR element classes ("kinds") that lowering skip conditions ask about.
 *
 * Every registered class gets one bit. The mask of an element is the union of the bits of all registered classes
 * it is an instance of, so a registered abstract class such as [org.jetbrains.kotlin.ir.declarations.IrFunction]
 * covers all its implementations, including lazy and hand-written ones.
 *
 * Lazy declarations have an empty mask: they describe declarations of other modules and never become part of a source file.
 *
 * While a thread has a [Tracker], every element constructed on that thread adds its mask to [Tracker.created],
 * is appended to [Tracker.pending] if its mask intersects [Tracker.bufferedKinds], and to [Tracker.createdDeclarations]
 * if it is a declaration.
 */
object IrElementKinds {
    class Tracker {
        @JvmField
        var created: Long = 0L

        /** Number of elements constructed while this tracker was active. */
        @JvmField
        var createdCount: Long = 0L

        @JvmField
        var bufferedKinds: Long = 0L

        @JvmField
        val pending: ArrayList<IrElement> = ArrayList()

        @JvmField
        val createdDeclarations: ArrayList<IrDeclaration> = ArrayList()

        /** If set, every constructed element is added to it. For the verification mode. */
        @JvmField
        var createdLog: ArrayList<IrElement>? = null

        /** While set, constructed elements are not recorded. For scans, which make lazy declarations load their parts. */
        @JvmField
        var suspended: Boolean = false

        // State of the file phase runner, kept here to be per thread.
        @JvmField
        var createdFeatures: Long = 0L

        @JvmField
        var carriedKinds: Long = 0L

        @JvmField
        var carriedFeatures: Long = 0L

        /** Per file: the kinds and the features found in it. */
        @JvmField
        val fileSummaries: HashMap<Any, LongArray> = HashMap()

        inline fun <T> suspended(block: () -> T): T {
            val previous = suspended
            suspended = true
            try {
                return block()
            } finally {
                suspended = previous
            }
        }
    }

    private val registered = ArrayList<Class<*>>()

    @Volatile
    private var masks = newMasks()

    private val trackers = ThreadLocal<Tracker?>()

    /** Number of threads that have a tracker. */
    private val activeTrackers = java.util.concurrent.atomic.AtomicInteger()

    @JvmField
    @Volatile
    var anyTrackerActive: Boolean = false

    private val declaration: Long = register(IrDeclaration::class.java)

    fun currentTracker(): Tracker? = if (anyTrackerActive) trackers.get() else null

    fun startTracking(): Tracker {
        check(trackers.get() == null) { "This thread already tracks created elements" }
        val tracker = Tracker()
        trackers.set(tracker)
        synchronized(activeTrackers) {
            activeTrackers.incrementAndGet()
            anyTrackerActive = true
        }
        return tracker
    }

    fun stopTracking() {
        trackers.remove()
        synchronized(activeTrackers) {
            if (activeTrackers.decrementAndGet() == 0) anyTrackerActive = false
        }
    }

    /** Experiment-only: whether `patchDeclarationParents` adds its wall time to [parentPatchingNanos]. Not thread-safe. */
    @JvmField
    val timeParentPatching: Boolean = System.getProperty("kotlin.ir.lowering.profile") == "true"

    @JvmField
    var parentPatchingNanos: Long = 0L

    @Synchronized
    fun register(kind: Class<out IrElement>): Long {
        var index = registered.indexOf(kind)
        if (index < 0) {
            check(registered.size < 64) { "Too many IR element kinds" }
            index = registered.size
            registered.add(kind)
            // Masks computed before this registration do not have the new bit.
            masks = newMasks()
        }
        return 1L shl index
    }

    fun maskOf(element: IrElement): Long = masks.get(element.javaClass)

    @Synchronized
    fun describe(mask: Long): String =
        registered.withIndex().filter { mask and (1L shl it.index) != 0L }.joinToString { it.value.simpleName }

    /**
     * To be called after a change of a property of the existing [element] that feature predicates read, such as the callee of a call.
     */
    fun recordChange(element: IrElement) {
        if (!anyTrackerActive) return
        val tracker = trackers.get() ?: return
        if (masks.get(element.javaClass) and tracker.bufferedKinds != 0L) tracker.pending.add(element)
    }

    internal fun recordCreation(element: IrElementBase) {
        val tracker = trackers.get() ?: return
        if (tracker.suspended) return
        tracker.createdLog?.add(element)
        val mask = masks.get(element.javaClass)
        tracker.created = tracker.created or mask
        if (mask and tracker.bufferedKinds != 0L) tracker.pending.add(element)
        if (mask and declaration != 0L) tracker.createdDeclarations.add(element as IrDeclaration)
        tracker.createdCount++
    }

    private fun newMasks(): ClassValue<Long> = object : ClassValue<Long>() {
        override fun computeValue(type: Class<*>): Long = computeMask(type)
    }

    @Synchronized
    private fun computeMask(type: Class<*>): Long {
        if (IrLazyDeclarationBase::class.java.isAssignableFrom(type)) return 0L
        var mask = 0L
        for (index in registered.indices) {
            if (registered[index].isAssignableFrom(type)) mask = mask or (1L shl index)
        }
        return mask
    }
}
