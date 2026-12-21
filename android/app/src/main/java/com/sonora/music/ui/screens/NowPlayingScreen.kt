package com.sonora.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonora.music.data.formatDuration
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.media3.common.Player
import com.sonora.music.extractor.ChosenStream
import com.sonora.music.extractor.ChosenVideo
import com.sonora.music.ui.components.VideoSurface
import com.sonora.music.playback.SponsorBlock
import com.sonora.music.ui.PlayerUiState
import com.sonora.music.ui.components.Artwork
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.components.TrackRow
import com.sonora.music.ui.theme.Ink
import com.sonora.music.ui.theme.Neon
import com.sonora.music.playback.DownloadInfo
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    stream: ChosenStream?,
    decoderFormat: String?,
    outputFormat: String?,
    segments: List<SponsorBlock.Segment>,
    isFavorite: Boolean,
    actions: TrackActions,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    download: DownloadInfo? = null,
    onDownload: () -> Unit = {},
    onAddToPlaylist: () -> Unit = {},
    onOpenEqualizer: () -> Unit,
    onSpeed: (Float) -> Unit,
    onQueueSelect: (Int) -> Unit,
    onQueueRemove: (Int) -> Unit,
    onQueueMove: (Int, Int) -> Unit,
    videoPlayer: Player? = null,
    video: ChosenVideo? = null,
    videoFullscreen: Boolean = false,
    onToggleVideo: (Boolean) -> Unit = {},
    onFullscreen: () -> Unit = {},
) {
    val track = state.current ?: run { onClose(); return }
    var showQueue by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val accent = MaterialTheme.colorScheme.primary

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(accent.copy(alpha = 0.16f), MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background))
        )
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Close") }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(
                            selected = !state.isVideo, onClick = { onToggleVideo(false) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(Icons.Default.MusicNote, null, Modifier.size(18.dp)) },
                        ) { Text("Audio") }
                        SegmentedButton(
                            selected = state.isVideo, onClick = { onToggleVideo(true) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(Icons.Default.OndemandVideo, null, Modifier.size(18.dp)) },
                        ) { Text("Video") }
                    }
                }
                IconButton(onClick = onOpenEqualizer) { Icon(Icons.Default.Equalizer, "Equalizer") }
            }
            Spacer(Modifier.weight(0.5f))
            if (state.isVideo) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                    // Only one PlayerView may own the surface; full screen takes it while open.
                    if (!videoFullscreen) {
                        VideoSurface(videoPlayer, Modifier.fillMaxSize())
                    }
                    IconButton(
                        onClick = onFullscreen,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    ) { Icon(Icons.Default.Fullscreen, "Full screen", tint = Color.White) }
                }
            } else {
                Artwork(track.thumbnailUrl, 320.dp, Modifier.fillMaxWidth().aspectRatio(1f), corner = 20.dp)
            }
            Spacer(Modifier.height(24.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Favourite", tint = if (isFavorite) accent else MaterialTheme.colorScheme.onSurface)
                }
            }

            AudioQualityBadge(stream, decoderFormat, outputFormat, video.takeIf { state.isVideo })

            // Seek bar with SponsorBlock segments drawn underneath.
            val duration = state.durationMs.coerceAtLeast(1)
            val position = if (dragging) dragValue else state.positionMs.toFloat() / duration
            Box(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                if (segments.isNotEmpty()) {
                    val segmentColor = accent
                    Canvas(Modifier.fillMaxWidth().height(4.dp).align(Alignment.Center).padding(horizontal = 10.dp)) {
                        segments.forEach { s ->
                            val x0 = (s.startSec * 1000 / duration).toFloat().coerceIn(0f, 1f) * size.width
                            val x1 = (s.endSec * 1000 / duration).toFloat().coerceIn(0f, 1f) * size.width
                            drawRoundRect(segmentColor.copy(alpha = 0.55f), Offset(x0, 0f), Size(x1 - x0, size.height), CornerRadius(2f))
                        }
                    }
                }
                Slider(
                    value = position.coerceIn(0f, 1f),
                    onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = { onSeek((dragValue * duration).toLong()); dragging = false },
                    colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)),
                )
            }
            Row(Modifier.fillMaxWidth()) {
                Text(formatDuration((position * duration / 1000).toLong()), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(state.durationMs / 1000), style = MaterialTheme.typography.labelMedium)
            }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onShuffle) {
                    Icon(Icons.Default.Shuffle, "Shuffle", tint = if (state.shuffle) accent else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onPrevious, Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(36.dp)) }
                FilledIconButton(
                    onClick = onPlayPause,
                    // Neon glow around the main button.
                    modifier = Modifier.size(76.dp).shadow(28.dp, CircleShape, ambientColor = Neon, spotColor = Neon),
                    // Solid neon with a black icon in both themes.
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Neon, contentColor = Ink),
                ) {
                    if (state.isBuffering && !state.isPlaying) CircularProgressIndicator(Modifier.size(32.dp), color = Ink)
                    else Icon(if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/pause", Modifier.size(40.dp))
                }
                IconButton(onClick = onNext, Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, "Next", Modifier.size(36.dp)) }
                IconButton(onClick = onRepeat) {
                    Icon(
                        if (state.repeatMode == 1) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat",
                        tint = if (state.repeatMode != 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { showSpeed = true }) { Icon(Icons.Default.Speed, null); Spacer(Modifier.size(6.dp)); Text("${state.speed}×") }
                IconButton(onClick = onAddToPlaylist) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") }
                IconButton(onClick = onDownload) {
                    when (download?.state) {
                        DownloadInfo.State.DONE -> Icon(Icons.Default.DownloadDone, "Downloaded", tint = accent)
                        DownloadInfo.State.DOWNLOADING, DownloadInfo.State.QUEUED -> CircularProgressIndicator(
                            progress = { (download.percent / 100f).coerceIn(0f, 1f) }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp,
                        )
                        else -> Icon(Icons.Default.Download, "Download")
                    }
                }
                TextButton(onClick = { showQueue = true }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null); Spacer(Modifier.size(6.dp)); Text("Up next (${(state.queue.size - state.currentIndex - 1).coerceAtLeast(0)})")
                }
            }
        }
    }
    }

    if (showSpeed) {
        ModalBottomSheet(onDismissRequest = { showSpeed = false }) {
            Column(Modifier.padding(24.dp)) {
                Text("Playback speed", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Speed changes are not applied while 32-bit float output is on (see Settings).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        AssistChip(onClick = { onSpeed(s); showSpeed = false }, label = { Text("${s}×", fontWeight = if (s == state.speed) FontWeight.Bold else null) })
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            val listState = rememberLazyListState()
            LaunchedEffect(Unit) { if (state.currentIndex > 0) listState.scrollToItem(state.currentIndex) }
            Text("Queue", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
            LazyColumn(state = listState) {
                itemsIndexed(state.queue, key = { i, t -> "$i-${t.id}" }) { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            TrackRow(t, onClick = { onQueueSelect(i) }, actions = actions, isCurrent = i == state.currentIndex)
                        }
                        if (i != state.currentIndex) {
                            IconButton(onClick = { onQueueMove(i, i - 1) }, enabled = i > 0) { Icon(Icons.Default.KeyboardArrowUp, "Move up") }
                            IconButton(onClick = { onQueueRemove(i) }) { Icon(Icons.Default.Close, "Remove") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioQualityBadge(stream: ChosenStream?, decoderFormat: String?, outputFormat: String?, video: ChosenVideo? = null) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(10.dp))
            Column {
                Text(
                    stream?.let { "${it.codec} · ${it.bitrateKbps} kbps · ${it.sampleRate / 1000.0} kHz · itag ${it.itag}" }
                        ?: "Resolving best audio stream…",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                )
                listOfNotNull(
                    video?.let { "Video: ${it.height}p${if (it.fps > 30) it.fps else ""} · ${it.codec} · ${it.bitrateKbps} kbps" },
                    decoderFormat?.let { "Decoded: $it" },
                    outputFormat?.let { "Output: $it" },
                ).forEach {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
