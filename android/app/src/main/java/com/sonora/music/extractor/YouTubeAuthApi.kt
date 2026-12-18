package com.sonora.music.extractor

import com.sonora.music.data.Track
import com.sonora.music.data.YouTubeAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/**
 * Signed-in requests to YouTube's web API (the same calls youtube.com makes) for your watch history,
 * liked videos and playlists. Credentials are only attached to requests to www.youtube.com.
 */
object YouTubeAuthApi {
    // Matches NewPipeExtractor v0.27.1's hardcoded WEB client.
    private const val CLIENT_VERSION = "2.20260805.01.00"
    private const val ORIGIN = "https://www.youtube.com"

    class NotSignedInException : IOException("Not signed in to YouTube")
    class SessionExpiredException : IOException("Your YouTube sign-in expired. Please sign in again.")

    data class Page(val tracks: List<Track>, val continuation: String?)
    data class Playlist(val id: String, val title: String, val subtitle: String, val thumbnailUrl: String?)

    suspend fun history(continuation: String? = null): Page = browsePage("FEhistory", continuation)
    suspend fun liked(continuation: String? = null): Page = browsePage("VLLL", continuation)
    suspend fun playlist(id: String, continuation: String? = null): Page = browsePage("VL$id", continuation)

    suspend fun playlists(): List<Playlist> {
        val list = parsePlaylists(browse("FEplaylist_aggregation", null))
        return list.ifEmpty { parsePlaylists(browse("FElibrary", null)) }
    }

    suspend fun profile(): YouTubeAccount.Profile? = withContext(Dispatchers.IO) {
        parseProfile(post("account/account_menu", JSONObject()))
    }

    private suspend fun browsePage(browseId: String, continuation: String?): Page =
        parseVideos(browse(browseId, continuation))

