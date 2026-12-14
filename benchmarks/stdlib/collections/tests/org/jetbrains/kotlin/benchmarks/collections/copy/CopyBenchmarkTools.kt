/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.collections.copy

import java.util.TreeSet

interface CopyBenchmarkTools {
    fun iterable(kind: String, size: Int): Iterable<String> = when (kind) {
        "ArrayList" -> sizedArrayList(size)
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase" -> object : List<String> by sizedArrayList(size) {}
        "HashSet" -> HashSet(sizedArrayList(size))
        "LinkedHashSet" -> LinkedHashSet(sizedArrayList(size)) // warmups only
        "TreeSet" -> TreeSet(sizedArrayList(size)) // warmups only
        "singleton" -> listOf(size.toString())
        else -> throw IllegalStateException("Unknown source kind: $kind")
    }

    fun warmupIterables(sizes: List<Int>): Array<Iterable<String>> = Array(sizes.size * warmupKinds.size) {
        iterable(warmupKinds[it % warmupKinds.size], sizes[it / warmupKinds.size])
    }

    private fun sizedArrayList(count: Int) = ArrayList<String>().apply {
        repeat(count) { index ->
            add(index.toString())
        }
    }

    companion {
        private val warmupKinds = listOf("ArrayList", "ListWorstCase", "HashSet", "LinkedHashSet", "TreeSet", "singleton")
    }
}
