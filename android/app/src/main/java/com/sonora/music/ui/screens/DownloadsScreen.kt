package com.sonora.music.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sonora.music.data.Track
import com.sonora.music.playback.DownloadInfo
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow

/** Library → Downloads: tracks saved for offline listening. */
@Composable
fun DownloadsTab(
    downloads: List<DownloadInfo>,
    bytesUsed: Long,
    currentId: String?,
    actions: TrackActions,
    onPlay: (List<Track>, Int) -> Unit,
    onShuffle: (List<Track>) -> Unit,
    onRemoveAll: () -> Unit,
) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val done = downloads.filter { it.state == DownloadInfo.State.DONE }.map { it.track }

    if (downloads.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Default.DownloadForOffline, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(12.dp))
            Text("No downloads yet", style = MaterialTheme.typography.titleLarge)
            Text(
                "Tap ⋮ → Download on any track (or the download button in the player) to listen without internet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${done.size} downloaded", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${Formatter.formatShortFileSize(context, bytesUsed)} on this phone · plays offline",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { confirm = true }) { Icon(Icons.Default.DeleteSweep, "Delete all downloads") }
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPlay(done, 0) }, enabled = done.isNotEmpty()) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play all")
                }
                OutlinedButton(onClick = { onShuffle(done) }, enabled = done.isNotEmpty()) {
                    Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle")
                }
            }
        }
        itemsIndexed(downloads, key = { _, d -> d.track.id }) { _, d ->
            TrackRow(
                d.track,
                onClick = {
                    val i = done.indexOfFirst { it.id == d.track.id }
                    if (i >= 0) onPlay(done, i) else onPlay(listOf(d.track), 0)
                },
                actions = actions,
                isCurrent = d.track.id == currentId,
            )
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete all downloads?") },
            text = { Text("Frees ${Formatter.formatShortFileSize(context, bytesUsed)}. The tracks stay in your playlists and favourites and will stream again.") },
            confirmButton = { TextButton(onClick = { confirm = false; onRemoveAll() }) { Text("Delete all") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
