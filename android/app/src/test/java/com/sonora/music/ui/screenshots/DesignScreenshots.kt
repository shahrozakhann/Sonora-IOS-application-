package com.sonora.music.ui.screenshots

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil.Coil
import coil.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import com.sonora.music.data.Playlist
import com.sonora.music.data.Settings
import com.sonora.music.data.ThemeMode
import com.sonora.music.data.Track
import com.sonora.music.extractor.ChosenStream
import com.sonora.music.mood.Mood
import com.sonora.music.mood.MoodAnalyzer
import com.sonora.music.mood.MoodResult
import com.sonora.music.playback.DownloadInfo
import com.sonora.music.playback.SponsorBlock
import com.sonora.music.ui.PlayerUiState
import com.sonora.music.ui.components.MiniPlayer
import com.sonora.music.ui.components.TrackActions
import com.sonora.music.ui.screens.AddToPlaylistSheet
import com.sonora.music.ui.screens.HomeScreen
import com.sonora.music.ui.screens.ImportPlaylistSheet
import com.sonora.music.ui.screens.LibraryScreen
import com.sonora.music.ui.screens.LibrarySection
import com.sonora.music.ui.screens.MoodUi
import com.sonora.music.ui.screens.NowPlayingScreen
import com.sonora.music.ui.screens.PlaylistCallbacks
import com.sonora.music.ui.screens.SettingsScreen
import com.sonora.music.ui.theme.SonoraTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the main screens with sample data so the design can be reviewed without a phone.
 * Run: ./gradlew :app:testDebugUnitTest --tests '*DesignScreenshots*'  → app/build/outputs/roborazzi/
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-night-xxhdpi")
class DesignScreenshots {
    @get:Rule val compose = createComposeRule()

    private val art = File("src/test/resources/art").absoluteFile
    private fun cover(i: Int) = "file://${art.path}/cover${i % 8}.png"

    private val tracks = listOf(
        Track("t1", "Midnight Drive", "Neon Avenue", 214, cover(0)),
        Track("t2", "Glass Gardens", "Lumen", 187, cover(1)),
        Track("t3", "Afterglow", "Kairo", 241, cover(2)),
        Track("t4", "Low Orbit", "Satellite Hearts", 198, cover(3)),
        Track("t5", "Paper Planes at Dawn", "Mira Sol", 226, cover(4)),
        Track("t6", "Static Bloom", "Velvet Machines", 259, cover(5)),
        Track("t7", "Northern Lines", "Halcyon", 203, cover(6)),
        Track("t8", "Red Signal", "Overpass", 175, cover(7)),
    )
    private val downloads = mapOf(
        "t1" to DownloadInfo(tracks[0], DownloadInfo.State.DONE, 100f),
        "t3" to DownloadInfo(tracks[2], DownloadInfo.State.DONE, 100f),
        "t4" to DownloadInfo(tracks[3], DownloadInfo.State.DOWNLOADING, 62f),
        "t6" to DownloadInfo(tracks[5], DownloadInfo.State.DONE, 100f),
    )
    private val actions = TrackActions(
        onPlayNext = {}, onAddToQueue = {}, onToggleFavorite = {}, isFavorite = { it.id == "t1" },
        download = { downloads[it.id] },
    )
    private val playlists = listOf(
        Playlist("p1", "Late Night Drive", tracks.take(6), 3),
        Playlist("p2", "Gym — Heavy", tracks.drop(3), 2),
        Playlist("p3", "Focus", tracks.drop(1).take(4), 1),
    )
    private val callbacks = PlaylistCallbacks(playlists, {}, { _, _ -> }, {}, { _, _ -> }, { _, _, _ -> })
    private val sampleMoods = mapOf(
        "t1" to Mood.DRIVE, "t2" to Mood.ROMANTIC, "t3" to Mood.PEACEFUL, "t4" to Mood.FAST,
        "t5" to Mood.ROMANTIC, "t6" to Mood.PARTY, "t7" to Mood.SOUL, "t8" to Mood.PARTY,
    )
    private fun moodUi(progress: MoodAnalyzer.Progress? = null, pendingCount: Int = 0) = MoodUi(
        results = sampleMoods.mapValues { (_, m) -> MoodResult(m, null, emptyMap()) },
        progress = progress,
        pending = { it.take(pendingCount) },
        onAnalyze = {}, onSaveAsPlaylist = { _, _ -> },
    )
    private val player = PlayerUiState(
        current = tracks[0], isPlaying = true, positionMs = 83_000, durationMs = 214_000,
        queue = tracks, currentIndex = 0,
    )

    @Before fun images() {
        // Load the sample covers synchronously so they're in the screenshot.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Coil.setImageLoader(ImageLoader.Builder(context).dispatcher(Dispatchers.Main.immediate).allowHardware(false).build())
    }

