package com.sonora.music.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonora.music.data.LibraryStore
import com.sonora.music.data.Settings
import com.sonora.music.data.YouTubeAccount
import com.sonora.music.data.Playlists
import com.sonora.music.data.Track
import com.sonora.music.playback.DownloadInfo
import com.sonora.music.playback.Downloads
import com.sonora.music.ui.screens.AddToPlaylistSheet
import com.sonora.music.ui.screens.MoodPickerDialog
import com.sonora.music.ui.screens.ImportPlaylistSheet
import com.sonora.music.data.PlaylistShare
import android.content.ClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.sonora.music.ui.screens.MoodUi
import com.sonora.music.mood.MoodAnalyzer
import com.sonora.music.mood.MoodStore
import kotlinx.coroutines.delay
import com.sonora.music.ui.screens.PlaylistCallbacks
import com.sonora.music.ui.components.FullscreenVideo
import com.sonora.music.playback.AudioEffects
import com.sonora.music.playback.PlaybackInfo
import com.sonora.music.playback.StreamResolver
import com.sonora.music.ui.components.MiniPlayer
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.screens.EqualizerScreen
import com.sonora.music.ui.screens.HomeScreen
import com.sonora.music.ui.screens.LibraryScreen
import com.sonora.music.ui.screens.NowPlayingScreen
import com.sonora.music.ui.screens.SearchScreen
import com.sonora.music.ui.screens.SettingsScreen
import com.sonora.music.ui.theme.SonoraTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val youtube: YouTubeLibraryViewModel by viewModels()

    private val signIn = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) youtube.onSignedIn()
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            SonoraTheme {
                SonoraRoot(vm, youtube, onSignIn = { signIn.launch(Intent(this, LoginActivity::class.java)) })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setInBackground(false)
    }

    override fun onStop() {
        // Video keeps playing as audio in the background, like audio mode, without downloading the picture.
        if (!isChangingConfigurations) vm.setInBackground(true)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            // A shared playlist opens the import sheet; a single YouTube link plays.
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(vm::handleSharedText)
            Intent.ACTION_VIEW -> intent.dataString?.let(vm::handleSharedText)
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    SEARCH("Search", Icons.Default.Search),
    LIBRARY("Library", Icons.Default.LibraryMusic),
    SETTINGS("Settings", Icons.Default.Settings),
}

