package com.sonora.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.music.data.Track
import com.sonora.music.mood.Mood
import com.sonora.music.ui.components.Artwork
import com.sonora.music.ui.components.SectionHeader
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow
import java.util.Calendar

@Composable
fun HomeScreen(
    history: List<Track>,
    favorites: List<Track>,
    quickPicks: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onRefreshPicks: () -> Unit,
    onGoSearch: () -> Unit,
    youtubeHistory: List<Track> = emptyList(),
    moodUi: MoodUi? = null,
    moodLibrary: List<Track> = emptyList(),
    onPlayMood: (Mood, List<Track>) -> Unit = { _, _ -> },
) {
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, top = 28.dp, end = 16.dp, bottom = 4.dp)) {
                // Small neon tag above a big grotesk headline.
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Text(
                        "NO ADS · BACKGROUND · OFFLINE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(greeting, style = MaterialTheme.typography.displaySmall)
                Text(
                    "What are we playing?",
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (history.isEmpty() && favorites.isEmpty() && youtubeHistory.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Nothing played yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Search for a song or share a YouTube link to Sonora to start listening.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onGoSearch) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(8.dp)); Text("Search") }
                }
            }
        }
        if (history.isNotEmpty()) {
            item { SectionHeader("Recently played") }
            item { CardRow(history.take(15)) { i -> onPlay(history.take(15), i) } }
        }
        if (moodUi != null && moodUi.counts(moodLibrary).values.any { it > 0 }) {
            item { SectionHeader("Your moods") }
            item { MoodRow(moodUi, moodLibrary, onPlayMood) }
        }
        if (youtubeHistory.isNotEmpty()) {
            item { SectionHeader("From your YouTube history") }
            item { CardRow(youtubeHistory.take(15)) { i -> onPlay(youtubeHistory, i) } }
        }
        if (quickPicks.isNotEmpty()) {
            item {
                SectionHeader("Quick picks") {
                    IconButton(onClick = onRefreshPicks) { Icon(Icons.Default.Refresh, "Refresh") }
                }
            }
            itemsIndexed(quickPicks, key = { _, t -> "qp" + t.id }) { i, t ->
                TrackRow(t, onClick = { onPlay(quickPicks, i) }, actions = actions, isCurrent = t.id == currentId)
            }
        }
        if (favorites.isNotEmpty()) {
            item { SectionHeader("Favourites") }
            item { CardRow(favorites.take(15)) { i -> onPlay(favorites, i) } }
        }
    }
}

@Composable
private fun CardRow(tracks: List<Track>, onClick: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            Column(Modifier.width(140.dp).clickable { onClick(i) }) {
                Artwork(t.thumbnailUrl, 140.dp, corner = 12.dp)
                Spacer(Modifier.height(6.dp))
                Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(t.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

