package com.sonora.music.extractor

import com.sonora.music.data.AudioQuality
import com.sonora.music.data.CodecPreference
import com.sonora.music.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

/** A page of search results plus the handle needed to load the next one. */
class SearchPage(
    val tracks: List<Track>,
    internal val handler: SearchQueryHandler,
    internal val nextPage: Page?,
) {
    val hasMore get() = nextPage != null
}

/** The audio stream chosen for playback and the facts about it shown in the UI. */
data class ChosenStream(
    val url: String,
    val codec: String,
    val container: String,
    val bitrateKbps: Int,
    val sampleRate: Int,
    val channels: Int,
    val contentLength: Long,
    val itag: Int,
)

/** The video-only stream chosen for video mode. */
data class ChosenVideo(
    val url: String,
    val codec: String,
    val height: Int,
    val fps: Int,
    val bitrateKbps: Int,
    val itag: Int,
)

object YouTubeRepository {
    private val yt = ServiceList.YouTube

    suspend fun search(query: String, musicOnly: Boolean): SearchPage = withContext(Dispatchers.IO) {
        val filter = if (musicOnly) YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        else YoutubeSearchQueryHandlerFactory.VIDEOS
        val handler = yt.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(yt, handler)
        SearchPage(info.relatedItems.toTracks(), handler, info.nextPage)
    }

