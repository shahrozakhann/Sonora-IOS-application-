package com.sonora.music.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** Favourites and listening history, stored locally on the device. Nothing is sent to Google. */
object LibraryStore {
    private const val HISTORY_LIMIT = 200
    private lateinit var prefs: SharedPreferences

    private val _favorites = MutableStateFlow<List<Track>>(emptyList())
    val favorites: StateFlow<List<Track>> = _favorites
    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val history: StateFlow<List<Track>> = _history
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory

    fun init(context: Context) {
        prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        _favorites.value = load("favorites")
        _history.value = load("history")
        _searchHistory.value = prefs.getString("search_history", null)?.let { s ->
            val a = JSONArray(s); List(a.length()) { a.getString(it) }
        } ?: emptyList()
    }

    fun isFavorite(id: String) = _favorites.value.any { it.id == id }

    fun toggleFavorite(track: Track) {
        val list = _favorites.value
        _favorites.value = if (list.any { it.id == track.id }) list.filterNot { it.id == track.id }
        else listOf(track) + list
        save("favorites", _favorites.value)
    }

    fun addToHistory(track: Track) {
        _history.value = (listOf(track) + _history.value.filterNot { it.id == track.id }).take(HISTORY_LIMIT)
        save("history", _history.value)
    }

    fun clearHistory() { _history.value = emptyList(); save("history", emptyList()) }

    fun addSearch(query: String) {
        val q = query.trim().ifEmpty { return }
        _searchHistory.value = (listOf(q) + _searchHistory.value.filterNot { it.equals(q, true) }).take(30)
        prefs.edit().putString("search_history", JSONArray(_searchHistory.value).toString()).apply()
    }

    fun removeSearch(query: String) {
        _searchHistory.value = _searchHistory.value - query
        prefs.edit().putString("search_history", JSONArray(_searchHistory.value).toString()).apply()
    }

    private fun load(key: String): List<Track> = runCatching {
        val a = JSONArray(prefs.getString(key, "[]"))
        List(a.length()) { Track.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun save(key: String, list: List<Track>) {
        val a = JSONArray(); list.forEach { a.put(it.toJson()) }
        prefs.edit().putString(key, a.toString()).apply()
    }
}
