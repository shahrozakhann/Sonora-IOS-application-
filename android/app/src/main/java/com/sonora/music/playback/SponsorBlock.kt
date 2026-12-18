package com.sonora.music.playback

import com.sonora.music.extractor.OkHttpDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import java.security.MessageDigest

/**
 * Community-sourced segments (sponsor reads, intros, non-music talking) from the SponsorBlock API.
 * Uses the hash-prefix endpoint so the server never learns which video is playing.
 */
object SponsorBlock {
    data class Segment(val startSec: Double, val endSec: Double, val category: String)

    private val categories = listOf("music_offtopic", "sponsor", "selfpromo", "interaction", "intro", "outro")

    suspend fun segments(videoId: String): List<Segment> = withContext(Dispatchers.IO) {
        runCatching {
            val prefix = MessageDigest.getInstance("SHA-256")
                .digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }.take(4)
            val url = "https://sponsor.ajay.app/api/skipSegments/$prefix".toHttpUrl().newBuilder()
                .addQueryParameter("categories", JSONArray(categories).toString())
                .build()
            OkHttpDownloader.instance.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val all = JSONArray(r.body?.string() ?: "[]")
                (0 until all.length()).map { all.getJSONObject(it) }
                    .firstOrNull { it.optString("videoID") == videoId }
                    ?.optJSONArray("segments")
                    ?.let { segs ->
                        (0 until segs.length()).map { segs.getJSONObject(it) }.mapNotNull { s ->
                            val range = s.optJSONArray("segment") ?: return@mapNotNull null
                            Segment(range.getDouble(0), range.getDouble(1), s.optString("category"))
                        }
                    }
                    .orEmpty()
                    .filter { it.endSec - it.startSec >= 1.0 }
                    .sortedBy { it.startSec }
            }
        }.getOrDefault(emptyList())
    }
}
