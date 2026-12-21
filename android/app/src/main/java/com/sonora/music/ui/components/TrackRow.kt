package com.sonora.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AddToQueue
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.ui.graphics.Color
import com.sonora.music.playback.DownloadInfo
import com.sonora.music.mood.MoodResult
import com.sonora.music.ui.screens.icon
import com.sonora.music.ui.screens.tint
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sonora.music.data.Track
import com.sonora.music.data.formatDuration

@Composable
fun Artwork(url: String?, size: Dp, modifier: Modifier = Modifier, corner: Dp = 8.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
    }
}

class TrackActions(
    val onPlayNext: (Track) -> Unit,
    val onAddToQueue: (Track) -> Unit,
    val onToggleFavorite: (Track) -> Unit,
    val isFavorite: (Track) -> Boolean,
    val onPlayVideo: (Track) -> Unit = {},
    val onAddToPlaylist: (Track) -> Unit = {},
    val download: (Track) -> DownloadInfo? = { null },
    val onDownload: (Track) -> Unit = {},
    val onRemoveDownload: (Track) -> Unit = {},
    val mood: (Track) -> MoodResult? = { null },
    val onChangeMood: ((Track) -> Unit)? = null,
)

@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    actions: TrackActions,
    isCurrent: Boolean = false,
    /** Extra menu entry, e.g. "Remove from playlist". */
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Remove",
) {
    var menu by remember { mutableStateOf(false) }
    val download = actions.download(track)
    val neon = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(track.thumbnailUrl, 52.dp)
            if (isCurrent) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.GraphicEq, null, tint = neon) }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                track.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium,
                color = if (isCurrent) neon else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (download?.state) {
                    DownloadInfo.State.DONE -> Icon(Icons.Default.DownloadDone, "Downloaded", Modifier.size(14.dp).padding(end = 2.dp), tint = neon)
                    DownloadInfo.State.DOWNLOADING, DownloadInfo.State.QUEUED -> Text(
                        "${download.percent.toInt()}% · ", style = MaterialTheme.typography.bodySmall, color = neon,
                    )
                    else -> Unit
                }
                Text(
                    listOf(track.artist, if (track.durationSec > 0) formatDuration(track.durationSec) else "").filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Play next") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                    onClick = { menu = false; actions.onPlayNext(track) },
                )
                DropdownMenuItem(
                    text = { Text("Play video") },
                    leadingIcon = { Icon(Icons.Default.OndemandVideo, null) },
                    onClick = { menu = false; actions.onPlayVideo(track) },
                )
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    leadingIcon = { Icon(Icons.Default.AddToQueue, null) },
                    onClick = { menu = false; actions.onAddToQueue(track) },
                )
                DropdownMenuItem(
                    text = { Text("Add to playlist") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                    onClick = { menu = false; actions.onAddToPlaylist(track) },
                )
                when (download?.state) {
                    DownloadInfo.State.DONE, DownloadInfo.State.FAILED -> DropdownMenuItem(
                        text = { Text(if (download.state == DownloadInfo.State.DONE) "Remove download" else "Remove failed download") },
                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null) },
                        onClick = { menu = false; actions.onRemoveDownload(track) },
                    )
                    DownloadInfo.State.DOWNLOADING, DownloadInfo.State.QUEUED -> DropdownMenuItem(
                        text = { Text("Cancel download (${download.percent.toInt()}%)") },
                        leadingIcon = { Icon(Icons.Default.Close, null) },
                        onClick = { menu = false; actions.onRemoveDownload(track) },
                    )
                    null -> DropdownMenuItem(
                        text = { Text("Download") },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = { menu = false; actions.onDownload(track) },
                    )
                }
                if (actions.onChangeMood != null) {
                    val m = actions.mood(track)?.primary
                    DropdownMenuItem(
                        text = { Text(if (m == null) "Set mood" else "Mood: ${m.label} · change") },
                        leadingIcon = { Icon(m?.icon ?: Icons.Default.AutoAwesome, null, tint = m?.tint ?: MaterialTheme.colorScheme.onSurfaceVariant) },
                        onClick = { menu = false; actions.onChangeMood.invoke(track) },
                    )
                }
                val fav = actions.isFavorite(track)
                DropdownMenuItem(
                    text = { Text(if (fav) "Remove from favourites" else "Add to favourites") },
                    leadingIcon = { Icon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null) },
                    onClick = { menu = false; actions.onToggleFavorite(track) },
                )
                if (onRemove != null) {
                    DropdownMenuItem(
                        text = { Text(removeLabel) },
                        leadingIcon = { Icon(Icons.Default.RemoveCircleOutline, null) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 20.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}
