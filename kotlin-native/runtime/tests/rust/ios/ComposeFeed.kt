/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

private val ink = Color(0xff172c38)
private val muted = Color(0xff526673)
private val accent = Color(0xff086457)
private val paper = Color(0xfff9faf7)
private val rule = Color(0xffe6ece9)
private val rowHeight = 88.dp
private val heading = TextStyle(color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
private val headline = TextStyle(color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
private val secondary = TextStyle(color = muted, fontSize = 12.sp)
private val caption = TextStyle(color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
private val skies = listOf(Color(0xff95d4cb), Color(0xffaccdec), Color(0xfff3c7b1), Color(0xffd0c3e6))

// All entry points and Compose drawing run on the main thread.
class FeedScreen(private val feed: Feed) {
    private val list = LazyListState()
    private var requested by mutableIntStateOf(-1)
    private var drawn = -1
    private var rowPixels = 0
    private var rowCompositions = 0
    private var maxRowCompositions = 0

    fun controller(): UIViewController = ComposeUIViewController {
        rowPixels = with(LocalDensity.current) { rowHeight.roundToPx() }
        val ticket = requested
        if (ticket >= 0) {
            val scene = ticket / 10_000
            val count = feed.visibleCount()
            Column(
                Modifier.fillMaxSize().background(paper).safeDrawingPadding().drawWithContent {
                    drawContent()
                    // Record completion of the draw pass for this composition. This
                    // is deliberately plain state so it cannot schedule another frame.
                    drawn = ticket
                }
            ) {
                Header(scene, count, feed.searchQuery())
                LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                    items(count) { index ->
                        // A scroll can measure the previous item provider before
                        // the parent recomposes. Always supply a full-height row.
                        // A zero-height item can make LazyColumn visit the entire
                        // dataset. Feed getters wrap indices during a filter change.
                        if (requested >= 0) {
                            rowCompositions++
                            Card(index, feed.title(index), feed.subtitle(index), feed.badge(index))
                        }
                    }
                }
            }
        }
    }

    // Use absolute positions so coalesced recompositions still reach the
    // same input landmark. Scroll one row every six ticks while browsing,
    // start each search at the top and slow down during background sync.
    fun render(scene: Int, frame: Int) {
        maxRowCompositions = maxOf(maxRowCompositions, rowCompositions)
        rowCompositions = 0
        requested = scene * 10_000 + frame
        val ticks = if (scene == 0) 6 else 12
        val position = if (scene == 1) 0 else frame
        list.requestScrollToItem(position / ticks, rowPixels * (position % ticks) / ticks)
    }

    fun drawnFrame(): Int = drawn
    fun peakRowCompositions(): Int = maxOf(maxRowCompositions, rowCompositions)
}

@Composable
private fun Header(scene: Int, count: Int, query: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("City guides", Modifier.weight(1f), style = heading)
            BasicText(if (scene == 2) "Syncing · $count" else "$count guides", style = caption)
        }
        BasicText(
            if (query.isEmpty()) "Search cities and authors" else query,
            Modifier.fillMaxWidth().padding(top = 12.dp).background(rule, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            style = TextStyle(color = if (query.isEmpty()) muted else ink, fontSize = 15.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun Card(index: Int, title: String, subtitle: String, badge: String) {
    Row(
        Modifier.fillMaxWidth().height(rowHeight).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Landscape(index)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(title, style = headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BasicText(subtitle, style = secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val saved = badge == "Saved"
        BasicText(
            badge,
            Modifier.background(if (saved) accent else rule, CircleShape).padding(horizontal = 9.dp, vertical = 5.dp),
            style = if (saved) caption.copy(color = Color.White) else caption,
            maxLines = 1,
        )
    }
}

@Composable
private fun Landscape(index: Int) {
    Canvas(Modifier.size(52.dp).clip(RoundedCornerShape(15.dp))) {
        val width = size.width
        drawRect(skies[index % skies.size])
        drawCircle(Color(0xffffefb8), width * 0.14f, Offset(width * (0.25f + 0.08f * (index % 7)), width * 0.32f))
        val ridge = Path().apply {
            moveTo(0f, width * 0.7f)
            lineTo(width * 0.36f, width * 0.41f)
            lineTo(width * 0.64f, width * 0.7f)
            lineTo(width, width * 0.5f)
            lineTo(width, width)
            lineTo(0f, width)
            close()
        }
        drawPath(ridge, accent)
    }
}
