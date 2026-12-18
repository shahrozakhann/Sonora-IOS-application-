package com.sonora.music.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.sonora.music.playback.AudioEffects

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    state: AudioEffects.State,
    caps: AudioEffects.Capabilities,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Equalizer & effects") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            actions = { Switch(checked = state.enabled, onCheckedChange = AudioEffects::setEnabled, modifier = Modifier.padding(end = 12.dp)) },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (!caps.available) {
                Text(
                    "This device's audio driver doesn't offer an equalizer to apps. Try the system equalizer below.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                if (caps.presets.isNotEmpty()) {
                    Text("Presets", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = state.presetIndex == -1, onClick = AudioEffects::reset, label = { Text("Flat / custom") })
                        caps.presets.forEachIndexed { i, name ->
                            FilterChip(selected = state.presetIndex == i, onClick = { AudioEffects.usePreset(i) }, label = { Text(name) })
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().height(260.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    caps.bands.forEach { band ->
                        val level = state.bandLevels.getOrElse(band.index) { 0 }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text("%+.1f".format(level / 100f), style = MaterialTheme.typography.labelSmall)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                VerticalSlider(
                                    value = level.toFloat(),
                                    range = caps.minLevel.toFloat()..caps.maxLevel.toFloat(),
                                    enabled = state.enabled,
                                    onChange = { AudioEffects.setBandLevel(band.index, it.toInt()) },
                                )
                            }
                            Text(formatHz(band.centerHz), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("dB per band · range ${caps.minLevel / 100}…+${caps.maxLevel / 100} dB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            EffectSlider("Bass boost", state.bassBoost, 0..1000, state.enabled && caps.bassBoostSupported, { "${it / 10}%" }, AudioEffects::setBassBoost)
            EffectSlider("Spatial / virtualizer", state.virtualizer, 0..1000, state.enabled && caps.virtualizerSupported, { "${it / 10}%" }, AudioEffects::setVirtualizer)
            EffectSlider(
                "Loudness gain (for quiet tracks)", state.loudnessGainMb, 0..1500, state.enabled,
                { "+%.1f dB".format(it / 100f) }, AudioEffects::setLoudnessGain,
            )

            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = {
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffects.audioSessionId)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                runCatching { context.startActivity(intent) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Open system / Dolby / Wavelet equalizer") }
            Text(
                "Tip: keep boosts modest. Cutting bands sounds cleaner than boosting, which can clip on loud masters.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun EffectSlider(title: String, value: Int, range: IntRange, enabled: Boolean, label: (Int) -> String, onChange: (Int) -> Unit) {
    Column(Modifier.padding(top = 16.dp)) {
        Row {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(label(value), style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(), enabled = enabled,
        )
    }
}

@Composable
private fun VerticalSlider(value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, onChange: (Float) -> Unit) {
    Slider(
        value = value, onValueChange = onChange, valueRange = range, enabled = enabled,
        modifier = Modifier
            .graphicsLayer { rotationZ = 270f; transformOrigin = TransformOrigin(0f, 0f) }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    Constraints(minWidth = constraints.minHeight, maxWidth = constraints.maxHeight, minHeight = constraints.minWidth, maxHeight = constraints.maxWidth)
                )
                layout(placeable.height, placeable.width) { placeable.place(-placeable.width, 0) }
            },
    )
}

private fun formatHz(hz: Int) = if (hz >= 1000) "%.1fk".format(hz / 1000f).replace(".0k", "k") else "$hz"