    private fun shot(name: String, dark: Boolean = true, content: @Composable () -> Unit) {
        compose.setContent { SonoraTheme(dark = dark) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Composable
    private fun Shell(selected: Int, body: @Composable () -> Unit) {
        Scaffold(
            bottomBar = {
                Column {
                    MiniPlayer(player, onOpen = {}, onPlayPause = {}, onNext = {})
                    NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        listOf("Home" to Icons.Default.Home, "Search" to Icons.Default.Search,
                            "Library" to Icons.Default.LibraryMusic, "Settings" to Icons.Default.Settings)
                            .forEachIndexed { i, (label, icon) ->
                                NavigationBarItem(selected = i == selected, onClick = {}, icon = { Icon(icon, null) }, label = { Text(label) })
                            }
                    }
                }
            },
        ) { p -> Box(Modifier.padding(p)) { body() } }
    }

    @Test fun home() = shot("1_home") { HomeBody() }
    @Test fun homeLight() = shot("11_home_light", dark = false) { HomeBody() }

    @Composable private fun HomeBody() {
        Shell(0) {
            HomeScreen(
                history = tracks.take(6), favorites = tracks.drop(4), quickPicks = tracks.drop(2).take(4),
                currentId = "t1", actions = actions, onPlay = { _, _ -> }, onRefreshPicks = {}, onGoSearch = {},
                youtubeHistory = tracks.reversed(),
            )
        }
    }

    @Test fun homeMoods() = shot("7_home_moods") {
        Shell(0) {
            HomeScreen(
                history = tracks.take(6), favorites = emptyList(), quickPicks = emptyList(),
                currentId = "t1", actions = actions, onPlay = { _, _ -> }, onRefreshPicks = {}, onGoSearch = {},
                moodUi = moodUi(), moodLibrary = tracks,
            )
        }
    }

    @Test fun moodsGrid() = shot("8_moods") { MoodsGridBody() }
    @Test fun moodsGridLight() = shot("14_moods_light", dark = false) { MoodsGridBody() }

    @Composable private fun MoodsGridBody() {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                moodUi = moodUi(MoodAnalyzer.Progress(12, 20, "Static Bloom")), moodLibrary = tracks,
                initialSection = LibrarySection.MOODS,
            )
        }
    }

    @Test fun moodMix() = shot("9_mood_mix") {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                moodUi = moodUi(), moodLibrary = tracks, initialSection = LibrarySection.MOODS, initialMood = Mood.ROMANTIC,
            )
        }
    }

    @Test fun playlistMoodFilter() = shot("10_playlist_mood_filter") {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                playlists = PlaylistCallbacks(listOf(Playlist("pm", "Everything", tracks, 1)), {}, { _, _ -> }, {}, { _, _ -> }, { _, _, _ -> }),
                moodUi = moodUi(pendingCount = 3), moodLibrary = tracks,
                initialSection = LibrarySection.PLAYLISTS, initialPlaylistId = "pm", initialMoodFilter = Mood.PARTY,
            )
        }
    }

    @Test fun nowPlaying() = shot("2_now_playing") { NowPlayingBody() }
    @Test fun nowPlayingLight() = shot("12_now_playing_light", dark = false) { NowPlayingBody() }

    @Composable private fun NowPlayingBody() {
        NowPlayingScreen(
            state = player,
            stream = ChosenStream("", "Opus", "WEBMA_OPUS", 160, 48000, 2, -1, 251),
            decoderFormat = "OPUS · 48.0 kHz · 2 ch", outputFormat = "32-bit float PCM · 48.0 kHz · 2 ch",
            segments = listOf(SponsorBlock.Segment(0.0, 12.0, "intro"), SponsorBlock.Segment(190.0, 214.0, "outro")),
            isFavorite = true, actions = actions,
            onClose = {}, onPlayPause = {}, onNext = {}, onPrevious = {}, onSeek = {}, onShuffle = {}, onRepeat = {},
            onToggleFavorite = {}, onOpenEqualizer = {}, onSpeed = {}, onQueueSelect = {}, onQueueRemove = {}, onQueueMove = { _, _ -> },
            download = downloads["t1"],
        )
    }

    @Test fun playlists() = shot("3_playlists") {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                playlists = callbacks, initialSection = LibrarySection.PLAYLISTS,
            )
        }
    }

    @Test fun playlistDetail() = shot("4_playlist_detail") { PlaylistDetailBody() }
    @Test fun playlistDetailLight() = shot("13_playlist_detail_light", dark = false) { PlaylistDetailBody() }

    @Composable private fun PlaylistDetailBody() {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                playlists = callbacks, initialSection = LibrarySection.PLAYLISTS, initialPlaylistId = "p1",
            )
        }
    }

    @Test fun downloads() = shot("5_downloads") {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                downloads = downloads.values.toList(), downloadBytes = 38_400_000, initialSection = LibrarySection.DOWNLOADS,
            )
        }
    }

    @Test fun addToPlaylist() = shot("6_add_to_playlist") {
        Shell(0) {
            HomeScreen(
                history = tracks.take(6), favorites = emptyList(), quickPicks = emptyList(),
                currentId = "t1", actions = actions, onPlay = { _, _ -> }, onRefreshPicks = {}, onGoSearch = {},
            )
        }
        AddToPlaylistSheet(tracks[7], playlists, onPick = {}, onCreate = {}, onDismiss = {})
    }

    private fun settingsShot(name: String, mode: ThemeMode) {
        Settings.init(ApplicationProvider.getApplicationContext())
        Settings.setTheme(mode)
        shot(name, dark = mode != ThemeMode.LIGHT) { Shell(3) { SettingsScreen(onOpenEqualizer = {}) } }
    }

    @Test fun settingsDark() = settingsShot("15_settings_dark", ThemeMode.DARK)
    @Test fun settingsLight() = settingsShot("16_settings_light", ThemeMode.LIGHT)

    @Test fun importShared() = shot("17_import_shared") {
        Shell(2) {
            LibraryScreen(
                favorites = tracks, history = tracks, currentId = "t1", actions = actions,
                onPlay = { _, _ -> }, onShuffle = {}, onClearHistory = {},
                playlists = callbacks, initialSection = LibrarySection.PLAYLISTS,
            )
        }
        ImportPlaylistSheet("Dil Diyan Gallan", tracks.take(5) + listOf(null, null), onSave = {}, onPlay = {}, onDismiss = {})
    }
}
