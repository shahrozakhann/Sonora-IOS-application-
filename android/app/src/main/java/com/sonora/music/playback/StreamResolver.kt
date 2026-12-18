package com.sonora.music.playback

import android.net.Uri
import com.sonora.music.data.Settings
import com.sonora.music.extractor.ChosenStream
import com.sonora.music.extractor.ChosenVideo
import com.sonora.music.extractor.YouTubeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Maps a video id to playable stream URLs. YouTube stream URLs expire, so they are resolved
 * when ExoPlayer opens the item. One extraction per video is shared by its audio and video
 * streams and cached until shortly before the URLs expire.
 */
object StreamResolver {
    private class InfoEntry(val info: StreamInfo, val expiresAtMs: Long)

    private val infos = ConcurrentHashMap<String, InfoEntry>()
    private val locks = ConcurrentHashMap<String, Any>()

    private val _chosen = MutableStateFlow<Map<String, ChosenStream>>(emptyMap())
    /** Audio stream details (codec, bitrate, sample rate) for each resolved track, for the UI. */
    val chosen: StateFlow<Map<String, ChosenStream>> = _chosen

    private val _chosenVideo = MutableStateFlow<Map<String, ChosenVideo>>(emptyMap())
    /** Video stream details (resolution, codec) for tracks played in video mode. */
    val chosenVideo: StateFlow<Map<String, ChosenVideo>> = _chosenVideo

    @Throws(IOException::class)
    fun resolveAudio(videoId: String): ChosenStream {
        val stream = YouTubeRepository.chooseAudioStream(
            info(videoId).audioStreams, Settings.quality.value, Settings.codec.value,
        ) ?: throw IOException("No audio stream available for $videoId")
        _chosen.update { it + (videoId to stream) }
        return stream
    }

    @Throws(IOException::class)
    fun resolveVideo(videoId: String, maxHeight: Int): ChosenVideo {
        val info = info(videoId)
        val video = YouTubeRepository.chooseVideoStream(info.videoOnlyStreams, maxHeight)
            ?: YouTubeRepository.chooseVideoStream(info.videoStreams, maxHeight) // muxed fallback
            ?: throw IOException("No video stream available for $videoId")
        _chosenVideo.update { it + (videoId to video) }
        return video
    }

    /** One extraction at a time per video, so the audio and video loaders don't both hit YouTube. */
    private fun info(videoId: String): StreamInfo {
        infos[videoId]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return it.info }
        synchronized(locks.getOrPut(videoId) { Any() }) {
            infos[videoId]?.takeIf { it.expiresAtMs > System.currentTimeMillis() }?.let { return it.info }
            val info = try {
                YouTubeRepository.streamInfo(videoId)
            } catch (e: Exception) {
                throw IOException("Could not load \"$videoId\": ${e.message}", e)
            }
            val expireSec = info.audioStreams.firstOrNull()?.content
                ?.let { runCatching { Uri.parse(it).getQueryParameter("expire") }.getOrNull() }
                ?.toLongOrNull()
            val expiresAt = expireSec?.let { it * 1000 - 10 * 60_000 } ?: (System.currentTimeMillis() + 4 * 3600_000)
            infos[videoId] = InfoEntry(info, expiresAt)
            return info
        }
    }

    fun invalidate(videoId: String) { infos.remove(videoId) }
}
