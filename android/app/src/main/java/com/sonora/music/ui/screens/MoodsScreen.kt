package com.sonora.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.music.data.Track
import com.sonora.music.mood.Mood
import com.sonora.music.mood.MoodAnalyzer
import com.sonora.music.mood.MoodResult
import com.sonora.music.ui.components.Artwork
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow
import kotlin.math.roundToInt

val Mood.tint: Color get() = Color(color)

val Mood.icon: ImageVector
    get() = when (this) {
        Mood.PEACEFUL -> Icons.Default.Spa
        Mood.ROMANTIC -> Icons.Default.Favorite
        Mood.SOUL -> Icons.Default.SelfImprovement
        Mood.SAD -> Icons.Default.WaterDrop
        Mood.DRIVE -> Icons.Default.DirectionsCar
        Mood.PARTY -> Icons.Default.Celebration
        Mood.FAST -> Icons.Default.Bolt
    }

/** Everything the mood UI needs, built once in MainActivity. */
class MoodUi(
    /** Mood per video id, for every song that has one (analysed, title hint or set by you). */
    val results: Map<String, MoodResult>,
    val progress: MoodAnalyzer.Progress?,
    /** Songs from [tracks] still waiting to be sorted. */
    val pending: (List<Track>) -> List<Track>,
    val onAnalyze: (List<Track>) -> Unit,
    val onSaveAsPlaylist: (String, List<Track>) -> Unit,
) {
    fun of(track: Track): MoodResult? = results[track.id]
    fun tracksFor(tracks: List<Track>, mood: Mood): List<Track> = tracks.filter { results[it.id]?.matches(mood) == true }
    fun counts(tracks: List<Track>): Map<Mood, Int> = Mood.entries.associateWith { m -> tracks.count { results[it.id]?.matches(m) == true } }
}

/** "All · Peaceful · Party · …" filter chips with counts. Moods with no songs are hidden. */
@Composable
fun MoodChips(counts: Map<Mood, Int>, total: Int, selected: Mood?, onSelect: (Mood?) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All $total") }, shape = RoundedCornerShape(50))
        Mood.entries.filter { (counts[it] ?: 0) > 0 }.forEach { m ->
            FilterChip(
                selected = selected == m,
                onClick = { onSelect(if (selected == m) null else m) },
                label = { Text("${m.label} ${counts[m]}") },
                leadingIcon = { Icon(m.icon, null, Modifier.size(16.dp), tint = if (selected == m) MaterialTheme.colorScheme.onSecondaryContainer else m.tint) },
                shape = RoundedCornerShape(50),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = m.tint, selectedLabelColor = Color.Black),
            )
        }
    }
}

/** Progress while sorting, or an offer to sort the songs that aren't sorted yet. */
@Composable
fun MoodBanner(ui: MoodUi, tracks: List<Track>, modifier: Modifier = Modifier, inset: Boolean = true) {
    val progress = ui.progress
    val pending = ui.pending(tracks)
    if (progress == null && pending.isEmpty()) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().padding(horizontal = if (inset) 16.dp else 0.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    if (progress != null) {
                        Text("Sorting by mood… ${progress.done}/${progress.total}", style = MaterialTheme.typography.titleSmall)
                        progress.current?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text("${pending.size} songs not sorted yet", style = MaterialTheme.typography.titleSmall)
                        val mb = (pending.size * MoodAnalyzer.EXCERPT_BYTES / 1_000_000.0).roundToInt()
                        Text(
                            "Sonora listens to ~1 minute of each (about $mb MB; free for downloaded songs)",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (progress == null) TextButton(onClick = { ui.onAnalyze(pending) }) { Text("Sort") }
            }
            if (progress != null) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { if (progress.total > 0) progress.done.toFloat() / progress.total else 0f },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                )
            }
        }
    }
}

/** Library → Moods: a tile per mood built from all your songs, or one mood's mix. */
@Composable
fun MoodsTab(
    ui: MoodUi,
    library: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    initialMood: Mood? = null,
) {
    var open by rememberSaveable { mutableStateOf(initialMood) }
    val counts = ui.counts(library)
    val mood = open
    if (mood != null) {
        MoodMix(mood, ui.tracksFor(library, mood), currentId, actions, onBack = { open = null }, onPlay, onShuffle, ui.onSaveAsPlaylist)
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(
                    "Your songs, sorted by how they feel. Sonora measures each song's tempo, energy and beat, and reads its title.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MoodBanner(ui, library, Modifier.padding(top = 4.dp), inset = false)
            }
        }
        if (library.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text("Play, like or download some songs first. Moods are built from your own library.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            }
        }
        items(Mood.entries.toList(), key = { it.name }) { m ->
            MoodTile(m, counts[m] ?: 0, covers = ui.tracksFor(library, m).take(3).mapNotNull { it.thumbnailUrl }, onClick = { open = m })
        }
    }
}

