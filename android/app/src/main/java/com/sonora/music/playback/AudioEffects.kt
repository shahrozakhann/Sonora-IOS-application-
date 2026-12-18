package com.sonora.music.playback

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Equalizer, bass boost, virtualizer and loudness gain attached to the player's audio session.
 * The number and frequencies of EQ bands come from the device's audio HAL (usually 5 bands).
 */
object AudioEffects {
    data class Band(val index: Int, val centerHz: Int)

    data class State(
        val enabled: Boolean = false,
        val bandLevels: List<Int> = emptyList(), // millibels
        val presetIndex: Int = -1,               // -1 = custom
        val bassBoost: Int = 0,                  // 0..1000
        val virtualizer: Int = 0,                // 0..1000
        val loudnessGainMb: Int = 0,             // 0..1500 millibels
    )

    data class Capabilities(
        val available: Boolean = false,
        val bands: List<Band> = emptyList(),
        val minLevel: Int = -1500,
        val maxLevel: Int = 1500,
        val presets: List<String> = emptyList(),
        val bassBoostSupported: Boolean = false,
        val virtualizerSupported: Boolean = false,
    )

    private const val TAG = "AudioEffects"
    private lateinit var prefs: SharedPreferences
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val _caps = MutableStateFlow(Capabilities())
    val capabilities: StateFlow<Capabilities> = _caps

    var audioSessionId: Int = 0
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("effects", Context.MODE_PRIVATE)
        _state.value = prefs.getString("state", null)?.let { s ->
            runCatching {
                val o = JSONObject(s)
                val bands = o.optJSONArray("bands") ?: JSONArray()
                State(
                    enabled = o.optBoolean("enabled"),
                    bandLevels = List(bands.length()) { bands.getInt(it) },
                    presetIndex = o.optInt("preset", -1),
                    bassBoost = o.optInt("bass"),
                    virtualizer = o.optInt("virt"),
                    loudnessGainMb = o.optInt("gain"),
                )
            }.getOrNull()
        } ?: State()
    }

    fun attach(sessionId: Int) {
        if (sessionId == audioSessionId && equalizer != null) return
        release()
        audioSessionId = sessionId
        equalizer = safely { Equalizer(0, sessionId) }
        bassBoost = safely { BassBoost(0, sessionId) }
        virtualizer = safely { Virtualizer(0, sessionId) }
        loudness = safely { LoudnessEnhancer(sessionId) }

        val eq = equalizer
        _caps.value = if (eq == null) Capabilities() else Capabilities(
            available = true,
            bands = (0 until eq.numberOfBands).map { Band(it, eq.getCenterFreq(it.toShort()) / 1000) },
            minLevel = eq.bandLevelRange[0].toInt(),
            maxLevel = eq.bandLevelRange[1].toInt(),
            presets = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) },
            bassBoostSupported = bassBoost?.strengthSupported == true,
            virtualizerSupported = virtualizer?.strengthSupported == true,
        )
        if (eq != null && _state.value.bandLevels.size != eq.numberOfBands.toInt()) {
            _state.update { it.copy(bandLevels = List(eq.numberOfBands.toInt()) { 0 }) }
        }
        apply()
    }

    fun release() {
        listOf(equalizer, bassBoost, virtualizer, loudness).forEach { runCatching { it?.release() } }
        equalizer = null; bassBoost = null; virtualizer = null; loudness = null
        audioSessionId = 0
    }

    fun setEnabled(v: Boolean) = edit { it.copy(enabled = v) }
    fun setBandLevel(band: Int, level: Int) = edit { s ->
        s.copy(bandLevels = s.bandLevels.toMutableList().also { if (band in it.indices) it[band] = level }, presetIndex = -1)
    }
    fun setBassBoost(v: Int) = edit { it.copy(bassBoost = v) }
    fun setVirtualizer(v: Int) = edit { it.copy(virtualizer = v) }
    fun setLoudnessGain(v: Int) = edit { it.copy(loudnessGainMb = v) }

    fun usePreset(index: Int) {
        val eq = equalizer ?: return
        safely { eq.usePreset(index.toShort()) } ?: return
        val levels = (0 until eq.numberOfBands).map { eq.getBandLevel(it.toShort()).toInt() }
        edit { it.copy(bandLevels = levels, presetIndex = index) }
    }

    fun reset() = edit { State(enabled = it.enabled, bandLevels = it.bandLevels.map { 0 }) }

    private fun edit(block: (State) -> State) {
        _state.update(block)
        apply()
        save()
    }

    private fun apply() {
        val s = _state.value
        equalizer?.let { eq ->
            safely {
                s.bandLevels.forEachIndexed { i, lvl -> if (i < eq.numberOfBands) eq.setBandLevel(i.toShort(), lvl.toShort()) }
                eq.enabled = s.enabled
            }
        }
        bassBoost?.let { b -> safely { b.setStrength(s.bassBoost.toShort()); b.enabled = s.enabled && s.bassBoost > 0 } }
        virtualizer?.let { v -> safely { v.setStrength(s.virtualizer.toShort()); v.enabled = s.enabled && s.virtualizer > 0 } }
        loudness?.let { l -> safely { l.setTargetGain(s.loudnessGainMb); l.enabled = s.enabled && s.loudnessGainMb > 0 } }
    }

    private fun save() {
        val s = _state.value
        prefs.edit().putString(
            "state",
            JSONObject()
                .put("enabled", s.enabled)
                .put("bands", JSONArray(s.bandLevels))
                .put("preset", s.presetIndex)
                .put("bass", s.bassBoost)
                .put("virt", s.virtualizer)
                .put("gain", s.loudnessGainMb)
                .toString()
        ).apply()
    }

    private inline fun <T> safely(block: () -> T): T? = try {
        block()
    } catch (e: Throwable) {
        Log.w(TAG, "Audio effect unavailable", e); null
    }
}