    suspend fun searchMore(page: SearchPage): SearchPage = withContext(Dispatchers.IO) {
        val next = page.nextPage ?: return@withContext SearchPage(emptyList(), page.handler, null)
        val more = SearchInfo.getMoreItems(yt, page.handler, next)
        SearchPage(more.items.toTracks(), page.handler, more.nextPage)
    }

    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList()
        else runCatching { yt.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    /** Blocking: called on ExoPlayer's loader thread. */
    fun streamInfo(videoId: String): StreamInfo =
        StreamInfo.getInfo(yt, "https://www.youtube.com/watch?v=$videoId")

    suspend fun related(videoId: String): List<Track> = withContext(Dispatchers.IO) {
        streamInfo(videoId).relatedItems.toTracks()
    }

    /** Turns a shared link (youtube.com, youtu.be, music.youtube.com) into a Track. */
    suspend fun trackFromUrl(url: String): Track = withContext(Dispatchers.IO) {
        val info = StreamInfo.getInfo(yt, url)
        Track(info.id, info.name, info.uploaderName.cleanArtist(), info.duration, info.thumbnails.best())
    }

    /**
     * Title and channel for a video id from YouTube's public oEmbed endpoint (one small request,
     * no stream extraction). Used when importing a shared playlist. Duration isn't available there.
     */
    suspend fun lookup(videoId: String): Track? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://www.youtube.com/oembed?format=json&url=" +
                java.net.URLEncoder.encode("https://www.youtube.com/watch?v=$videoId", "UTF-8")
            val request = okhttp3.Request.Builder().url(url).header("User-Agent", OkHttpDownloader.USER_AGENT).build()
            OkHttpDownloader.instance.client.newCall(request).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val o = org.json.JSONObject(r.body?.string() ?: return@use null)
                Track(
                    id = videoId,
                    title = o.optString("title").ifBlank { return@use null },
                    artist = o.optString("author_name").removeSuffix(" - Topic"),
                    durationSec = 0,
                    thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                )
            }
        }.getOrNull()
    }

    fun extractUrl(text: String): String? =
        Regex("""https?://(?:www\.|m\.|music\.)?(?:youtube\.com|youtu\.be)/\S+""").find(text)?.value

    /**
     * Picks the audio stream to play.
     * Only progressive HTTP streams are used (no video is ever downloaded).
     * The original-language track wins over dubbed or described tracks.
     */
    fun chooseAudioStream(
        streams: List<AudioStream>,
        quality: AudioQuality,
        codec: CodecPreference,
    ): ChosenStream? {
        val candidates = streams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl && !it.content.isNullOrBlank() }
            .ifEmpty { return null }
            .let { list ->
                val original = list.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
                original.ifEmpty { list }
            }

        fun isOpus(s: AudioStream) = s.codec?.contains("opus", true) == true ||
            s.format?.name?.contains("opus", true) == true || s.format?.suffix == "webm"
        fun kbps(s: AudioStream) = when {
            s.averageBitrate > 0 -> s.averageBitrate
            s.bitrate > 0 -> s.bitrate / 1000
            else -> 0
        }
        fun codecScore(s: AudioStream) = when (codec) {
            CodecPreference.OPUS -> if (isOpus(s)) 1 else 0
            CodecPreference.AAC -> if (!isOpus(s)) 1 else 0
            CodecPreference.ANY -> 0
        }

        val picked = when (quality) {
            // Preferred codec first (if YouTube offers it), then the highest bitrate.
            AudioQuality.BEST -> candidates.maxWithOrNull(compareBy({ codecScore(it) }, { kbps(it) }))
            AudioQuality.BALANCED -> candidates.filter { kbps(it) in 1..135 }
                .maxWithOrNull(compareBy({ codecScore(it) }, { kbps(it) }))
                ?: candidates.minByOrNull { kbps(it) }
            AudioQuality.DATA_SAVER -> candidates.minWithOrNull(
                compareBy<AudioStream>({ kbps(it) }, { -codecScore(it) })
            )
        } ?: return null

        val itag = picked.itagItem
        return ChosenStream(
            url = picked.content,
            codec = if (isOpus(picked)) "Opus" else (picked.codec?.substringBefore('.')?.uppercase()?.replace("MP4A", "AAC") ?: "AAC"),
            container = picked.format?.name ?: "?",
            bitrateKbps = kbps(picked),
            sampleRate = itag?.sampleRate?.takeIf { it > 0 } ?: if (isOpus(picked)) 48000 else 44100,
            channels = itag?.audioChannels?.takeIf { it > 0 } ?: 2,
            contentLength = itag?.contentLength ?: -1,
            itag = picked.itag,
        )
    }

    /**
     * Picks the video-only stream for video mode: the highest resolution at or below [maxHeight],
     * preferring H.264 (hardware-decoded everywhere) over VP9, and VP9 over AV1.
     */
    fun chooseVideoStream(streams: List<VideoStream>, maxHeight: Int): ChosenVideo? {
        val candidates = streams.filter {
            it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl && !it.content.isNullOrBlank() && it.height > 0
        }.ifEmpty { return null }
        fun codecRank(s: VideoStream): Int {
            val c = s.codec.orEmpty().lowercase()
            return when {
                c.startsWith("avc1") -> 2
                c.startsWith("vp9") || c.startsWith("vp09") -> 1
                else -> 0
            }
        }
        val fitting = candidates.filter { it.height <= maxHeight }
            .ifEmpty { candidates.filter { it.height == candidates.minOf { c -> c.height } } }
        val picked = fitting.maxWithOrNull(compareBy({ it.height }, { codecRank(it) }, { it.fps })) ?: return null
        val codec = picked.codec.orEmpty().substringBefore('.').lowercase()
        return ChosenVideo(
            url = picked.content,
            codec = when {
                codec.startsWith("avc") -> "H.264"
                codec.startsWith("vp") -> "VP9"
                codec.startsWith("av01") -> "AV1"
                else -> codec.uppercase().ifEmpty { "?" }
            },
            height = picked.height,
            fps = picked.fps,
            bitrateKbps = picked.bitrate / 1000,
            itag = picked.itag,
        )
    }

    private fun List<InfoItem>.toTracks(): List<Track> = filterIsInstance<StreamInfoItem>()
        .filter { it.streamType != StreamType.LIVE_STREAM && it.streamType != StreamType.AUDIO_LIVE_STREAM }
        .mapNotNull { item ->
            val id = runCatching { yt.streamLHFactory.getId(item.url) }.getOrNull() ?: return@mapNotNull null
            Track(id, item.name, item.uploaderName.cleanArtist(), item.duration, item.thumbnails.best())
        }

    private fun String?.cleanArtist() = orEmpty().removeSuffix(" - Topic")

    /** Largest thumbnail; YouTube Music artwork URLs are upscaled to 544px. */
    fun List<Image>.best(): String? {
        val url = maxByOrNull { it.height * it.width }?.url ?: firstOrNull()?.url ?: return null
        return url.replace(Regex("""=w\d+-h\d+.*$"""), "=w544-h544-l90-rj")
    }
}
