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
 * While [trackingThread] is set, every element constructed on that thread adds its mask to [created],
 * is appended to [pending] if its mask intersects [bufferedKinds], and to [createdDeclarations] if it is a declaration.
 */
object IrElementKinds {
    private val registered = ArrayList<Class<*>>()

    @Volatile
    private var masks = newMasks()

    @JvmField
    @Volatile
    var trackingThread: Thread? = null

    @JvmField
    var created: Long = 0L

    @JvmField
    var bufferedKinds: Long = 0L

    @JvmField
    val pending: ArrayList<IrElement> = ArrayList()

    @JvmField
    val createdDeclarations: ArrayList<IrDeclaration> = ArrayList()

    private val declaration: Long = register(IrDeclaration::class.java)

    fun startTracking() {
        created = 0L
        createdCount = 0L
        pending.clear()
        createdDeclarations.clear()
        trackingThread = Thread.currentThread()
    }

    fun stopTracking() {
        trackingThread = null
        pending.clear()
        createdDeclarations.clear()
    }

    /** Experiment-only: whether `patchDeclarationParents` adds its wall time to [parentPatchingNanos]. Not thread-safe. */
    @JvmField
    val timeParentPatching: Boolean = System.getProperty("kotlin.ir.lowering.profile") == "true"

    @JvmField
    var parentPatchingNanos: Long = 0L

    /** Number of elements constructed on [trackingThread] while tracking was on. */
    @JvmField
    var createdCount: Long = 0L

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
        if (trackingThread != null && Thread.currentThread() === trackingThread) {
            if (masks.get(element.javaClass) and bufferedKinds != 0L) pending.add(element)
        }
    }

    internal fun recordCreation(element: IrElementBase) {
        if (Thread.currentThread() === trackingThread) {
            val mask = masks.get(element.javaClass)
            created = created or mask
            if (mask and bufferedKinds != 0L) pending.add(element)
            if (mask and declaration != 0L) createdDeclarations.add(element as IrDeclaration)
            createdCount++
        }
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
