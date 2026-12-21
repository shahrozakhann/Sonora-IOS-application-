package com.sonora.music.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.data.AudioQuality
import com.sonora.music.data.CodecPreference
import com.sonora.music.data.Settings
import com.sonora.music.data.ThemeMode
import com.sonora.music.data.VideoQuality
import com.sonora.music.data.YouTubeAccount

@Composable
fun SettingsScreen(
    onOpenEqualizer: () -> Unit,
    account: YouTubeAccount.State = YouTubeAccount.State.SignedOut,
    onSignIn: () -> Unit = {},
    onSignOut: () -> Unit = {},
    downloadBytes: Long = 0,
    downloadCount: Int = 0,
    onRemoveAllDownloads: () -> Unit = {},
) {
    val context = LocalContext.current
    var confirmDeleteDownloads by remember { mutableStateOf(false) }
    val videoQuality by Settings.videoQuality.collectAsStateWithLifecycle()
    val autoMood by Settings.autoMood.collectAsStateWithLifecycle()
    val quality by Settings.quality.collectAsStateWithLifecycle()
    val codec by Settings.codec.collectAsStateWithLifecycle()
    val floatOut by Settings.floatOutput.collectAsStateWithLifecycle()
    val skipSilence by Settings.skipSilence.collectAsStateWithLifecycle()
    val sponsor by Settings.sponsorBlock.collectAsStateWithLifecycle()
    val autoplay by Settings.autoplayRelated.collectAsStateWithLifecycle()
    val theme by Settings.theme.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 24.dp, 16.dp, 8.dp))

        Group("Appearance")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            ThemeMode.entries.forEachIndexed { i, mode ->
                SegmentedButton(
                    selected = theme == mode,
                    onClick = { Settings.setTheme(mode) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                    icon = {},
                ) { Text(mode.label) }
            }
        }
        Text(
            "System follows your phone's dark theme setting.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp, 8.dp),
        )

        Group("Audio quality")
        AudioQuality.entries.forEach { q ->
            RadioRow(q.label, q.description, quality == q) { Settings.setQuality(q) }
        }
        Group("Preferred codec")
        CodecPreference.entries.forEach { c ->
            RadioRow(c.label, null, codec == c) { Settings.setCodec(c) }
        }

        Group("Hi-res pipeline")
        SwitchRow(
            "32-bit float output",
            "Decode to float PCM and hand it to Android without 16-bit truncation, for the most headroom with EQ. " +
                "Playback speed and skip-silence are bypassed in this mode. Applies the next time the app starts playback from closed.",
            floatOut, Settings::setFloatOutput,
        )
        SwitchRow("Skip silence", "Trim silent gaps between tracks (needs float output off).", skipSilence, Settings::setSkipSilence)
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpenEqualizer).padding(16.dp)) {
            Column {
                Text("Equalizer & effects", style = MaterialTheme.typography.bodyLarge)
                Text("Band EQ, presets, bass boost, spatializer, loudness gain", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Group("YouTube account")
        when (account) {
            YouTubeAccount.State.SignedOut -> Row(Modifier.fillMaxWidth().clickable(onClick = onSignIn).padding(16.dp)) {
                Column {
                    Text("Sign in with Google", style = MaterialTheme.typography.bodyLarge)
                    Text("Bring your YouTube watch history, liked videos and playlists into Sonora (Library → YouTube).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            is YouTubeAccount.State.SignedIn -> Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(account.profile?.name ?: "Signed in", style = MaterialTheme.typography.bodyLarge)
                    Text("Session stored encrypted on this phone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onSignOut) { Text("Sign out") }
            }
        }

        Group("Video")
        VideoQuality.entries.forEach { q ->
            RadioRow(q.label, null, videoQuality == q) { Settings.setVideoQuality(q) }
        }
        Text(
            "Used when you switch a track to Video or pick \"Play video\". In the background, video keeps playing as audio and stops downloading the picture.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Group("Moods")
        SwitchRow(
            "Sort new songs by mood automatically",
            "On Wi-Fi, Sonora listens to about a minute of each new song in your library to find its mood (downloaded songs need no data). You can also sort manually in Library → Moods.",
            autoMood, Settings::setAutoMood,
        )

        Group("Downloads")
        Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$downloadCount tracks saved for offline", style = MaterialTheme.typography.bodyLarge)
                Text("${Formatter.formatShortFileSize(context, downloadBytes)} used. Downloads stay in the app and play without internet.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { confirmDeleteDownloads = true }, enabled = downloadCount > 0) { Text("Delete all") }
        }
        if (confirmDeleteDownloads) {
            AlertDialog(
                onDismissRequest = { confirmDeleteDownloads = false },
                title = { Text("Delete all downloads?") },
                text = { Text("Frees ${Formatter.formatShortFileSize(context, downloadBytes)}. Tracks will stream again when played.") },
                confirmButton = { TextButton(onClick = { confirmDeleteDownloads = false; onRemoveAllDownloads() }) { Text("Delete all") } },
                dismissButton = { TextButton(onClick = { confirmDeleteDownloads = false }) { Text("Cancel") } },
            )
        }

        Group("Playback")
        SwitchRow("SponsorBlock", "Auto-skip sponsor reads, intros, outros and non-music sections in music videos (community data from sponsor.ajay.app).", sponsor, Settings::setSponsorBlock)
        SwitchRow("Autoplay related", "When the queue ends, keep going with similar tracks.", autoplay, Settings::setAutoplayRelated)

        HorizontalDivider(Modifier.padding(top = 16.dp))
        Text(
            "In audio mode Sonora downloads only the audio stream, so it uses far less data than the YouTube app. " +
                "There are no ads and no tracking. Favourites and history stay on this device.\n\n" +
                "About \"hi-res\": YouTube serves lossy audio, at most ~160 kbps Opus (48 kHz) for most videos and 256 kbps AAC for some Music tracks. " +
                "Sonora always picks the best stream YouTube offers and decodes it through a 32-bit float pipeline, but it can't add detail that isn't in the source.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun Group(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 20.dp, 16.dp, 4.dp))
}

@Composable
private fun RadioRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
