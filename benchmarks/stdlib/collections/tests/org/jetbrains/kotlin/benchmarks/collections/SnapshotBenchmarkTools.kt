/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.collections

import java.util.TreeSet

interface SnapshotBenchmarkTools {
    fun iterable(kind: String, size: Int) = when (kind) {
        "ArrayList" -> sizedArrayList(size)
        // Name rationale: it implements `List` but does not override `Collection.toArray`.
        "ListWorstCase" -> object : List<String> by sizedArrayList(size) {}
        "HashSet" -> HashSet(sizedArrayList(size))
        "LinkedHashSet" -> LinkedHashSet(sizedArrayList(size)) // warmups only
        "TreeSet" -> TreeSet(sizedArrayList(size)) // warmups only
        "singleton" -> listOf(size.toString())
        else -> throw IllegalStateException("Unknown source kind: $kind")
    }

    fun warmupIterables(sizes: List<Int>) = ArrayList<Iterable<String>>().apply {
        for (size in sizes) {
            for (kind in listOf("ArrayList", "ListWorstCase", "HashSet", "LinkedHashSet", "TreeSet", "singleton")) {
                add(iterable(kind, size))
            }
        }
    }

    private fun sizedArrayList(count: Int) = ArrayList<String>().apply {
        repeat(count) { index ->
            add(index.toString())
        }
    }
}
