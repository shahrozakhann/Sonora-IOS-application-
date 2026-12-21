package com.sonora.music.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AudioQuality(val label: String, val description: String) {
    BEST("Highest available", "Always pick the highest-bitrate stream (up to ~160 kbps Opus / 256 kbps AAC)"),
    BALANCED("Balanced", "Best stream at or below ~130 kbps"),
    DATA_SAVER("Data saver", "Lowest bitrate, for mobile data"),
}

enum class CodecPreference(val label: String) {
    OPUS("Prefer Opus (best quality per bit)"),
    AAC("Prefer AAC (best hardware compatibility)"),
    ANY("No preference: highest bitrate wins"),
}

enum class VideoQuality(val height: Int, val label: String) {
    Q360(360, "360p (data saver)"),
    Q480(480, "480p"),
    Q720(720, "720p HD"),
    Q1080(1080, "1080p Full HD"),
}

/** App look: follow the phone's dark theme setting, or always dark / always light. */
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light"),
}

/** App settings, backed by SharedPreferences and exposed as StateFlows. */
object Settings {
    private lateinit var prefs: SharedPreferences

    private val _quality = MutableStateFlow(AudioQuality.BEST)
    val quality: StateFlow<AudioQuality> = _quality
    private val _codec = MutableStateFlow(CodecPreference.OPUS)
    val codec: StateFlow<CodecPreference> = _codec
    private val _floatOutput = MutableStateFlow(true)
    val floatOutput: StateFlow<Boolean> = _floatOutput
    private val _skipSilence = MutableStateFlow(false)
    val skipSilence: StateFlow<Boolean> = _skipSilence
    private val _sponsorBlock = MutableStateFlow(true)
    val sponsorBlock: StateFlow<Boolean> = _sponsorBlock
    private val _autoplayRelated = MutableStateFlow(true)
    val autoplayRelated: StateFlow<Boolean> = _autoplayRelated
    private val _videoQuality = MutableStateFlow(VideoQuality.Q720)
    val videoQuality: StateFlow<VideoQuality> = _videoQuality
    private val _autoMood = MutableStateFlow(true)
    /** Sort new songs by mood automatically on Wi-Fi. */
    val autoMood: StateFlow<Boolean> = _autoMood
    private val _searchMusicOnly = MutableStateFlow(true)
    val searchMusicOnly: StateFlow<Boolean> = _searchMusicOnly
    private val _theme = MutableStateFlow(ThemeMode.DARK)
    val theme: StateFlow<ThemeMode> = _theme

    fun init(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        _quality.value = enumOr(prefs.getString("quality", null), AudioQuality.BEST)
        _codec.value = enumOr(prefs.getString("codec", null), CodecPreference.OPUS)
        _floatOutput.value = prefs.getBoolean("float_output", true)
        _skipSilence.value = prefs.getBoolean("skip_silence", false)
        _sponsorBlock.value = prefs.getBoolean("sponsorblock", true)
        _autoplayRelated.value = prefs.getBoolean("autoplay_related", true)
        _searchMusicOnly.value = prefs.getBoolean("search_music", true)
        _videoQuality.value = enumOr(prefs.getString("video_quality", null), VideoQuality.Q720)
        _autoMood.value = prefs.getBoolean("auto_mood", true)
        _theme.value = enumOr(prefs.getString("theme", null), ThemeMode.DARK)
    }

    fun setQuality(v: AudioQuality) { _quality.value = v; prefs.edit().putString("quality", v.name).apply() }
    fun setCodec(v: CodecPreference) { _codec.value = v; prefs.edit().putString("codec", v.name).apply() }
    fun setFloatOutput(v: Boolean) { _floatOutput.value = v; prefs.edit().putBoolean("float_output", v).apply() }
    fun setSkipSilence(v: Boolean) { _skipSilence.value = v; prefs.edit().putBoolean("skip_silence", v).apply() }
    fun setSponsorBlock(v: Boolean) { _sponsorBlock.value = v; prefs.edit().putBoolean("sponsorblock", v).apply() }
    fun setAutoplayRelated(v: Boolean) { _autoplayRelated.value = v; prefs.edit().putBoolean("autoplay_related", v).apply() }
    fun setVideoQuality(v: VideoQuality) { _videoQuality.value = v; prefs.edit().putString("video_quality", v.name).apply() }
    fun setAutoMood(v: Boolean) { _autoMood.value = v; prefs.edit().putBoolean("auto_mood", v).apply() }
    fun setTheme(v: ThemeMode) { _theme.value = v; prefs.edit().putString("theme", v.name).apply() }
    fun setSearchMusicOnly(v: Boolean) { _searchMusicOnly.value = v; prefs.edit().putBoolean("search_music", v).apply() }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default
}
