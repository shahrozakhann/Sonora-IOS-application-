package com.sonora.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.mutableStateOf
import com.sonora.music.data.Playlist
import com.sonora.music.mood.Mood
import com.sonora.music.playback.DownloadInfo
import com.sonora.music.data.Track
import com.sonora.music.ui.YouTubeLibraryViewModel
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow

enum class LibrarySection(val label: String) {
    FAVORITES("Favourites"), PLAYLISTS("Playlists"), MOODS("Moods"), DOWNLOADS("Downloads"), HISTORY("History"), YOUTUBE("YouTube")
}

/** Everything the Playlists section needs. */
class PlaylistCallbacks(
    val playlists: List<Playlist>,
    val onCreate: (String) -> Unit,
    val onRename: (String, String) -> Unit,
    val onDelete: (String) -> Unit,
    val onRemoveTrack: (String, Int) -> Unit,
    val onMoveTrack: (String, Int, Int) -> Unit,
    val onShare: (Playlist) -> Unit = {},
    val onImport: () -> Unit = {},
)

@Composable
fun LibraryScreen(
    favorites: List<Track>,
    history: List<Track>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onClearHistory: () -> Unit,
    youtube: YouTubeLibraryViewModel? = null,
    onSignIn: () -> Unit = {},
    playlists: PlaylistCallbacks? = null,
    downloads: List<DownloadInfo> = emptyList(),
    downloadBytes: Long = 0,
    onDownloadAll: (List<Track>) -> Unit = {},
    onRemoveAllDownloads: () -> Unit = {},
    initialSection: LibrarySection = LibrarySection.FAVORITES,
    initialPlaylistId: String? = null,
    moodUi: MoodUi? = null,
    /** All your songs (favourites, playlists, downloads, history) for mood mixes. */
    moodLibrary: List<Track> = emptyList(),
    initialMood: Mood? = null,
    initialMoodFilter: Mood? = null,
) {
    var section by rememberSaveable { mutableStateOf(initialSection) }
    Column(Modifier.fillMaxSize()) {
        Text("Library", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibrarySection.entries.forEach { s ->
                if (s == LibrarySection.YOUTUBE && youtube == null) return@forEach
                if (s == LibrarySection.MOODS && moodUi == null) return@forEach
                FilterChip(
                    selected = section == s, onClick = { section = s },
                    label = { Text(s.label) },
                    shape = RoundedCornerShape(50),
                )
            }
        }
        when (section) {
            LibrarySection.YOUTUBE -> if (youtube != null) YouTubeLibrary(youtube, currentId, actions, onPlay, onShuffle, onSignIn)
            LibrarySection.PLAYLISTS -> if (playlists != null) PlaylistsTab(
                playlists.playlists, currentId, actions, onPlay, onShuffle,
                onCreate = playlists.onCreate, onRename = playlists.onRename, onDelete = playlists.onDelete,
                onRemoveTrack = playlists.onRemoveTrack, onMoveTrack = playlists.onMoveTrack, onDownloadAll = onDownloadAll,
                onShare = playlists.onShare, onImport = playlists.onImport,
                initialOpenId = initialPlaylistId,
                moodUi = moodUi,
                initialMoodFilter = initialMoodFilter,
            )
            LibrarySection.MOODS -> if (moodUi != null) MoodsTab(moodUi, moodLibrary, currentId, actions, onPlay, onShuffle, initialMood)
            LibrarySection.DOWNLOADS -> DownloadsTab(downloads, downloadBytes, currentId, actions, onPlay, onShuffle, onRemoveAllDownloads)
            LibrarySection.FAVORITES, LibrarySection.HISTORY -> TrackListSection(
                list = if (section == LibrarySection.FAVORITES) favorites else history,
                emptyText = if (section == LibrarySection.FAVORITES) "Tap ♡ on the player or a track's menu to save favourites."
                else "Tracks you play show up here.",
                currentId = currentId, actions = actions, onPlay = onPlay, onShuffle = onShuffle,
                onClear = if (section == LibrarySection.HISTORY) onClearHistory else null,
            )
        }
    }
}

@Composable
private fun TrackListSection(
    list: List<Track>,
    emptyText: String,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onClear: (() -> Unit)?,
) {
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Column {
        Row(Modifier.padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { onPlay(list, 0) }) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play all") }
            OutlinedButton(onClick = { onShuffle(list) }) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle") }
            Spacer(Modifier.weight(1f))
            if (onClear != null) IconButton(onClick = onClear) { Icon(Icons.Default.DeleteSweep, "Clear history") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
                TrackRow(t, onClick = { onPlay(list, i) }, actions = actions, isCurrent = t.id == currentId)
            }
        }
    }
}
