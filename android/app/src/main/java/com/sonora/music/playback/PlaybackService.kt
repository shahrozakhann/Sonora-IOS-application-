package com.sonora.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.sonora.music.data.LibraryStore
import com.sonora.music.data.Settings
import com.sonora.music.data.Track
import com.sonora.music.extractor.OkHttpDownloader
import com.sonora.music.extractor.YouTubeRepository
import com.sonora.music.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var segmentsJob: Job? = null
    private var relatedJob: Job? = null
    private val retried = mutableSetOf<String>()
    private val skippedSegments = mutableSetOf<Double>()

    override fun onCreate() {
        super.onCreate()

        // A 32-bit float pipeline: decoders output float PCM and nothing is truncated to 16-bit
        // before the mixer. Speed/pitch and skip-silence processing is bypassed in this mode.
        val renderers = DefaultRenderersFactory(this)
            .setEnableAudioFloatOutput(Settings.floatOutput.value)

        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(SonoraMediaSourceFactory(MediaCaches.playbackFactory(this)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSkipSilenceEnabled(Settings.skipSilence.value)
            .build()

        player.addListener(playerListener)
        player.addAnalyticsListener(analyticsListener)
        AudioEffects.attach(player.audioSessionId)

        session = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            .build()

        Settings.skipSilence.onEach { player.skipSilenceEnabled = it }.launchIn(scope)
        startSegmentSkipper()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        AudioEffects.release()
        session.release()
        player.release()
        super.onDestroy()
    }


    /**
     * Audio items play as a single progressive source. Video items merge two sources, the video-only
     * stream (`sonora-video://ID?h=720`) and the audio stream (`sonora://ID`), so HD works. YouTube
     * only muxes audio into 360p streams.
     */
    private class SonoraMediaSourceFactory(
        private val dataSourceFactory: DataSource.Factory,
        private val default: DefaultMediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory),
    ) : MediaSource.Factory by default {
        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            if (!Track.isVideo(mediaItem)) return default.createMediaSource(mediaItem)
            val id = mediaItem.mediaId
            val height = Settings.videoQuality.value.height
            val progressive = ProgressiveMediaSource.Factory(dataSourceFactory)
            // The first child keeps the original item (id + metadata) so notifications and the UI stay correct.
            val video = progressive.createMediaSource(
                mediaItem.buildUpon()
                    .setUri("${Track.VIDEO_SCHEME}://$id?h=$height")
                    .setCustomCacheKey("$id:v$height")
                    .build()
            )
            val audio = progressive.createMediaSource(
                MediaItem.Builder().setMediaId(id).setUri("${Track.SCHEME}://$id").setCustomCacheKey(id).build()
            )
            return MergingMediaSource(/* adjustPeriodTimeOffsets = */ true, /* clipDurations = */ true, video, audio)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            PlaybackInfo.segments.value = emptyList()
            PlaybackInfo.decoderFormat.value = null
            skippedSegments.clear()
            val item = mediaItem ?: return
            LibraryStore.addToHistory(Track.fromMediaItem(item))
            loadSegments(item.mediaId)
            maybeQueueRelated()
        }

        override fun onPlayerError(error: PlaybackException) {
            val id = player.currentMediaItem?.mediaId
            val http = generateSequence(error.cause) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            // Expired or rejected stream URL: resolve a fresh one and retry once.
            if (id != null && id !in retried &&
                (http != null || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
            ) {
                retried += id
                StreamResolver.invalidate(id)
                player.prepare()
                player.play()
                return
            }
            PlaybackInfo.messages.tryEmit("Playback error: ${error.cause?.message ?: error.errorCodeName}")
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioEffects.attach(audioSessionId)
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            val codec = format.sampleMimeType?.removePrefix("audio/")?.uppercase() ?: "?"
            PlaybackInfo.decoderFormat.value =
                "$codec · ${format.sampleRate / 1000.0} kHz · ${format.channelCount} ch"
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            val depth = when (audioTrackConfig.encoding) {
                C.ENCODING_PCM_FLOAT -> "32-bit float"
                C.ENCODING_PCM_32BIT -> "32-bit"
                C.ENCODING_PCM_24BIT -> "24-bit"
                C.ENCODING_PCM_16BIT -> "16-bit"
                else -> "encoded"
            }
            val ch = Integer.bitCount(audioTrackConfig.channelConfig).takeIf { it > 0 } ?: 2
            val offload = if (audioTrackConfig.offload) " · offload" else ""
            PlaybackInfo.outputFormat.value =
                "$depth PCM · ${audioTrackConfig.sampleRate / 1000.0} kHz · $ch ch$offload"
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        // MediaItem URIs are stripped when sent from a controller, so rebuild them from the id.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(
                mediaItems.map { Track.fromMediaItem(it).toMediaItem(video = Track.isVideo(it)) }.toMutableList()
            )
    }

    private fun loadSegments(videoId: String) {
        segmentsJob?.cancel()
        if (!Settings.sponsorBlock.value) return
        segmentsJob = scope.launch {
            val segs = SponsorBlock.segments(videoId)
            if (player.currentMediaItem?.mediaId == videoId) PlaybackInfo.segments.value = segs
        }
    }

    private fun startSegmentSkipper() = scope.launch {
        while (isActive) {
            delay(400)
            if (!Settings.sponsorBlock.value || !player.isPlaying) continue
            val pos = player.currentPosition / 1000.0
            val seg = PlaybackInfo.segments.value.firstOrNull { pos >= it.startSec && pos < it.endSec - 0.3 }
                ?: continue
            if (seg.startSec in skippedSegments) continue // user seeked back into it on purpose
            skippedSegments += seg.startSec
            player.seekTo((seg.endSec * 1000).toLong())
            val label = when (seg.category) {
                "music_offtopic" -> "non-music section"
                "selfpromo" -> "self-promotion"
                "interaction" -> "subscribe reminder"
                else -> seg.category
            }
            Toast.makeText(this@PlaybackService, "Skipped $label", Toast.LENGTH_SHORT).show()
        }
    }

    /** "Radio": when the last queued track starts, append related tracks. */
    private fun maybeQueueRelated() {
        if (!Settings.autoplayRelated.value || player.repeatMode != Player.REPEAT_MODE_OFF) return
        if (player.currentMediaItemIndex < player.mediaItemCount - 1) return
        val id = player.currentMediaItem?.mediaId ?: return
        relatedJob?.cancel()
        relatedJob = scope.launch {
            val related = runCatching { YouTubeRepository.related(id) }.getOrDefault(emptyList())
            val queued = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
            val history = LibraryStore.history.value.take(30).map { it.id }.toSet()
            val fresh = related.filter { it.id !in queued && it.id !in history && it.durationSec in 30..1200 }
                .ifEmpty { related.filter { it.id !in queued } }
                .take(10)
            if (player.currentMediaItem?.mediaId == id) player.addMediaItems(fresh.map { it.toMediaItem() })
        }
    }

}
