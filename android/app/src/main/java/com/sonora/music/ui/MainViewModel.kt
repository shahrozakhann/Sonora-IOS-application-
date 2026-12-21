package com.sonora.music.ui

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.sonora.music.data.LibraryStore
import com.sonora.music.data.Settings
import com.sonora.music.data.Track
import com.sonora.music.data.PlaylistOps
import com.sonora.music.data.PlaylistShare
import com.sonora.music.data.Playlists
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.sonora.music.extractor.SearchPage
import com.sonora.music.extractor.YouTubeRepository
import com.sonora.music.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val current: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    /** The current item is playing with picture. */
    val isVideo: Boolean = false,
)

data class SearchUiState(
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    val results: List<Track> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val error: String? = null,
    val submitted: Boolean = false,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private var controller: MediaController? = null
    private val _videoPlayer = MutableStateFlow<Player?>(null)
    /** The player to attach a PlayerView to (the session controller; ExoPlayer renders into its surface). */
    val videoPlayer: StateFlow<Player?> = _videoPlayer
    private val _player = MutableStateFlow(PlayerUiState())
    val player: StateFlow<PlayerUiState> = _player

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search
    private var page: SearchPage? = null
    private var suggestJob: Job? = null

    private val _quickPicks = MutableStateFlow<List<Track>>(emptyList())
    val quickPicks: StateFlow<List<Track>> = _quickPicks

    val messages = MutableStateFlow<String?>(null)
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()

    init {
        viewModelScope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().await()
            controller = c
            _videoPlayer.value = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
            pendingActions.forEach { it(c) }; pendingActions.clear()
        }
        // Smooth seek-bar updates while playing.
        viewModelScope.launch {
            while (isActive) {
                delay(250)
                controller?.let { c ->
                    if (c.isPlaying) _player.update { it.copy(positionMs = c.currentPosition, durationMs = c.duration.coerceAtLeast(0)) }
                }
            }
        }
        loadQuickPicks()
    }

    private fun refresh() {
        val c = controller ?: return
        val window = Timeline.Window()
        val queue = (0 until c.mediaItemCount).map { Track.fromMediaItem(c.getMediaItemAt(it)) }
        _player.value = PlayerUiState(
            current = c.currentMediaItem?.let(Track::fromMediaItem),
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition,
            durationMs = c.duration.takeIf { it > 0 }
                ?: c.currentTimeline.takeIf { !it.isEmpty && c.currentMediaItemIndex < it.windowCount }
                    ?.getWindow(c.currentMediaItemIndex, window)?.durationMs?.coerceAtLeast(0) ?: 0,
            queue = queue,
            currentIndex = c.currentMediaItemIndex,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            speed = c.playbackParameters.speed,
            isVideo = Track.isVideo(c.currentMediaItem),
        )
    }

    private fun withController(action: (MediaController) -> Unit) {
        controller?.let(action) ?: run { pendingActions += action }
    }

    // ---- Playback ----

    fun play(tracks: List<Track>, startIndex: Int = 0, video: Boolean = false) = withController { c ->
        c.setMediaItems(tracks.mapIndexed { i, t -> t.toMediaItem(video = video && i == startIndex) }, startIndex, 0)
        c.prepare()
        c.play()
    }

    /** Plays one track with picture. */
    fun playVideo(track: Track) = play(listOf(track), 0, video = true)

    /** Switches the current track between audio-only and video, keeping the position. */
    fun setVideoMode(video: Boolean) = withController { c ->
        val item = c.currentMediaItem ?: return@withController
        if (Track.isVideo(item) == video) return@withController
        val index = c.currentMediaItemIndex
        val position = c.currentPosition
        val wasPlaying = c.playWhenReady
        c.replaceMediaItem(index, Track.fromMediaItem(item).toMediaItem(video = video))
        c.seekTo(index, position)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.playWhenReady = wasPlaying
    }

    /**
     * When the app is in the background, video tracks keep playing as audio and the video stream
     * stops downloading, just like audio mode.
     */
    fun setInBackground(background: Boolean) = withController { c ->
        c.trackSelectionParameters = c.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, background)
            .build()
    }

    fun playNext(track: Track) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(track))
        else c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
        messages.value = "Playing next: ${track.title}"
    }

    fun addToQueue(track: Track) = withController { c ->
        if (c.mediaItemCount == 0) play(listOf(track)) else c.addMediaItem(track.toMediaItem())
        messages.value = "Added to queue"
    }

    fun shuffleAll(tracks: List<Track>) {
        if (tracks.isNotEmpty()) play(tracks.shuffled())
    }

    fun playPause() = withController { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
            c.play()
        }
    }

    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms); _player.update { s -> s.copy(positionMs = ms) } }
    fun skipToQueueIndex(i: Int) = withController { it.seekToDefaultPosition(i); it.play() }
    fun removeFromQueue(i: Int) = withController { it.removeMediaItem(i) }
    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun toggleFavorite(track: Track) = LibraryStore.toggleFavorite(track)

    /** Handles links shared from the YouTube app or a browser. */
    /** A shared playlist being imported: songs fill in as their details arrive (null = still loading). */
    data class ImportUi(val name: String, val ids: List<String>, val tracks: List<Track?>) {
        val loaded: Int get() = tracks.count { it != null }
        val ready: Boolean get() = loaded == ids.size
        /** Songs whose details couldn't be fetched still get a placeholder so nothing is lost. */
        fun resolved(): List<Track> = ids.mapIndexed { i, id ->
            tracks[i] ?: Track(id, "YouTube video", "", 0, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        }
    }

    private val _import = MutableStateFlow<ImportUi?>(null)
    val importing: StateFlow<ImportUi?> = _import
    private var importJob: Job? = null

    fun startImport(shared: PlaylistShare.Shared) {
        importJob?.cancel()
        _import.value = ImportUi(shared.name, shared.ids, List(shared.ids.size) { null })
        importJob = viewModelScope.launch {
            val gate = Semaphore(4)
            shared.ids.forEachIndexed { i, id ->
                launch {
                    val track = gate.withPermit { YouTubeRepository.lookup(id) }
                        ?: Track(id, "YouTube video", "", 0, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
                    _import.update { s -> s?.copy(tracks = s.tracks.toMutableList().also { it[i] = track }) }
                }
            }
        }
    }

    fun saveImport(name: String) {
        val s = _import.value ?: return
        Playlists.create(name, s.resolved())
        messages.value = "Saved “${PlaylistOps.cleanName(name)}” to your playlists"
        dismissImport()
    }

    fun playImport() {
        val s = _import.value ?: return
        play(s.resolved())
    }

    fun dismissImport() {
        importJob?.cancel()
        _import.value = null
    }

    /** Shared text: a shared playlist opens the import sheet, a single YouTube link plays. */
    fun handleSharedText(text: String) {
        PlaylistShare.parse(text)?.let { startImport(it); return }
        playFromSharedText(text)
    }

    fun playFromSharedText(text: String) {
        val url = YouTubeRepository.extractUrl(text) ?: run { messages.value = "No YouTube link found"; return }
        viewModelScope.launch {
            messages.value = "Loading audio…"
            runCatching { YouTubeRepository.trackFromUrl(url) }
                .onSuccess { play(listOf(it)) }
                .onFailure { messages.value = "Couldn't open link: ${it.message}" }
        }
    }

    // ---- Search ----

    fun onQueryChange(q: String) {
        _search.update { it.copy(query = q, submitted = false) }
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            delay(200)
            val s = YouTubeRepository.suggestions(q)
            _search.update { if (it.query == q) it.copy(suggestions = s) else it }
        }
    }

    fun submitSearch(q: String = _search.value.query) {
        val query = q.trim().ifEmpty { return }
        suggestJob?.cancel()
        LibraryStore.addSearch(query)
        _search.update { it.copy(query = query, loading = true, error = null, submitted = true, suggestions = emptyList()) }
        viewModelScope.launch {
            runCatching { YouTubeRepository.search(query, Settings.searchMusicOnly.value) }
                .onSuccess { p ->
                    page = p
                    _search.update { it.copy(results = p.tracks, loading = false, hasMore = p.hasMore) }
                }
                .onFailure { e -> _search.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) } }
        }
    }

    fun loadMore() {
        val p = page ?: return
        if (_search.value.loadingMore || !p.hasMore) return
        _search.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            runCatching { YouTubeRepository.searchMore(p) }
                .onSuccess { more ->
                    page = more
                    _search.update { s ->
                        val ids = s.results.map { it.id }.toSet()
                        s.copy(results = s.results + more.tracks.filter { it.id !in ids }, loadingMore = false, hasMore = more.hasMore)
                    }
                }
                .onFailure { _search.update { it.copy(loadingMore = false, hasMore = false) } }
        }
    }

    fun clearSearch() {
        page = null
        _search.value = SearchUiState()
    }

    fun loadQuickPicks() {
        val seed = LibraryStore.history.value.firstOrNull() ?: LibraryStore.favorites.value.firstOrNull() ?: return
        viewModelScope.launch {
            _quickPicks.value = runCatching { YouTubeRepository.related(seed.id) }.getOrDefault(emptyList()).take(20)
        }
    }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }

}
