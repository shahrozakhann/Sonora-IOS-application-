package com.sonora.music

import android.app.Application
import com.sonora.music.data.LibraryStore
import com.sonora.music.data.Playlists
import com.sonora.music.data.Settings
import com.sonora.music.data.YouTubeAccount
import com.sonora.music.extractor.OkHttpDownloader
import com.sonora.music.playback.AudioEffects
import com.sonora.music.playback.Downloads
import com.sonora.music.mood.MoodAnalyzer
import com.sonora.music.mood.MoodStore
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

class SonoraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        LibraryStore.init(this)
        Playlists.init(this)
        YouTubeAccount.init(this)
        AudioEffects.init(this)
        Downloads.init(this)
        MoodStore.init(this)
        MoodAnalyzer.init(this)
        val locale = Locale.getDefault()
        NewPipe.init(
            OkHttpDownloader.instance,
            Localization(locale.language.ifBlank { "en" }, locale.country.ifBlank { null }),
            ContentCountry(locale.country.ifBlank { "US" }),
        )
    }
}
