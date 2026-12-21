package com.sonora.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.music.data.Playlist
import com.sonora.music.data.Track
import com.sonora.music.data.formatDuration
import com.sonora.music.mood.Mood
import com.sonora.music.ui.components.Artwork
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow

/** Library → Playlists: your playlists, or one opened playlist. */
@Composable
fun PlaylistsTab(
    playlists: List<Playlist>,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    onRemoveTrack: (String, Int) -> Unit,
    onMoveTrack: (String, Int, Int) -> Unit,
    onDownloadAll: (List<Track>) -> Unit,
    initialOpenId: String? = null,
    moodUi: MoodUi? = null,
    initialMoodFilter: Mood? = null,
    onShare: (Playlist) -> Unit = {},
    onImport: () -> Unit = {},
) {
    var openId by rememberSaveable { mutableStateOf(initialOpenId) }
    var creating by remember { mutableStateOf(false) }
    val open = playlists.firstOrNull { it.id == openId }

    if (open != null) {
        PlaylistDetail(
            open, currentId, actions,
            onBack = { openId = null },
            onPlay = onPlay, onShuffle = onShuffle,
            onRename = { onRename(open.id, it) },
            onDelete = { onDelete(open.id); openId = null },
            onRemoveTrack = { onRemoveTrack(open.id, it) },
            onMoveTrack = { from, to -> onMoveTrack(open.id, from, to) },
            onDownloadAll = { onDownloadAll(open.tracks) },
            onShare = { onShare(open) },
            moodUi = moodUi,
            initialMoodFilter = initialMoodFilter,
        )
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                NewPlaylistCard(onClick = { creating = true })
                ImportPlaylistCard(onClick = onImport)
            }
            if (playlists.isEmpty()) {
                item {
                    Text(
                        "Make a playlist here, or use \"Add to playlist\" in any track's ⋮ menu.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            items(playlists, key = { it.id }) { p ->
                PlaylistRow(p, onClick = { openId = p.id })
            }
        }
    }

    if (creating) {
        NameDialog(title = "New playlist", initial = "", confirm = "Create", onDismiss = { creating = false }) {
            onCreate(it); creating = false
        }
    }
}

