package com.sonora.music.mood

import android.content.Context
import android.content.SharedPreferences
import com.sonora.music.data.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/** Saved mood analysis per video id, plus moods you set by hand. Stored on the phone. */
object MoodStore {
    /** Bump when the analysis changes so old results are redone. */
    const val ANALYSIS_VERSION = 1

    data class Entry(val features: Features? = null, val override: Mood? = null, val failed: Boolean = false)

    private lateinit var prefs: SharedPreferences
    private val _entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    val entries: StateFlow<Map<String, Entry>> = _entries

    fun init(context: Context) {
        prefs = context.getSharedPreferences("moods", Context.MODE_PRIVATE)
        _entries.value = runCatching { fromJson(JSONObject(prefs.getString("entries", "{}") ?: "{}")) }.getOrDefault(emptyMap())
    }

    fun hasFeatures(id: String) = _entries.value[id]?.features != null

    /** Needs analysing: no features yet and not already failed. */
    fun needsAnalysis(id: String): Boolean = _entries.value[id].let { it == null || (it.features == null && !it.failed && it.override == null) }

    fun setFeatures(id: String, f: Features) = edit(id) { it.copy(features = f, failed = false) }
    fun markFailed(id: String) = edit(id) { it.copy(failed = true) }
    fun setOverride(id: String, mood: Mood?) = edit(id) { it.copy(override = mood) }

    /** The track's mood: your choice if you set one, otherwise analysis + title hints. */
    fun moodOf(track: Track, entries: Map<String, Entry> = _entries.value): MoodResult? {
        val e = entries[track.id]
        e?.override?.let { return MoodResult(it, null, emptyMap()) }
        return MoodClassifier.classify(e?.features, track.title, track.artist)
    }

    private fun edit(id: String, change: (Entry) -> Entry) {
        _entries.update { it + (id to change(it[id] ?: Entry())) }
        prefs.edit().putString("entries", toJson(_entries.value).toString()).apply()
    }

    fun toJson(map: Map<String, Entry>): JSONObject = JSONObject().apply {
        map.forEach { (id, e) ->
            val o = JSONObject().put("v", ANALYSIS_VERSION)
            e.features?.let { f ->
                o.put("bpm", f.bpm.toDouble()).put("en", f.energy.toDouble()).put("pu", f.pulse.toDouble())
                    .put("br", f.brightness.toDouble()).put("ba", f.bass.toDouble()).put("dy", f.dynamics.toDouble())
            }
            e.override?.let { o.put("mood", it.name) }
            if (e.failed) o.put("failed", true)
            put(id, o)
        }
    }

    fun fromJson(o: JSONObject): Map<String, Entry> = o.keys().asSequence().associateWith { id ->
        val e = o.getJSONObject(id)
        val current = e.optInt("v") == ANALYSIS_VERSION
        Entry(
            features = if (current && e.has("bpm")) Features(
                bpm = e.getDouble("bpm").toFloat(), energy = e.getDouble("en").toFloat(), pulse = e.getDouble("pu").toFloat(),
                brightness = e.getDouble("br").toFloat(), bass = e.getDouble("ba").toFloat(), dynamics = e.getDouble("dy").toFloat(),
            ) else null,
            override = e.optString("mood").takeIf { it.isNotEmpty() }?.let { runCatching { Mood.valueOf(it) }.getOrNull() },
            failed = current && e.optBoolean("failed"),
        )
    }
}
