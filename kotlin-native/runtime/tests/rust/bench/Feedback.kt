/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.ExperimentalStdlibApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

import kotlin.native.runtime.GC
import kotlin.time.TimeSource

private const val ROWS = 3_072

private fun report(name: String, ns: LongArray, checksum: Int, epochs: Long = 0) {
    ns.sort()
    fun percentile(p: Int) = ns[(ns.size * p - 1) / 100]
    println(
        "$name samples=${ns.size} p50=${percentile(50)} p95=${percentile(95)} " +
                "p99=${percentile(99)} max=${ns.last()} epochs=$epochs checksum=$checksum"
    )
}

// Time just the ticks that actually change the filter. Every tick still
// runs, including clearing the search field between the five queries.
private fun search(seed: Int) {
    val feed = Feed()
    feed.begin(seed)
    try {
        val passes = 8
        val pairs = LongArray(5 * passes)
        val other = LongArray(240 * passes)
        var pairCount = 0
        var otherCount = 0
        var pairHash = 0
        var otherHash = 0
        for (pass in -2 until passes) {
            repeat(240) { frame ->
                val before = feed.searchQuery()
                val start = TimeSource.Monotonic.markNow()
                val result = feed.tick(1, frame)
                val elapsed = start.elapsedNow().inWholeNanoseconds
                val query = feed.searchQuery()
                if (pass >= 0 && query != before && query.isNotEmpty()) {
                    if (query.length == 2) {
                        pairs[pairCount++] = elapsed
                        pairHash = pairHash * 31 + result
                    } else {
                        other[otherCount++] = elapsed
                        otherHash = otherHash * 31 + result
                    }
                }
            }
        }
        check(pairCount == pairs.size && otherCount > 0)
        report("feed_pair", pairs, pairHash)
        report("feed_other", other.copyOf(otherCount), otherHash)
    } finally {
        feed.finish()
    }
}

// Use UTF-16 code units for the oracle, including surrogate pairs.
private fun referenceIndex(text: String, needle: String): Int {
    outer@ for (i in 0..text.length - needle.length) {
        for (j in needle.indices) if (text[i + j] != needle[j]) continue@outer
        return i
    }
    return -1
}

private fun scans(name: String, rows: Array<String>, vararg queries: String) {
    val expected = IntArray(queries.size) { i ->
        var hash = 0
        for (row in rows) {
            val position = referenceIndex(row, queries[i])
            check(row.indexOf(queries[i]) == position)
            hash = hash * 31 + position
        }
        hash
    }
    val samples = LongArray(10 * queries.size)
    var checksum = 0
    for (sample in -queries.size until samples.size) {
        val i = sample.mod(queries.size)
        val needle = queries[i]
        var hash = 0
        val start = TimeSource.Monotonic.markNow()
        for (row in rows) hash = hash * 31 + row.indexOf(needle)
        val ns = start.elapsedNow().inWholeNanoseconds
        check(hash == expected[i])
        if (sample >= 0) {
            samples[sample] = ns
            checksum = checksum * 31 + hash
        }
    }
    report(name, samples, checksum)
}

private fun stringSearch(seed: Int) {
    val titles = listOf("coffee in kyoto", "local hikes in paris", "tokyo markets", "barcelona riverside")
    val latin = Array(ROWS) { "guide $it · ${titles[(it xor seed) and 3]} · maya chen" }
    val wide = Array(ROWS) { "${"旅".repeat(it % 9 + 1)} ${latin[it]} · café 東京 🌇" }
    scans("latin_pair", latin, "co", "pa", "hi", "ma", "to")
    scans("wide_pair", wide, "co", "pa", "hi", "ma", "to", "東京", "🌇")
    scans("wide_varied", wide, "京", "旅旅旅", "riverside", "coffee", "🌇!", "café 東京 🌇", "missing")
    // Every offset is a plausible start but most candidates fail at the end.
    val repeated = Array(ROWS) { "旅" + "a".repeat(48 + it % 64) + if (it % 8 == 0) "b" else "c" }
    scans("dense", repeated, "ab", "aab", "aaaaab", "aaaaaaaaaaaaaab", "aaaaaaaaaaaaaaz")
}

private class Tile(val id: Int) {
    val payload = ByteArray(96 + (id and 255)).also {
        it[0] = id.toByte()
        it[it.lastIndex] = (id ushr 8).toByte()
    }
}

private fun bursts(seed: Int) {
    // Retain eight generations of a viewport cache. Validate each evicted
    // batch outside timing, after several opportunities for automatic GC.
    val cache = arrayOfNulls<Array<Tile>>(8)
    val samples = LongArray(256)
    var checksum = 0
    var initialEpoch = 0L
    for (batch in -32 until samples.size) {
        val slot = batch.mod(cache.size)
        val old = cache[slot]
        if (batch == 0) initialEpoch = GC.lastGCInfo?.epoch ?: 0L
        val start = TimeSource.Monotonic.markNow()
        cache[slot] = Array(2_048) { Tile(seed + batch * 2_048 + it) }
        val elapsed = start.elapsedNow().inWholeNanoseconds
        if (batch >= 0) samples[batch] = elapsed
        if (old != null) {
            old.forEachIndexed { index, tile ->
                val id = seed + (batch - cache.size) * 2_048 + index
                check(tile.id == id && tile.payload[0] == id.toByte() && tile.payload.last() == (id ushr 8).toByte())
                checksum = checksum * 31 + tile.id
            }
        }
    }
    val epochs = (GC.lastGCInfo?.epoch ?: 0L) - initialEpoch
    check(epochs > 0) { "No completed automatic GC during bursts" }
    report("burst", samples, checksum, epochs)
}

fun main(args: Array<String>) {
    val seed = args.single().toInt()
    search(seed)
    stringSearch(seed)
    bursts(seed)
}
