package com.sonora.music.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.sonora.music.data.Settings
import com.sonora.music.data.Track
import com.sonora.music.extractor.OkHttpDownloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File

/**
 * App-wide media storage, shared by the player and the downloader:
 *  - stream cache: recently played audio, 512 MB, least-recently-used evicted
 *  - download cache: tracks you chose to download, never evicted
 * Both are keyed by video id, so a downloaded track plays from disk with no network.
 */
@OptIn(UnstableApi::class)
object MediaCaches {
    private const val STREAM_CACHE_BYTES = 512L * 1024 * 1024

    @Volatile private var database: StandaloneDatabaseProvider? = null
    @Volatile private var stream: SimpleCache? = null
    @Volatile private var downloads: SimpleCache? = null

    @Synchronized
    fun database(context: Context): StandaloneDatabaseProvider =
        database ?: StandaloneDatabaseProvider(context.applicationContext).also { database = it }

    @Synchronized
    fun streamCache(context: Context): SimpleCache = stream ?: SimpleCache(
        File(context.cacheDir, "audio"), LeastRecentlyUsedCacheEvictor(STREAM_CACHE_BYTES), database(context),
    ).also { stream = it }

    @Synchronized
    fun downloadCache(context: Context): SimpleCache = downloads ?: SimpleCache(
        File(context.filesDir, "downloads"), NoOpCacheEvictor(), database(context),
    ).also { downloads = it }

    /** Network source: `sonora://ID` / `sonora-video://ID` → fresh googlevideo URL → OkHttp. */
    fun resolvingFactory(): DataSource.Factory {
        val http = OkHttpDataSource.Factory(OkHttpDownloader.instance.client)
        return ResolvingDataSource.Factory(http) { spec: DataSpec ->
            val id = spec.uri.host ?: return@Factory spec
            val url = when (spec.uri.scheme) {
                Track.SCHEME -> StreamResolver.resolveAudio(id).url
                Track.VIDEO_SCHEME -> StreamResolver.resolveVideo(
                    id, spec.uri.getQueryParameter("h")?.toIntOrNull() ?: Settings.videoQuality.value.height,
                ).url
                else -> return@Factory spec
            }
            val userAgent = if (YoutubeParsingHelper.isVisionOsStreamingUrl(url))
                YoutubeParsingHelper.getVisionOsUserAgent(null)
            else OkHttpDownloader.USER_AGENT
            spec.buildUpon()
                .setUri(url)
                .setHttpRequestHeaders(
                    spec.httpRequestHeaders + mapOf(
                        "User-Agent" to userAgent,
                        "Origin" to "https://www.youtube.com",
                        "Referer" to "https://www.youtube.com/",
                    )
                )
                .build()
        }
    }

    /** Player source: downloads (read-only) → stream cache → network. */
    fun playbackFactory(context: Context): DataSource.Factory {
        val streamCached = CacheDataSource.Factory()
            .setCache(streamCache(context))
            .setUpstreamDataSourceFactory(resolvingFactory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return CacheDataSource.Factory()
            .setCache(downloadCache(context))
            .setUpstreamDataSourceFactory(streamCached)
            .setCacheWriteDataSinkFactory(null) // only the downloader writes here
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}