@Composable
private fun NewPlaylistCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.onPrimary) }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("New playlist", style = MaterialTheme.typography.titleMedium)
                Text("Collect tracks in your own order", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Paste a playlist a friend shared (a message with Sonora/YouTube links). */
@Composable
private fun ImportPlaylistCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.ContentPaste, null, tint = MaterialTheme.colorScheme.primary) }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Import shared playlist", style = MaterialTheme.typography.titleMedium)
                Text("Copy the message a friend shared, then tap here", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Preview of a shared playlist: songs fill in as their details load; save it or just play it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportPlaylistSheet(
    name: String,
    tracks: List<Track?>,
    onSave: (String) -> Unit,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(name) }
    val loaded = tracks.count { it != null }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.navigationBarsPadding()) {
            Text("SHARED WITH YOU", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 20.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it.take(80) }, singleLine = true,
                label = { Text("Playlist name") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Text(
                if (loaded < tracks.size) "${tracks.size} songs · loading details $loaded/${tracks.size}" else "${tracks.size} songs",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onSave(title) }, enabled = title.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null); Spacer(Modifier.width(6.dp)); Text("Save playlist")
                }
                OutlinedButton(onClick = onPlay) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play")
                }
            }
            LazyColumn(Modifier.height(360.dp)) {
                itemsIndexed(tracks) { i, t ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(t?.thumbnailUrl, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t?.title ?: "Loading…", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (t == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            if (!t?.artist.isNullOrBlank()) {
                                Text(t!!.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PlaylistRow(p: Playlist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(p.coverUrl, 60.dp, corner = 12.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(playlistSummary(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun playlistSummary(p: Playlist): String =
    "${p.tracks.size} track${if (p.tracks.size == 1) "" else "s"}" + if (p.totalSec > 0) " · ${formatDuration(p.totalSec)}" else ""

@Composable
private fun PlaylistDetail(
    p: Playlist,
    currentId: String?,
    actions: TrackActions,
    onBack: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onRemoveTrack: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onDownloadAll: () -> Unit,
    onShare: () -> Unit = {},
    moodUi: MoodUi? = null,
    initialMoodFilter: Mood? = null,
) {
    var menu by remember { mutableStateOf(false) }
    // Mood filter (like Spotify's): show only the songs of one mood. Editing works on the full list.
    var moodFilter by rememberSaveable(p.id) { mutableStateOf(initialMoodFilter) }
    val visible = if (moodFilter == null || moodUi == null) p.tracks else moodUi.tracksFor(p.tracks, moodFilter!!)
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onShare, enabled = p.tracks.isNotEmpty()) { Icon(Icons.Default.Share, "Share playlist") }
                IconButton(onClick = { editing = !editing }) {
                    Icon(if (editing) Icons.Default.Check else Icons.Default.Edit, if (editing) "Done" else "Edit order")
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                        DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(p.coverUrl, 112.dp, corner = 18.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("PLAYLIST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(playlistSummary(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPlay(visible, 0) }, enabled = visible.isNotEmpty()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play")
                }
                OutlinedButton(onClick = { onShuffle(visible) }, enabled = visible.isNotEmpty()) {
                    Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
                }
                OutlinedButton(onClick = onDownloadAll, enabled = p.tracks.isNotEmpty()) {
                    Icon(Icons.Default.Download, "Download all")
                }
            }
            if (moodUi != null && p.tracks.isNotEmpty()) {
                MoodChips(moodUi.counts(p.tracks), p.tracks.size, moodFilter, onSelect = { moodFilter = it; editing = false })
                MoodBanner(moodUi, p.tracks)
            }
        }
        if (p.tracks.isEmpty()) {
            item {
                Text(
                    "Empty for now. Use \"Add to playlist\" in a track's ⋮ menu or in the player.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }
        itemsIndexed(visible, key = { i, t -> "$i-${t.id}" }) { vi, t ->
            val i = if (moodFilter == null) vi else p.tracks.indexOfFirst { it.id == t.id }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(
                        t, onClick = { onPlay(visible, vi) }, actions = actions, isCurrent = t.id == currentId,
                        onRemove = { onRemoveTrack(i) }, removeLabel = "Remove from playlist",
                    )
                }
                if (editing && moodFilter == null) {
                    IconButton(onClick = { onMoveTrack(i, i - 1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Move up") }
                    IconButton(onClick = { onMoveTrack(i, i + 1) }, enabled = i < p.tracks.size - 1) { Icon(Icons.Default.KeyboardArrowDown, "Move down") }
                    IconButton(onClick = { onRemoveTrack(i) }) { Icon(Icons.Default.Close, "Remove") }
                }
            }
        }
    }

    if (renaming) {
        NameDialog(title = "Rename playlist", initial = p.name, confirm = "Save", onDismiss = { renaming = false }) {
            onRename(it); renaming = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${p.name}\"?") },
            text = { Text("The playlist is removed. Downloads and favourites are kept.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(80) }, singleLine = true,
                placeholder = { Text("Playlist name") }, modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Bottom sheet: pick a playlist for [track], or make a new one with it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<Playlist>,
    onPick: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.navigationBarsPadding()) {
            Text("Add to playlist", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text(track.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clickable { creating = true }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MaterialTheme.colorScheme.onPrimary) }
                }
                Spacer(Modifier.width(14.dp))
                Text("New playlist", style = MaterialTheme.typography.titleMedium)
            }
            LazyColumn {
                items(playlists, key = { it.id }) { p ->
                    val already = p.tracks.any { it.id == track.id }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !already) { onPick(p.id) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(p.coverUrl, 48.dp, corner = 10.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(playlistSummary(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (already) Icon(Icons.Default.Check, "Already added", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (creating) {
        NameDialog(title = "New playlist", initial = "", confirm = "Create", onDismiss = { creating = false }) {
            onCreate(it); creating = false
        }
    }
}
