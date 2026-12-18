/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.phaser

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.lang.management.ManagementFactory

/**
 * Experiment-only instrumentation: accumulates wall time and allocated bytes per lowering phase.
 * Enabled with `-Dkotlin.ir.lowering.profile=true`; `-Dkotlin.ir.lowering.profile.traversal=true` additionally times
 * an empty visitor and an empty transformer over each file before and after the file phases.
 * Single-threaded use only.
 */
object LoweringProfiler {
    @JvmField
    val enabled: Boolean = System.getProperty("kotlin.ir.lowering.profile") == "true"

    @JvmField
    val measureTraversal: Boolean = System.getProperty("kotlin.ir.lowering.profile.traversal") == "true"

    class Entry(val name: String) {
        var nanos: Long = 0
        var bytes: Long = 0
        var count: Long = 0
    }

    class Snapshot(val entries: Map<String, Entry>, val counters: Map<String, Long>)

    private var entries = LinkedHashMap<String, Entry>()
    private var counters = LinkedHashMap<String, Long>()
    val snapshots: MutableList<Snapshot> = mutableListOf()

    private val threadBean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    fun allocatedBytes(): Long = threadBean.getThreadAllocatedBytes(Thread.currentThread().id)

    fun entry(name: String): Entry = entries.getOrPut(name) { Entry(name) }

    fun count(name: String, delta: Long) {
        if (!enabled) return
        counters[name] = (counters[name] ?: 0L) + delta
    }

    inline fun <T> measure(name: String, block: () -> T): T {
        if (!enabled) return block()
        val e = entry(name)
        val b0 = allocatedBytes()
        val t0 = System.nanoTime()
        try {
            return block()
        } finally {
            e.nanos += System.nanoTime() - t0
            e.bytes += allocatedBytes() - b0
            e.count++
        }
    }

    fun finishIteration() {
        if (!enabled) return
        snapshots += Snapshot(entries, counters)
        entries = LinkedHashMap()
        counters = LinkedHashMap()
    }

    private class CountingVisitor : IrVisitorVoid() {
        var count = 0L
        override fun visitElement(element: IrElement) {
            count++
            element.acceptChildrenVoid(this)
        }
    }

    private class EmptyTransformer : IrElementTransformerVoid()

    fun measureEmptyTraversals(irFile: IrFile, stage: String) {
        if (!enabled || !measureTraversal) return
        val visitor = CountingVisitor()
        measure("<empty visitor $stage>") { irFile.acceptChildrenVoid(visitor) }
        count("elements $stage", visitor.count)
        measure("<empty transformer $stage>") { irFile.transformChildrenVoid(EmptyTransformer()) }
    }
}
