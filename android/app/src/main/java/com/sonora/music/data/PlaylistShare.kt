package com.sonora.music.data

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Playlist sharing without a server. A shared playlist is a normal message with YouTube
 * "watch_videos" links (up to 50 video ids each) plus a `sonora=<name>` tag:
 *
 *   https://www.youtube.com/watch_videos?video_ids=ID1,ID2,…&sonora=Gym
 *
 * Sonora reads the ids (and name) back from the message and fetches each song's details. Anyone
 * without Sonora can still tap the link: YouTube plays it as a playlist. Same format on iOS.
 */
object PlaylistShare {
    const val MAX_PER_LINK = 50
    private const val DEFAULT_NAME = "Shared playlist"
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val SHARE_LINK = Regex("""https?://(?:www\.|m\.)?youtube\.com/watch_videos\?\S+""")
    private val SINGLE_LINK = Regex("""(?:youtube\.com/(?:watch\?(?:\S*?&)?v=|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})""")

    data class Shared(val name: String, val ids: List<String>)

    /** One link per 50 songs. */
    fun links(name: String, ids: List<String>): List<String> =
        ids.distinct().chunked(MAX_PER_LINK).map { chunk ->
            "https://www.youtube.com/watch_videos?video_ids=${chunk.joinToString(",")}&sonora=${encode(name)}"
        }

    /** The text that goes into the share sheet. */
    fun message(name: String, tracks: List<Track>): String = buildString {
        appendLine("🎵 “$name” · ${tracks.size} song${if (tracks.size == 1) "" else "s"} · shared from Sonora")
        tracks.take(10).forEachIndexed { i, t ->
            appendLine("${i + 1}. ${t.title}" + if (t.artist.isNotBlank()) " — ${t.artist}" else "")
        }
        if (tracks.size > 10) appendLine("…and ${tracks.size - 10} more")
        appendLine()
        val all = links(name, tracks.map { it.id })
        all.forEachIndexed { i, link -> appendLine(if (all.size == 1) link else "Part ${i + 1}: $link") }
        appendLine()
        append("Have Sonora? Copy this message, then Library → Playlists → Import shared playlist. No Sonora? The link plays on YouTube.")
    }

    /**
     * Finds a shared playlist in any text: Sonora share links (all parts merged, in order), or else
     * a list of two or more ordinary YouTube links. A single ordinary link is not a playlist (null).
     */
    fun parse(text: String): Shared? {
        var name: String? = null
        val ids = LinkedHashSet<String>()
        for (match in SHARE_LINK.findAll(text)) {
            val query = match.value.trimEnd('.', ',', ')', '!', '?', '"', '\'', '”').substringAfter('?').substringBefore('#')
            for (pair in query.split('&')) {
                val key = pair.substringBefore('=')
                val value = decode(pair.substringAfter('=', ""))
                when (key) {
                    "video_ids" -> value.split(',').map { it.trim() }.filter { VIDEO_ID.matches(it) }.forEach { ids += it }
                    "sonora" -> if (name == null) name = value.trim().takeIf { it.isNotEmpty() }?.take(80)
                }
            }
        }
        if (ids.isEmpty()) {
            SINGLE_LINK.findAll(text).forEach { ids += it.groupValues[1] }
            if (ids.size < 2) return null
        }
        return Shared(name ?: DEFAULT_NAME, ids.toList())
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
