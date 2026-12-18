package com.sonora.music.data

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import org.json.JSONObject

/** One playable YouTube video, identified by its id. Played as audio only unless video mode is requested. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnailUrl: String?,
) {
    val watchUrl: String get() = "https://www.youtube.com/watch?v=$id"

    /**
     * Audio items use `sonora://ID`; video items `sonora-video://ID` and are played by merging the
     * video-only and audio-only streams (see PlaybackService). Both are resolved lazily to fresh
     * stream URLs by StreamResolver, because YouTube URLs expire after a few hours.
     */
    @OptIn(UnstableApi::class)
    fun toMediaItem(video: Boolean = false): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(if (video) "$VIDEO_SCHEME://$id" else "$SCHEME://$id"))
        .setCustomCacheKey(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(thumbnailUrl?.let(Uri::parse))
                .setExtras(Bundle().apply {
                    putLong(KEY_DURATION, durationSec)
                    putBoolean(KEY_VIDEO, video)
                })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .build()
        )
        .build()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist)
        .put("duration", durationSec).put("thumb", thumbnailUrl ?: "")

    companion object {
        const val SCHEME = "sonora"
        const val VIDEO_SCHEME = "sonora-video"
        private const val KEY_DURATION = "duration_sec"
        private const val KEY_VIDEO = "video"

        /** True if this item should be played with picture. Survives the controller → session hop via metadata extras. */
        fun isVideo(item: MediaItem?): Boolean = item?.mediaMetadata?.extras?.getBoolean(KEY_VIDEO) == true

        fun fromJson(o: JSONObject) = Track(
            id = o.getString("id"),
            title = o.optString("title"),
            artist = o.optString("artist"),
            durationSec = o.optLong("duration"),
            thumbnailUrl = o.optString("thumb").ifBlank { null },
        )

        fun fromMediaItem(item: MediaItem): Track = Track(
            id = item.mediaId,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            durationSec = item.mediaMetadata.extras?.getLong(KEY_DURATION) ?: 0L,
            thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
        )
    }
}

fun formatDuration(totalSec: Long): String {
    if (totalSec <= 0) return "--:--"
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
