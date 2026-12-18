/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
)

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.GC
import kotlin.random.Random

// Per-sample inputs depend only on the launch seed, case and sample number.
// The static corpus and the persistent worker are prepared outside timing.
class Algorithms(private val seed: Int) {
    private val documents = corpus(seed)
    private val worker = Worker.start()

    fun measure(kind: Int, ordinal: Int): Int {
        val input = seed * 31 + ordinal
        return when (kind) {
            0 -> sieve(input)
            1 -> sort(input)
            2 -> bfs(input)
            3 -> words(documents, input)
            4 -> matrix(input)
            5 -> transfer(worker, input)
            6 -> allocation(input)
            else -> error("Unknown algorithm $kind")
        }
    }

    fun epoch(): Long = GC.lastGCInfo?.epoch ?: 0L

    fun finish() {
        worker.requestTermination().result
    }
}

private fun sieve(seed: Int): Int {
    val limit = 2_500_000 + (seed and 0xffff)
    val composite = BooleanArray(limit + 1)
    var prime = 2
    while (prime * prime <= limit) {
        if (!composite[prime]) {
            var n = prime * prime
            while (n <= limit) {
                composite[n] = true
                n += prime
            }
        }
        prime++
    }
    var digest = 0
    for (n in 2..limit) if (!composite[n]) digest = 31 * digest + n
    return digest
}

private fun sort(seed: Int): Int {
    val random = Random(seed)
    val data = IntArray(180_000) { random.nextInt() }
    data.sort()
    var digest = 0
    for (value in data) digest = 31 * digest + value
    return digest
}

// Six outgoing edges per vertex. A ring edge guarantees connectivity so
// independent start vertices always entail the same number of edge visits.
private fun bfs(seed: Int): Int {
    val random = Random(seed)
    val count = 160_000
    val degree = 6
    val edges = IntArray(count * degree) { random.nextInt(count) }
    for (vertex in 0 until count) edges[vertex * degree] = (vertex + 1) % count
    val queue = IntArray(count)
    val distance = IntArray(count)
    var digest = 0
    repeat(4) {
        val start = random.nextInt(count)
        distance.fill(-1)
        distance[start] = 0
        queue[0] = start
        var head = 0
        var tail = 1
        while (head < tail) {
            val vertex = queue[head++]
            val next = distance[vertex] + 1
            val offset = vertex * degree
            for (i in offset until offset + degree) {
                val neighbor = edges[i]
                if (distance[neighbor] == -1) {
                    queue[tail++] = neighbor
                    distance[neighbor] = next
                }
            }
        }
        check(tail == count)
        for (d in distance) digest = 31 * digest + d
    }
    return digest
}

private fun corpus(seed: Int): Array<String> {
    val random = Random(seed)
    val dictionary = Array(4096) {
        buildString {
            repeat(random.nextInt(3, 16)) { append('a' + random.nextInt(26)) }
        }
    }
    return Array(8) {
        buildString {
            repeat(50_000) {
                // Three quarters of tokens come from the common vocabulary.
                val range = if (random.nextInt(4) == 0) dictionary.size else 256
                append(dictionary[random.nextInt(range)])
                append(' ')
            }
        }
    }
}

private fun words(documents: Array<String>, seed: Int): Int {
    val counts = HashMap<String, Int>()
    repeat(2) { part ->
        val text = documents[(seed + part) and 7]
        var start = 0
        while (start < text.length) {
            val end = text.indexOf(' ', start)
            val word = text.substring(start, end)
            counts[word] = (counts[word] ?: 0) + 1
            start = end + 1
        }
    }
    // Commutative so the checksum does not depend on map iteration order.
    var digest = 0
    for ((word, count) in counts) digest += word.hashCode() * count
    return digest
}

private fun matrix(seed: Int): Int {
    val random = Random(seed)
    val n = 240
    val a = DoubleArray(n * n) { random.nextInt(256).toDouble() }
    val b = DoubleArray(n * n) { random.nextInt(256).toDouble() }
    val c = DoubleArray(n * n)
    // Row-major i,k,j multiplication. The bounded integer inputs keep
    // products and sums exactly representable even with fused operations.
    for (i in 0 until n) {
        val row = i * n
        for (k in 0 until n) {
            val x = a[row + k]
            val offset = k * n
            for (j in 0 until n) c[row + j] += x * b[offset + j]
        }
    }
    var digest = 0
    for (value in c) digest = 31 * digest + value.toInt()
    return digest
}

private fun transfer(worker: Worker, seed: Int): Int {
    // One outstanding round trip. Send a new 256 KiB batch each time,
    // modify every cache line on the worker, then read the result here.
    var digest = seed
    repeat(96) { index ->
        val batch = worker.execute(TransferMode.SAFE, {
            Array(4) { part ->
                ByteArray(64 * 1024).also { it[0] = (seed + index + part).toByte() }
            }
        }) { buffers ->
            for (bytes in buffers) {
                val key = bytes[0].toInt()
                for (i in bytes.indices step 64) bytes[i] = (key + (i ushr 6)).toByte()
            }
            buffers
        }.result
        for (bytes in batch) {
            for (i in bytes.indices step 64) digest = 31 * digest + bytes[i]
        }
    }
    return digest
}

private class Node(val value: Int, val left: Node?, val right: Node?)

private fun tree(seed: Int, depth: Int): Node {
    if (depth == 0) return Node(seed, null, null)
    return Node(seed, tree(seed * 2, depth - 1), tree(seed * 2 + 1, depth - 1))
}

private fun digest(node: Node): Int {
    val left = node.left ?: return node.value
    return 31 * (31 * node.value + digest(left)) + digest(node.right!!)
}

private fun allocation(seed: Int): Int {
    // Retain three complete trees, traversing each once before eviction.
    // The collector runs under its normal policy throughout the suite.
    val roots = Array(3) { tree(seed + it, 13) }
    var result = 0
    repeat(21) { i ->
        val slot = i % roots.size
        result = 31 * result + digest(roots[slot])
        roots[slot] = tree(seed + i + roots.size, 13)
    }
    for (root in roots) result = 31 * result + digest(root)
    return result
}
