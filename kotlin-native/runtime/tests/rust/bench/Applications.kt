/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    kotlin.ExperimentalStdlibApi::class,
    kotlin.native.runtime.NativeRuntimeApi::class,
    kotlin.native.concurrent.ObsoleteWorkersApi::class,
)

import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.native.runtime.GC
import kotlin.random.Random
import kotlin.time.TimeSource

private const val WARMUP = 32
private const val PAGES = 256

private interface Scenario {
    fun update(page: Int)
    fun checksum(): Long
    fun close() {}
}

// Each packet contains 32 tiles with a mix of payload sizes. The worker
// separates their lifetimes from the packed source before handoff.
private val sizes = intArrayOf(2, 4, 8, 8, 8, 8, 16, 32)
private const val TILES = 32

private fun unpack(packet: ByteArray): Array<ByteArray> {
    var offset = 0
    return Array(TILES) { index ->
        val start = offset
        offset += sizes[index % sizes.size] * 1024
        packet.copyOfRange(start, offset)
    }
}

private class Tiles(seed: Int) : Scenario {
    private val packets = Array(7) { Random(seed + it).nextBytes(sizes.sum() * 1024 * TILES / sizes.size) }
    private val cache = arrayOfNulls<Array<ByteArray>>(32)
    private val worker = Worker.start()
    private var hash = seed.toLong()

    private fun consume(tiles: Array<ByteArray>) {
        for (tile in tiles) {
            hash = hash * 31 + tile.size + tile[0] * 17 + tile[tile.size / 2] * 13 + tile.last()
        }
    }

    override fun update(page: Int) {
        val packet = packets[page % packets.size]
        val next = worker.execute(TransferMode.SAFE, { packet }) { unpack(it) }.result
        val slot = page % cache.size
        cache[slot]?.let { consume(it) }
        cache[slot] = next
    }

    override fun checksum(): Long {
        for (strip in cache) consume(checkNotNull(strip))
        return hash
    }

    override fun close() {
        worker.requestTermination().result
    }
}

private class Article(id: String, path: String, title: String) {
    val idBytes = id.encodeToByteArray()
    val pathBytes = path.encodeToByteArray()
    val titleBytes = title.encodeToByteArray()
}

// Replay paginated sync responses from memory. Each page contains 384
// distinct records and 128 duplicates. Every incoming key is decoded anew.
private class Catalog(seed: Int) : Scenario {
    private val saved = HashSet<String>()
    private val featured = HashSet<String>()
    private val articles: Array<Article>
    private var hash = seed.toLong()

    init {
        val random = Random(seed)
        val cities = listOf("Berlin", "Kyoto", "Lisbon", "Sydney", "Paris", "London", "San Francisco",
            "New York", "Toronto", "Chicago", "Montréal", "Zürich", "東京", "서울", "القاهرة", "台北 🌃")
        val topics = listOf("coffee shops", "river walks", "rail trips", "jazz clubs", "night markets")
        articles = Array(4096) { i ->
            val city = cities.random(random)
            val topic = topics.random(random)
            val id = "guide-${100_000 + i}"
            val title = "$city - $topic | Local recommendations #$i"
            val path = "/travel/guides/$city/${topic.replace(' ', '-')}/$id/cover.webp"
            if (random.nextInt(5) == 0) saved.add(path)
            if (random.nextInt(7) == 0) featured.add(title)
            Article(id, path, title)
        }
        articles.shuffle(random)
    }

    override fun update(page: Int) {
        val seen = HashSet<String>(512)
        var sum = hash
        repeat(512) { index ->
            val article = articles[(page * 384 + index % 384) % articles.size]
            val id = article.idBytes.decodeToString()
            if (seen.add(id)) {
                val path = article.pathBytes.decodeToString()
                val title = article.titleBytes.decodeToString()
                val flags = (if (path in saved) 1 else 0) + (if (title in featured) 2 else 0)
                sum = sum * 31 + id.hashCode() * 4L + flags
            }
        }
        check(seen.size == 384)
        hash = sum
    }

    override fun checksum() = hash
}

fun main(args: Array<String>) {
    val seed = args[0].toInt()
    val name = args[1]
    val app = when (name) {
        "tiles" -> Tiles(seed)
        "catalog" -> Catalog(seed)
        else -> error("Unknown scenario $name")
    }
    try {
        val times = LongArray(PAGES)
        repeat(WARMUP) { app.update(it) }
        val startEpoch = GC.lastGCInfo?.epoch ?: 0L
        for (page in times.indices) {
            // New viewport requests come in bursts. Include handoff time,
            // but keep the idle interval out of the measured page latency.
            if (app is Tiles && page % 8 == 0) Worker.current.park(8_000L)
            val start = TimeSource.Monotonic.markNow()
            app.update(page + WARMUP)
            times[page] = start.elapsedNow().inWholeNanoseconds
        }
        val epochs = (GC.lastGCInfo?.epoch ?: 0L) - startEpoch
        check(epochs > 0) { "No completed automatic GC in $name" }
        times.sort()
        fun percentile(p: Int) = times[(times.size * p - 1) / 100]
        println(
            "$name samples=$PAGES p50=${percentile(50)} p95=${percentile(95)} p99=${percentile(99)} " +
                    "max=${times.last()} epochs=$epochs checksum=${app.checksum()} active=${times.sum()}"
        )
    } finally {
        app.close()
    }
}