@Composable
fun MoodTile(mood: Mood, count: Int, covers: List<String>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(118.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(mood.tint.copy(alpha = 0.95f), mood.tint.copy(alpha = 0.35f), MaterialTheme.colorScheme.surfaceContainerHigh)))
            .clickable(enabled = count > 0, onClick = onClick)
            .padding(14.dp),
    ) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text(mood.label, style = MaterialTheme.typography.titleLarge, color = Color.Black)
            Text(if (count == 0) "No songs yet" else "$count song${if (count == 1) "" else "s"}",
                style = MaterialTheme.typography.labelMedium, color = Color.Black.copy(alpha = 0.7f))
        }
        Icon(mood.icon, null, Modifier.align(Alignment.BottomStart).size(26.dp), tint = Color.Black.copy(alpha = 0.75f))
        Row(Modifier.align(Alignment.BottomEnd), horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
            covers.forEach { Artwork(it, 34.dp, Modifier.clip(CircleShape), corner = 17.dp) }
        }
    }
}

@Composable
private fun MoodMix(
    mood: Mood,
    tracks: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onSaveAsPlaylist: (String, List<Track>) -> Unit,
) {
    var saved by rememberSaveable(mood) { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(mood.tint, mood.tint.copy(alpha = 0.72f))))
                    .padding(16.dp),
            ) {
                Column {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.Black) }
                    Text("MOOD MIX", style = MaterialTheme.typography.labelSmall, color = Color.Black.copy(alpha = 0.7f))
                    Text(mood.label, style = MaterialTheme.typography.displaySmall, color = Color.Black)
                    Text("${mood.blurb} · ${tracks.size} songs", style = MaterialTheme.typography.bodyMedium, color = Color.Black.copy(alpha = 0.75f))
                }
                Icon(mood.icon, null, Modifier.align(Alignment.TopEnd).size(64.dp), tint = Color.Black.copy(alpha = 0.25f))
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPlay(tracks, 0) }, enabled = tracks.isNotEmpty()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play")
                }
                OutlinedButton(onClick = { onShuffle(tracks) }, enabled = tracks.isNotEmpty()) {
                    Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
                }
                OutlinedButton(onClick = { onSaveAsPlaylist("${mood.label} mix", tracks); saved = true }, enabled = tracks.isNotEmpty() && !saved) {
                    Icon(if (saved) Icons.Default.Check else Icons.AutoMirrored.Filled.PlaylistAdd, if (saved) "Saved" else "Save as playlist")
                }
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            TrackRow(t, onClick = { onPlay(tracks, i) }, actions = actions, isCurrent = t.id == currentId)
        }
    }
}

/** Home: one small tile per mood that has songs; tapping plays that mood shuffled. */
@Composable
fun MoodRow(ui: MoodUi, library: List<Track>, onPlayMood: (Mood, List<Track>) -> Unit) {
    val moods = Mood.entries.map { it to ui.tracksFor(library, it) }.filter { it.second.isNotEmpty() }
    if (moods.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(moods, key = { it.first.name }) { (m, tracks) ->
            MoodTile(m, tracks.size, tracks.take(3).mapNotNull { it.thumbnailUrl }, onClick = { onPlayMood(m, tracks) }, Modifier.width(150.dp))
        }
    }
}

/** Pick or clear a song's mood by hand. */
@Composable
fun MoodPickerDialog(track: Track, current: MoodResult?, manual: Boolean, onPick: (Mood?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mood for “${track.title}”", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Mood.entries.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(m) }.padding(vertical = 10.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(m.icon, null, tint = m.tint)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.label, style = MaterialTheme.typography.titleMedium)
                            Text(m.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (current?.primary == m) Icon(Icons.Default.Check, "Current", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = {
            if (manual) TextButton(onClick = { onPick(null) }) { Text("Use automatic") }
        },
    )
}
