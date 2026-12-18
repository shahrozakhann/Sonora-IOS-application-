package com.sonora.music.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A playlist you made in Sonora, stored on the device. */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track>,
    val updatedAt: Long,
) {
    val coverUrl: String? get() = tracks.firstOrNull()?.thumbnailUrl
    val totalSec: Long get() = tracks.sumOf { it.durationSec }
}

/** Your own playlists. Pure list operations live in [PlaylistOps] so they can be unit-tested. */
object Playlists {
    private lateinit var prefs: SharedPreferences
    private val _all = MutableStateFlow<List<Playlist>>(emptyList())
    /** Most recently changed first. */
    val all: StateFlow<List<Playlist>> = _all

    fun init(context: Context) {
        prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
        _all.value = runCatching { PlaylistOps.fromJson(JSONArray(prefs.getString("all", "[]"))) }.getOrDefault(emptyList())
    }

    fun get(id: String): Playlist? = _all.value.firstOrNull { it.id == id }

    /** Creates a playlist and returns its id. */
    fun create(name: String, tracks: List<Track> = emptyList()): String {
        val p = Playlist(UUID.randomUUID().toString(), PlaylistOps.cleanName(name), tracks.distinctBy { it.id }, System.currentTimeMillis())
        update { listOf(p) + it }
        return p.id
    }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = PlaylistOps.cleanName(name)) }
    fun delete(id: String) = update { list -> list.filterNot { it.id == id } }

    /** Returns false if the track was already in the playlist. */
    fun add(id: String, track: Track): Boolean {
        val p = get(id) ?: return false
        if (p.tracks.any { it.id == track.id }) return false
        edit(id) { PlaylistOps.add(it, track) }
        return true
    }

    fun removeAt(id: String, index: Int) = edit(id) { PlaylistOps.removeAt(it, index) }
    fun move(id: String, from: Int, to: Int) = edit(id) { PlaylistOps.move(it, from, to) }

    private fun edit(id: String, change: (Playlist) -> Playlist) = update { list ->
        val p = list.firstOrNull { it.id == id } ?: return@update list
        listOf(change(p).copy(updatedAt = System.currentTimeMillis())) + list.filterNot { it.id == id }
    }

    private fun update(change: (List<Playlist>) -> List<Playlist>) {
        _all.value = change(_all.value)
        prefs.edit().putString("all", PlaylistOps.toJson(_all.value).toString()).apply()
    }
}

/** Pure playlist logic (unit-tested on the JVM). */
object PlaylistOps {
    fun cleanName(name: String): String = name.trim().take(80).ifEmpty { "My playlist" }

    fun add(p: Playlist, track: Track): Playlist =
        if (p.tracks.any { it.id == track.id }) p else p.copy(tracks = p.tracks + track)

    fun removeAt(p: Playlist, index: Int): Playlist =
        if (index !in p.tracks.indices) p else p.copy(tracks = p.tracks.toMutableList().apply { removeAt(index) })

    fun move(p: Playlist, from: Int, to: Int): Playlist {
        if (from !in p.tracks.indices || to !in p.tracks.indices || from == to) return p
        val list = p.tracks.toMutableList()
        list.add(to, list.removeAt(from))
        return p.copy(tracks = list)
    }

    fun toJson(list: List<Playlist>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject()
                .put("id", p.id).put("name", p.name).put("updated", p.updatedAt)
                .put("tracks", JSONArray().apply { p.tracks.forEach { put(it.toJson()) } }))
        }
    }

    fun fromJson(a: JSONArray): List<Playlist> = (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val t = o.optJSONArray("tracks") ?: JSONArray()
        Playlist(
            id = o.getString("id"),
            name = o.optString("name", "My playlist"),
            tracks = (0 until t.length()).map { Track.fromJson(t.getJSONObject(it)) },
            updatedAt = o.optLong("updated"),
        )
    }
}
