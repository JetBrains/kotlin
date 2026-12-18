/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(kotlin.native.concurrent.ObsoleteWorkersApi::class)

import kotlin.native.concurrent.Future
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker
import kotlin.random.Random

private val cities = listOf(
    "Seoul", "Berlin", "Kyoto", "London", "San Francisco", "Reykjavík", "Lisbon", "Copenhagen",
    "Vancouver", "Vienna", "Mumbai", "Barcelona", "São Paulo", "Tokyo", "Stockholm", "New York",
    "Paris", "Taipei", "Venice", "Bangkok", "Montréal", "Melbourne", "Zürich", "Prague",
)
private val topics = listOf(
    "coffee shops", "river walks", "rail trips", "cafés", "bookshops", "day hikes", "bakeries", "museums",
    "markets", "galleries", "gardens", "bike trails", "jazz clubs", "parks", "food tours", "viewpoints",
)
private val editions = listOf("Essential", "Local", "Weekend", "Seasonal", "Affordable", "Hidden", "Favorite", "Popular")
private val authors = listOf("Maya Chen", "Jules Martin", "Nadia Ali", "Daniel Kim", "Elena Cruz", "Jonas Berg")
private val searches = listOf("coffee", "Paris", "hikes", "market", "Tokyo")

private class Guide(val id: Int, val title: String, author: String, minutes: Int, val popularity: Int, val badge: String) {
    val subtitle = "$author · $minutes min read"
    val searchText = "$title $author".lowercase()
}

private const val PAGE_SIZE = 256
private const val PAGE_INTERVAL = 20

// Generate the wire data outside the measured frames. Each UTF-8 page carries
// full versions of changed articles, as in a paginated incremental sync.
private fun encodeRevisionBatch(guides: List<Guide>, random: Random): ByteArray = buildString {
    for (guide in guides) {
        append(guide.id).append('\t')
        append(guide.title).append('\t')
        append(authors.random(random)).append('\t')
        append(random.nextInt(3, 21)).append('\t')
        append(random.nextInt(10_000)).append('\n')
    }
}.encodeToByteArray()

private fun decodePage(bytes: ByteArray): List<Guide> =
    bytes.decodeToString().lineSequence().filter { it.isNotEmpty() }.map { line ->
        val fields = line.split('\t')
        Guide(fields[0].toInt(), fields[1], fields[2], fields[3].toInt(), fields[4].toInt(), "Updated")
    }.toList()

/**
 * Main-thread travel feed. All operations use logical frames so missed
 * display intervals cannot change the queries, edits or pages processed.
 * The UI owns scrolling. It can wrap row indices while results change.
 */
class Feed {
    private var guides = emptyList<Guide>()
    private var visible = emptyList<Guide>()
    private val saved = mutableSetOf<Int>()
    private var query = ""
    private var checksum = 0

    private var pages = emptyList<ByteArray>()
    private var worker: Worker? = null
    private var pending: Future<List<Guide>>? = null

    fun begin(seed: Int) {
        check(worker == null)
        val random = Random(seed)
        saved.clear()
        query = ""
        checksum = seed
        val initial = mutableListOf<Guide>()
        for (edition in editions) for (topic in topics) for (city in cities) {
            val id = initial.size
            val rating = random.nextInt(10_000)
            val label = when {
                rating > 9_000 -> "Popular"
                random.nextInt(5) == 0 -> "New"
                else -> ""
            }
            initial += Guide(id, "$edition $topic in $city", authors.random(random), random.nextInt(3, 21), rating, label)
            if (random.nextInt(12) == 0) saved.add(id)
        }
        guides = initial.shuffled(random)
        visible = guides
        pages = initial.shuffled(random).chunked(PAGE_SIZE) { encodeRevisionBatch(it, random) }
        worker = Worker.start()
    }

    private fun search(text: String) {
        if (text == query) return
        query = text
        val term = text.lowercase()
        visible = if (term.isEmpty()) guides else guides.filter { term in it.searchText }.sortedByDescending { it.popularity }
    }

    private fun mergePage() {
        val updates = pending?.result ?: return
        pending = null
        val byId = updates.associateBy { it.id }
        // Keep the reader's scroll position stable while replacing old rows.
        guides = guides.map { byId[it.id] ?: it }
        visible = guides
        for (guide in updates) checksum = checksum * 31 + guide.id * 17 + guide.popularity
    }

    fun tick(scene: Int, frame: Int): Int {
        when (scene) {
            0 -> {
                // Scroll one card per six ticks. Toggle a save on a visible card.
                if (frame % 24 == 12) {
                    val id = row(frame / 6 + 4).id
                    if (!saved.add(id)) saved.remove(id)
                    checksum = checksum * 31 + id
                }
            }
            1 -> {
                // Five queries, restarting every 800 ms at 60 Hz.
                val word = searches[frame / 48 % searches.size]
                search(word.take(frame % 48 / 7))
            }
            2 -> {
                search("")
                when (frame % PAGE_INTERVAL) {
                    0 -> {
                        check(pending == null)
                        val page = pages[frame / PAGE_INTERVAL % pages.size]
                        pending = checkNotNull(worker).execute(TransferMode.SAFE, { page }) { decodePage(it) }
                    }
                    // Commit at the same tick even if decoding is late. Any
                    // resulting wait is part of the measured frame time.
                    2 -> mergePage()
                }
            }
            else -> error("Unknown scene $scene")
        }
        checksum = checksum * 31 + visible.size + row(frame).id * 17 + saved.size
        return checksum
    }

    private fun row(index: Int): Guide = visible[index.mod(visible.size)]

    fun searchQuery(): String = query
    fun visibleCount(): Int = visible.size
    fun title(index: Int): String = row(index).title
    fun subtitle(index: Int): String = row(index).subtitle
    fun badge(index: Int): String = row(index).let { if (it.id in saved) "Saved" else it.badge }

    fun finish(): Int {
        val decoder = checkNotNull(worker)
        try {
            mergePage()
            return checksum
        } finally {
            decoder.requestTermination().result
            worker = null
        }
    }
}
