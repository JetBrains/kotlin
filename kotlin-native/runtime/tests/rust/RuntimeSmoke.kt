/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.concurrent.atomics.ExperimentalAtomicApi::class,
)

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.ref.WeakReference
import kotlin.native.runtime.GC
import kotlin.time.TimeSource
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.asStableRef

private interface Payload { val value: Int }
private class Node(override val value: Int, var next: Node? = null) : Payload

private fun chain(count: Int): Node {
    var head = Node(0)
    for (i in 1 until count) head = Node(i, head)
    return head
}

private fun verify(head: Node, count: Int) {
    var cursor: Node? = head
    for (i in count - 1 downTo 0) {
        val payload: Any = checkNotNull(cursor)
        check(payload is Payload && payload.value == i)
        cursor = cursor.next
    }
    check(cursor == null)
}

private fun cycle(): WeakReference<Node> {
    val root = Node(1)
    root.next = Node(2, root)
    return WeakReference(root)
}

private fun stableReferences() {
    val pointers = List(512) { StableRef.create(Node(it)).asCPointer() }
    val permanent = StableRef.create("constant")
    try {
        GC.collect()
        check(permanent.get() == "constant")
        for ((i, pointer) in pointers.withIndex()) check(pointer.asStableRef<Node>().get().value == i)
    } finally {
        permanent.dispose()
        for (pointer in pointers) pointer.asStableRef<Node>().dispose()
    }
    GC.collect()
}

private fun workerQueues() {
    val worker = Worker.start()
    val ready = AtomicBoolean(false)
    val order = IntArray(512)
    val visits = IntArray(order.size)
    var next = 0
    try {
        // Grow both queues while the consumer is busy. The queued closures
        // and their captures must remain rooted throughout collection.
        worker.executeAfter { while (!ready.load()) {} }
        for (i in order.indices) {
            worker.executeAfter { order[next++] = i }
            worker.executeAfter(1L + (i * 37) % 1000) { visits[i]++ }
        }
        GC.collect()
    } finally {
        ready.store(true)
        worker.requestTermination(processScheduledJobs = true).result
    }
    check(next == order.size && order.indices.all { order[it] == it && visits[it] == 1 })
}

private fun stress() {
    val weak = cycle()
    val roots = Array(80) { chain(256) }
    val live = WeakReference(roots[0])
    val ref = AtomicReference(roots[0])
    check(!ref.compareAndSet(roots[1], roots[2]))
    check(ref.compareAndExchange(roots[0], roots[1]) === roots[0])
    roots.copyInto(roots, 2, 1, 79)
    val workers = List(3) { Worker.start() }
    try {
        val futures = workers.map { worker ->
            worker.execute(TransferMode.SAFE, { roots }) { shared ->
                repeat(6) {
                    val local = chain(20_000)
                    GC.collect()
                    verify(local, 20_000)
                    verify(shared[it], 256)
                }
                shared[2]
            }
        }
        repeat(8) {
            val bytes = ByteArray(100_000 + it)
            bytes[bytes.lastIndex] = 123
            GC.collect()
            check(bytes[bytes.lastIndex] == 123.toByte() && bytes[0] == 0.toByte())
        }
        for (future in futures) check(future.result === ref.load())
    } finally {
        workers.forEach { it.requestTermination().result }
    }
    GC.collect()
    check(live.value === roots[0])
    check(weak.value == null)
    roots.forEach { verify(it, 256) }
}

private fun benchmark() {
    // All nodes escape to a live chain and must survive at least one full collection.
    repeat(10) { iteration ->
        GC.collect()
        val start = TimeSource.Monotonic.markNow()
        val head = chain(500_000)
        val built = start.elapsedNow()
        GC.collect()
        val collected = start.elapsedNow()
        verify(head, 500_000)
        if (iteration >= 3) {
            val collection = collected - built
            println("build_us=${built.inWholeMicroseconds} collect_us=${collection.inWholeMicroseconds} total_us=${collected.inWholeMicroseconds}")
        }
    }
}

fun main(args: Array<String>) {
    val mixed = "café Ж 🦊".repeat(16)
    check(mixed.encodeToByteArray().decodeToString() == mixed)
    check(mixed.substring(1).startsWith("afé"))
    check(mixed.indexOf("Ж") == 5)
    check(Node::class.simpleName == "Node")
    val boxed = List<Any>(300) { (it - 150).toByte() }
    check(boxed.withIndex().all { (i, v) -> v == (i - 150).toByte() })
    check(runCatching { ByteArray(-1) }.exceptionOrNull() is IllegalArgumentException)
    check(runCatching { mixed[-1] }.exceptionOrNull() is IndexOutOfBoundsException)
    stableReferences()
    workerQueues()
    stress()
    println("OK")
    if ("--benchmark" in args) benchmark()
}