@Composable
private fun SonoraRoot(vm: MainViewModel, youtube: YouTubeLibraryViewModel, onSignIn: () -> Unit) {
    val context = LocalContext.current
    val videoPlayer by vm.videoPlayer.collectAsStateWithLifecycle()
    val chosenVideo by StreamResolver.chosenVideo.collectAsStateWithLifecycle()
    val account by youtube.account.collectAsStateWithLifecycle()
    val youtubeHistory by youtube.history.collectAsStateWithLifecycle()
    val playlists by Playlists.all.collectAsStateWithLifecycle()
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    var addToPlaylistFor by remember { mutableStateOf<Track?>(null) }
    var moodPickFor by remember { mutableStateOf<Track?>(null) }
    val moodEntries by MoodStore.entries.collectAsStateWithLifecycle()
    val moodProgress by MoodAnalyzer.progress.collectAsStateWithLifecycle()
    val autoMood by Settings.autoMood.collectAsStateWithLifecycle()
    val downloadBytes = remember(downloads) { Downloads.bytesUsed() }
    var videoFullscreen by rememberSaveable { mutableStateOf(false) }
    val player by vm.player.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val quickPicks by vm.quickPicks.collectAsStateWithLifecycle()
    val favorites by LibraryStore.favorites.collectAsStateWithLifecycle()
    val history by LibraryStore.history.collectAsStateWithLifecycle()
    val searchHistory by LibraryStore.searchHistory.collectAsStateWithLifecycle()
    val musicOnly by Settings.searchMusicOnly.collectAsStateWithLifecycle()
    val chosen by StreamResolver.chosen.collectAsStateWithLifecycle()
    val decoderFormat by PlaybackInfo.decoderFormat.collectAsStateWithLifecycle()
    val outputFormat by PlaybackInfo.outputFormat.collectAsStateWithLifecycle()
    val segments by PlaybackInfo.segments.collectAsStateWithLifecycle()
    val eqState by AudioEffects.state.collectAsStateWithLifecycle()
    val eqCaps by AudioEffects.capabilities.collectAsStateWithLifecycle()
    val message by vm.messages.collectAsStateWithLifecycle()

    LaunchedEffect(player.isVideo) { if (!player.isVideo) videoFullscreen = false }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var nowPlayingOpen by rememberSaveable { mutableStateOf(false) }
    var eqOpen by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messages.value = null }
    }
    LaunchedEffect(Unit) { PlaybackInfo.messages.collect { snackbar.showSnackbar(it) } }

    BackHandler(enabled = eqOpen) { eqOpen = false }
    BackHandler(enabled = nowPlayingOpen && !eqOpen) { nowPlayingOpen = false }
    BackHandler(enabled = !nowPlayingOpen && !eqOpen && tab != Tab.HOME) { tab = Tab.HOME }

    val favIds = favorites.map { it.id }.toSet()
    val actions = TrackActions(
        onPlayNext = vm::playNext,
        onAddToQueue = vm::addToQueue,
        onToggleFavorite = vm::toggleFavorite,
        isFavorite = { it.id in favIds },
        onPlayVideo = { vm.playVideo(it); nowPlayingOpen = true },
        onAddToPlaylist = { addToPlaylistFor = it },
        download = { downloads[it.id] },
        onDownload = { Downloads.download(it); vm.messages.value = "Downloading “${it.title}”" },
        onRemoveDownload = { Downloads.remove(it.id) },
        mood = { MoodStore.moodOf(it, moodEntries) },
        onChangeMood = { moodPickFor = it },
    )
    // Your library for mood mixes: favourites, your playlists, downloads and what you've played here.
    val moodLibrary = remember(favorites, playlists, downloads, history) {
        (favorites + playlists.flatMap { it.tracks } + downloads.values.map { it.track } + history).distinctBy { it.id }
    }
    val moodUi = remember(moodLibrary, moodEntries, moodProgress) {
        MoodUi(
            results = moodLibrary.mapNotNull { t -> MoodStore.moodOf(t, moodEntries)?.let { t.id to it } }.toMap(),
            progress = moodProgress,
            pending = MoodAnalyzer::pending,
            onAnalyze = MoodAnalyzer::analyze,
            onSaveAsPlaylist = { name, tracks -> Playlists.create(name, tracks); vm.messages.value = "Saved “$name”" },
        )
    }
    // Sort new songs automatically: always for downloaded ones (no data), the rest only on Wi-Fi.
    LaunchedEffect(moodLibrary, autoMood) {
        if (!autoMood) return@LaunchedEffect
        delay(3_000)
        val pending = MoodAnalyzer.pending(moodLibrary)
        val downloaded = downloads.filterValues { it.state == DownloadInfo.State.DONE }.keys
        val now = if (MoodAnalyzer.onUnmeteredNetwork()) pending else pending.filter { it.id in downloaded }
        if (now.isNotEmpty()) MoodAnalyzer.analyze(now)
    }
    val playlistCallbacks = PlaylistCallbacks(
        playlists = playlists,
        onCreate = { Playlists.create(it) },
        onRename = Playlists::rename,
        onDelete = Playlists::delete,
        onRemoveTrack = Playlists::removeAt,
        onMoveTrack = Playlists::move,
        onShare = { p ->
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, p.name)
                .putExtra(Intent.EXTRA_TEXT, PlaylistShare.message(p.name, p.tracks))
            context.startActivity(Intent.createChooser(send, "Share “${p.name}”"))
        },
        onImport = {
            val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            val shared = PlaylistShare.parse(text)
            if (shared != null) vm.startImport(shared)
            else vm.messages.value = "Copy the playlist message a friend shared first, then tap Import"
        },
    )
    val importing by vm.importing.collectAsStateWithLifecycle()
    val currentId = player.current?.id

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    MiniPlayer(player, onOpen = { nowPlayingOpen = true }, onPlayPause = vm::playPause, onNext = vm::next)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t, onClick = { tab = t },
                                icon = { Icon(t.icon, null) }, label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    Tab.HOME -> HomeScreen(
                        history, favorites, quickPicks, currentId, actions,
                        onPlay = vm::play, onRefreshPicks = vm::loadQuickPicks, onGoSearch = { tab = Tab.SEARCH },
                        youtubeHistory = if (account is YouTubeAccount.State.SignedIn) youtubeHistory.tracks else emptyList(),
                        moodUi = moodUi,
                        moodLibrary = moodLibrary,
                        onPlayMood = { m, tracks -> vm.shuffleAll(tracks); vm.messages.value = "Playing your ${m.label} mix" },
                    )
                    Tab.SEARCH -> SearchScreen(
                        search, searchHistory, musicOnly, currentId, actions,
                        onQueryChange = vm::onQueryChange, onSubmit = vm::submitSearch, onClear = vm::clearSearch,
                        onRemoveHistory = LibraryStore::removeSearch, onMusicOnlyChange = Settings::setSearchMusicOnly,
                        onLoadMore = vm::loadMore, onPlay = vm::play,
                    )
                    Tab.LIBRARY -> LibraryScreen(
                        favorites, history, currentId, actions,
                        onPlay = vm::play, onShuffle = vm::shuffleAll, onClearHistory = LibraryStore::clearHistory,
                        youtube = youtube, onSignIn = onSignIn,
                        playlists = playlistCallbacks,
                        downloads = downloads.values.toList(),
                        downloadBytes = downloadBytes,
                        onDownloadAll = { tracks ->
                            Downloads.downloadAll(tracks)
                            vm.messages.value = "Downloading ${tracks.size} tracks"
                        },
                        onRemoveAllDownloads = Downloads::removeAll,
                        moodUi = moodUi,
                        moodLibrary = moodLibrary,
                    )
                    Tab.SETTINGS -> SettingsScreen(
                        onOpenEqualizer = { eqOpen = true },
                        account = account, onSignIn = onSignIn, onSignOut = youtube::signOut,
                        downloadBytes = downloadBytes,
                        downloadCount = downloads.values.count { it.state == DownloadInfo.State.DONE },
                        onRemoveAllDownloads = Downloads::removeAll,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = nowPlayingOpen && player.current != null,
            enter = slideInVertically { it }, exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(
                state = player,
                stream = currentId?.let { chosen[it] },
                decoderFormat = decoderFormat,
                outputFormat = outputFormat,
                segments = segments,
                isFavorite = currentId in favIds,
                actions = actions,
                onClose = { nowPlayingOpen = false },
                onPlayPause = vm::playPause,
                onNext = vm::next,
                onPrevious = vm::previous,
                onSeek = vm::seekTo,
                onShuffle = vm::toggleShuffle,
                onRepeat = vm::cycleRepeat,
                onToggleFavorite = { player.current?.let(vm::toggleFavorite) },
                download = currentId?.let { downloads[it] },
                onDownload = {
                    val t = player.current
                    when {
                        t == null -> Unit
                        downloads[t.id]?.state == DownloadInfo.State.DONE -> vm.messages.value = "Saved for offline. Manage it in Library → Downloads"
                        downloads[t.id] == null || downloads[t.id]?.state == DownloadInfo.State.FAILED -> {
                            Downloads.download(t); vm.messages.value = "Downloading “${t.title}”"
                        }
                        else -> vm.messages.value = "Downloading… ${downloads[t.id]?.percent?.toInt() ?: 0}%"
                    }
                },
                onAddToPlaylist = { player.current?.let { addToPlaylistFor = it } },
                onOpenEqualizer = { eqOpen = true },
                onSpeed = vm::setSpeed,
                onQueueSelect = vm::skipToQueueIndex,
                onQueueRemove = vm::removeFromQueue,
                onQueueMove = vm::moveInQueue,
                videoPlayer = videoPlayer,
                video = currentId?.let { chosenVideo[it] },
                videoFullscreen = videoFullscreen,
                onToggleVideo = vm::setVideoMode,
                onFullscreen = { videoFullscreen = true },
            )
        }

        AnimatedVisibility(visible = eqOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                Scaffold { p -> Box(Modifier.padding(p)) { EqualizerScreen(eqState, eqCaps, onBack = { eqOpen = false }) } }
            }
        }

        importing?.let { imp ->
            ImportPlaylistSheet(
                name = imp.name,
                tracks = imp.tracks,
                onSave = vm::saveImport,
                onPlay = { vm.playImport(); vm.dismissImport(); nowPlayingOpen = true },
                onDismiss = vm::dismissImport,
            )
        }

        moodPickFor?.let { track ->
            MoodPickerDialog(
                track = track,
                current = MoodStore.moodOf(track, moodEntries),
                manual = moodEntries[track.id]?.override != null,
                onPick = { m ->
                    MoodStore.setOverride(track.id, m)
                    vm.messages.value = if (m == null) "Mood set to automatic" else "Mood set to ${m.label}"
                    moodPickFor = null
                },
                onDismiss = { moodPickFor = null },
            )
        }

        addToPlaylistFor?.let { track ->
            AddToPlaylistSheet(
                track = track,
                playlists = playlists,
                onPick = { id ->
                    Playlists.add(id, track)
                    vm.messages.value = "Added to ${Playlists.get(id)?.name ?: "playlist"}"
                    addToPlaylistFor = null
                },
                onCreate = { name ->
                    Playlists.create(name, listOf(track))
                    vm.messages.value = "Created “${name.trim()}”"
                    addToPlaylistFor = null
                },
                onDismiss = { addToPlaylistFor = null },
            )
        }

        if (videoFullscreen && player.isVideo) {
            FullscreenVideo(videoPlayer, onExit = { videoFullscreen = false })
        }
    }
}
