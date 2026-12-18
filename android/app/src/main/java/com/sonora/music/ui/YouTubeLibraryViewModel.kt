package com.sonora.music.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonora.music.data.Track
import com.sonora.music.data.YouTubeAccount
import com.sonora.music.extractor.YouTubeAuthApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A paged list loaded from the signed-in YouTube account. */
data class RemoteList(
    val tracks: List<Track> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val continuation: String? = null,
    val loaded: Boolean = false,
)

enum class YouTubeSection(val label: String) { HISTORY("Watch history"), LIKED("Liked"), PLAYLISTS("Playlists") }

class YouTubeLibraryViewModel : ViewModel() {
    val account: StateFlow<YouTubeAccount.State> = YouTubeAccount.state

    private val _history = MutableStateFlow(RemoteList())
    val history: StateFlow<RemoteList> = _history
    private val _liked = MutableStateFlow(RemoteList())
    val liked: StateFlow<RemoteList> = _liked

    data class PlaylistsState(
        val items: List<YouTubeAuthApi.Playlist> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val loaded: Boolean = false,
    )
    private val _playlists = MutableStateFlow(PlaylistsState())
    val playlists: StateFlow<PlaylistsState> = _playlists

    private val _openPlaylist = MutableStateFlow<Pair<YouTubeAuthApi.Playlist, RemoteList>?>(null)
    val openPlaylist: StateFlow<Pair<YouTubeAuthApi.Playlist, RemoteList>?> = _openPlaylist

    init {
        if (YouTubeAccount.isSignedIn) {
            load(YouTubeSection.HISTORY)
            if ((YouTubeAccount.state.value as? YouTubeAccount.State.SignedIn)?.profile == null) refreshProfile()
        }
    }

    fun onSignedIn() {
        _history.value = RemoteList(); _liked.value = RemoteList(); _playlists.value = PlaylistsState()
        refreshProfile()
        load(YouTubeSection.HISTORY)
    }

    fun signOut() {
        YouTubeAccount.signOut()
        _history.value = RemoteList(); _liked.value = RemoteList()
        _playlists.value = PlaylistsState(); _openPlaylist.value = null
    }

    private fun refreshProfile() = viewModelScope.launch {
        runCatching { YouTubeAuthApi.profile() }.getOrNull()?.let(YouTubeAccount::saveProfile)
    }

    /** Loads a section the first time it's shown (or again when [force] is set). */
    fun load(section: YouTubeSection, force: Boolean = false) {
        when (section) {
            YouTubeSection.HISTORY -> loadList(_history, force) { YouTubeAuthApi.history(it) }
            YouTubeSection.LIKED -> loadList(_liked, force) { YouTubeAuthApi.liked(it) }
            YouTubeSection.PLAYLISTS -> {
                if (_playlists.value.loading || (_playlists.value.loaded && !force)) return
                _playlists.update { it.copy(loading = true, error = null) }
                viewModelScope.launch {
                    runCatching { YouTubeAuthApi.playlists() }
                        .onSuccess { list -> _playlists.value = PlaylistsState(items = list, loaded = true) }
                        .onFailure { e -> _playlists.update { it.copy(loading = false, error = e.message, loaded = true) } }
                }
            }
        }
    }

    fun loadMore(section: YouTubeSection) {
        when (section) {
            YouTubeSection.HISTORY -> loadMoreList(_history) { YouTubeAuthApi.history(it) }
            YouTubeSection.LIKED -> loadMoreList(_liked) { YouTubeAuthApi.liked(it) }
            YouTubeSection.PLAYLISTS -> Unit
        }
    }

    fun open(playlist: YouTubeAuthApi.Playlist) {
        _openPlaylist.value = playlist to RemoteList(loading = true)
        viewModelScope.launch {
            val result = runCatching { YouTubeAuthApi.playlist(playlist.id) }
            if (_openPlaylist.value?.first?.id != playlist.id) return@launch
            _openPlaylist.value = playlist to result.fold(
                { RemoteList(tracks = it.tracks, continuation = it.continuation, loaded = true) },
                { RemoteList(error = it.message, loaded = true) },
            )
        }
    }

    fun loadMoreOpenPlaylist() {
        val (playlist, list) = _openPlaylist.value ?: return
        val token = list.continuation ?: return
        if (list.loadingMore) return
        _openPlaylist.value = playlist to list.copy(loadingMore = true)
        viewModelScope.launch {
            val page = runCatching { YouTubeAuthApi.playlist(playlist.id, token) }.getOrNull()
            val current = _openPlaylist.value?.takeIf { it.first.id == playlist.id }?.second ?: return@launch
            _openPlaylist.value = playlist to current.merge(page)
        }
    }

    fun closePlaylist() { _openPlaylist.value = null }

    private fun loadList(state: MutableStateFlow<RemoteList>, force: Boolean, fetch: suspend (String?) -> YouTubeAuthApi.Page) {
        if (state.value.loading || (state.value.loaded && !force)) return
        state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { fetch(null) }
                .onSuccess { p -> state.value = RemoteList(tracks = p.tracks, continuation = p.continuation, loaded = true) }
                .onFailure { e -> state.update { it.copy(loading = false, error = e.message ?: "Couldn't load", loaded = true) } }
        }
    }

    private fun loadMoreList(state: MutableStateFlow<RemoteList>, fetch: suspend (String?) -> YouTubeAuthApi.Page) {
        val token = state.value.continuation ?: return
        if (state.value.loadingMore) return
        state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            val page = runCatching { fetch(token) }.getOrNull()
            state.update { it.merge(page) }
        }
    }

    private fun RemoteList.merge(page: YouTubeAuthApi.Page?): RemoteList {
        if (page == null) return copy(loadingMore = false, continuation = null)
        val known = tracks.map { it.id }.toSet()
        val fresh = page.tracks.filter { it.id !in known }
        return copy(
            tracks = tracks + fresh,
            loadingMore = false,
            continuation = if (fresh.isEmpty()) null else page.continuation,
        )
    }
}