    private suspend fun browse(browseId: String, continuation: String?): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject()
        if (continuation != null) body.put("continuation", continuation) else body.put("browseId", browseId)
        val json = post("browse", body)
        if (Json.path(json, "responseContext", "mainAppWebResponseContext", "loggedOut") == true) {
            throw SessionExpiredException()
        }
        json
    }

    private fun post(endpoint: String, body: JSONObject): JSONObject {
        val cookies = YouTubeAccount.cookies() ?: throw NotSignedInException()
        val locale = Locale.getDefault()
        body.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", CLIENT_VERSION)
            .put("hl", locale.language.ifBlank { "en" })
            .put("gl", locale.country.ifBlank { "US" })))
        val request = Request.Builder()
            .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .header("User-Agent", OkHttpDownloader.USER_AGENT)
            .header("Cookie", cookies)
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-Goog-AuthUser", "0")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .apply { authorization(parseCookies(cookies), ORIGIN, System.currentTimeMillis() / 1000)?.let { header("Authorization", it) } }
            .build()
        OkHttpDownloader.instance.client.newCall(request).execute().use { r ->
            if (r.code == 401 || r.code == 403) throw SessionExpiredException()
            if (!r.isSuccessful) throw IOException("YouTube returned HTTP ${r.code}")
            return JSONObject(r.body?.string() ?: "{}")
        }
    }

    // ---- Auth (pure, unit-tested) ----

    fun parseCookies(header: String): Map<String, String> = header.split(";").mapNotNull { part ->
        val i = part.indexOf('=')
        if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim()
    }.toMap()

    /** The SAPISIDHASH Authorization header youtube.com sends: `SAPISIDHASH <ts>_<sha1(ts sid origin)>`, etc. */
    fun authorization(cookies: Map<String, String>, origin: String, nowSec: Long): String? {
        fun hash(sid: String): String = MessageDigest.getInstance("SHA-1")
            .digest("$nowSec $sid $origin".toByteArray()).joinToString("") { "%02x".format(it) }
        val parts = buildList {
            (cookies["SAPISID"] ?: cookies["__Secure-3PAPISID"])?.let { add("SAPISIDHASH ${nowSec}_${hash(it)}") }
            cookies["__Secure-1PAPISID"]?.let { add("SAPISID1PHASH ${nowSec}_${hash(it)}") }
            cookies["__Secure-3PAPISID"]?.let { add("SAPISID3PHASH ${nowSec}_${hash(it)}") }
        }
        return parts.joinToString(" ").ifEmpty { null }
    }

    // ---- Parsing (pure, unit-tested) ----

    private val VIDEO_RENDERERS = setOf(
        "videoRenderer", "compactVideoRenderer", "gridVideoRenderer", "playlistVideoRenderer", "lockupViewModel",
    )
    private val PLAYLIST_RENDERERS = setOf("gridPlaylistRenderer", "playlistRenderer", "lockupViewModel")

    fun parseVideos(json: JSONObject): Page {
        val tracks = Json.collect(json, VIDEO_RENDERERS).mapNotNull { (kind, r) ->
            if (kind == "lockupViewModel") parseLockupVideo(r) else parseVideoRenderer(r)
        }.distinctBy { it.id }
        val token = Json.collect(json, setOf("continuationItemRenderer")).lastOrNull()?.second
            ?.let { Json.path(it, "continuationEndpoint", "continuationCommand", "token") as? String }
        return Page(tracks, token)
    }

    private fun parseVideoRenderer(r: JSONObject): Track? {
        val id = r.optString("videoId").ifBlank { return null }
        val duration = r.optString("lengthSeconds").toLongOrNull()
            ?: Json.text(r.opt("lengthText"))?.let(::parseClock)
            ?: 0L
        return Track(
            id = id,
            title = Json.text(r.opt("title")).orEmpty(),
            artist = (Json.text(r.opt("shortBylineText")) ?: Json.text(r.opt("ownerText")) ?: Json.text(r.opt("longBylineText"))).orEmpty(),
            durationSec = duration,
            thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        )
    }

    private fun parseLockupVideo(r: JSONObject): Track? {
        if (r.optString("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = r.optString("contentId").ifBlank { return null }
        val meta = Json.path(r, "metadata", "lockupMetadataViewModel")
        val artist = Json.path(meta, "metadata", "contentMetadataViewModel", "metadataRows", 0, "metadataParts", 0, "text", "content") as? String
        val duration = Json.collect(r, setOf("thumbnailBadgeViewModel"))
            .firstNotNullOfOrNull { (_, b) -> parseClock(b.optString("text")) } ?: 0L
        return Track(
            id = id,
            title = (Json.path(meta, "title", "content") as? String).orEmpty(),
            artist = artist.orEmpty(),
            durationSec = duration,
            thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
        )
    }

    fun parsePlaylists(json: JSONObject): List<Playlist> = Json.collect(json, PLAYLIST_RENDERERS).mapNotNull { (kind, r) ->
        if (kind == "lockupViewModel") {
            if (r.optString("contentType") != "LOCKUP_CONTENT_TYPE_PLAYLIST") return@mapNotNull null
            val meta = Json.path(r, "metadata", "lockupMetadataViewModel")
            val rows = Json.path(meta, "metadata", "contentMetadataViewModel", "metadataRows") as? JSONArray
            val subtitle = Json.collect(rows ?: JSONArray(), setOf("text")).mapNotNull { it.second.optString("content").ifBlank { null } }
                .joinToString(" • ")
            Playlist(
                id = r.optString("contentId").ifBlank { return@mapNotNull null },
                title = (Json.path(meta, "title", "content") as? String).orEmpty(),
                subtitle = subtitle,
                thumbnailUrl = Json.collect(r, setOf("image")).firstNotNullOfOrNull { (_, img) ->
                    (img.optJSONArray("sources")?.let { Json.path(it, it.length() - 1, "url") } as? String)
                },
            )
        } else {
            val thumbs = (Json.path(r, "thumbnail", "thumbnails") ?: Json.path(r, "thumbnails", 0, "thumbnails")) as? JSONArray
            Playlist(
                id = r.optString("playlistId").ifBlank { return@mapNotNull null },
                title = Json.text(r.opt("title")).orEmpty(),
                subtitle = (Json.text(r.opt("videoCountText")) ?: Json.text(r.opt("videoCountShortText"))).orEmpty(),
                thumbnailUrl = thumbs?.let { Json.path(it, it.length() - 1, "url") as? String },
            )
        }
    }.distinctBy { it.id }

    fun parseProfile(json: JSONObject): YouTubeAccount.Profile? {
        val header = Json.collect(json, setOf("activeAccountHeaderRenderer")).firstOrNull()?.second ?: return null
        val photos = Json.path(header, "accountPhoto", "thumbnails") as? JSONArray
        return YouTubeAccount.Profile(
            name = Json.text(header.opt("accountName")) ?: return null,
            handle = Json.text(header.opt("channelHandle")),
            avatarUrl = photos?.let { Json.path(it, it.length() - 1, "url") as? String },
        )
    }

    /** "3:45" / "1:02:03" → seconds. */
    fun parseClock(text: String): Long? {
        val parts = text.trim().split(":")
        if (parts.isEmpty() || parts.size > 3) return null
        return parts.fold(0L) { acc, p -> acc * 60 + (p.toLongOrNull() ?: return null) }
    }
}

/** Helpers for walking untyped org.json trees. */
internal object Json {
    /** Every object stored under one of [keys], anywhere in the tree, as (key, object), in array order. */
    fun collect(root: Any, keys: Set<String>): List<Pair<String, JSONObject>> {
        val out = mutableListOf<Pair<String, JSONObject>>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> node.keys().forEach { k ->
                    val v = node.opt(k)
                    if (k in keys && v is JSONObject) out += k to v else walk(v)
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(root)
        return out
    }

    /** Follows dictionary keys (String) and array indices (Int). */
    fun path(root: Any?, vararg parts: Any): Any? {
        var cur: Any? = root
        for (p in parts) {
            cur = when {
                p is String && cur is JSONObject -> cur.opt(p)
                p is Int && cur is JSONArray -> if (p in 0 until cur.length()) cur.opt(p) else null
                else -> return null
            }
        }
        return cur
    }

    /** Text of `{simpleText}`, `{runs:[{text}]}` or `{content}`. */
    fun text(node: Any?): String? {
        if (node !is JSONObject) return null
        node.optString("simpleText").ifBlank { null }?.let { return it }
        node.optString("content").ifBlank { null }?.let { return it }
        val runs = node.optJSONArray("runs") ?: return null
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }.ifBlank { null }
    }
}
