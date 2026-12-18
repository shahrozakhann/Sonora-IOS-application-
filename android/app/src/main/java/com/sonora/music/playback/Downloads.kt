package com.sonora.music.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.sonora.music.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.Executors

/** A track's download, for the UI. */
data class DownloadInfo(val track: Track, val state: State, val percent: Float) {
    enum class State { QUEUED, DOWNLOADING, DONE, FAILED }
}

/**
 * Offline downloads. Audio is saved inside the app (Media3 DownloadManager, into
 * MediaCaches.downloadCache) and played from there with no network. Downloads continue in the
 * background with a progress notification (SonoraDownloadService).
 */
@OptIn(UnstableApi::class)
object Downloads {
    private lateinit var appContext: Context
    lateinit var manager: DownloadManager
        private set

    private val _items = MutableStateFlow<Map<String, DownloadInfo>>(emptyMap())
    /** Every download (queued, running, finished or failed), keyed by video id. */
    val items: StateFlow<Map<String, DownloadInfo>> = _items

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var progressJob: Job? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        manager = DownloadManager(
            appContext,
            MediaCaches.database(appContext),
            MediaCaches.downloadCache(appContext),
            MediaCaches.resolvingFactory(),
            Executors.newFixedThreadPool(2),
        ).apply {
            maxParallelDownloads = 2
            addListener(object : DownloadManager.Listener {
                override fun onInitialized(downloadManager: DownloadManager) = refresh()
                override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
                    refresh()
                    if (download.state == Download.STATE_DOWNLOADING) watchProgress()
                }
                override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) = refresh()
            })
        }
    }

    fun download(track: Track) {
        if (_items.value[track.id]?.state.let { it == DownloadInfo.State.DONE || it == DownloadInfo.State.DOWNLOADING }) return
        val request = DownloadRequest.Builder(track.id, Uri.parse("${Track.SCHEME}://${track.id}"))
            .setCustomCacheKey(track.id) // same key the player reads
            .setData(track.toJson().toString().toByteArray())
            .build()
        DownloadService.sendAddDownload(appContext, SonoraDownloadService::class.java, request, false)
    }

    fun downloadAll(tracks: List<Track>) = tracks.forEach(::download)

    fun remove(id: String) {
        DownloadService.sendRemoveDownload(appContext, SonoraDownloadService::class.java, id, false)
    }

    fun removeAll() {
        DownloadService.sendRemoveAllDownloads(appContext, SonoraDownloadService::class.java, false)
    }

    /** Bytes used by downloads. */
    fun bytesUsed(): Long = runCatching { MediaCaches.downloadCache(appContext).cacheSpace }.getOrDefault(0L)

    private fun refresh() {
        val map = LinkedHashMap<String, DownloadInfo>()
        runCatching {
            manager.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    val d = cursor.download
                    map[d.request.id] = d.toInfo() ?: continue
                }
            }
        }
        // currentDownloads has fresher progress than the index.
        manager.currentDownloads.forEach { d -> d.toInfo()?.let { map[d.request.id] = it } }
        _items.value = map.entries.sortedByDescending { (_, v) -> v.state == DownloadInfo.State.DOWNLOADING }
            .associate { it.key to it.value }
    }

    private fun Download.toInfo(): DownloadInfo? {
        val track = runCatching { Track.fromJson(JSONObject(String(request.data))) }.getOrNull() ?: return null
        val state = when (state) {
            Download.STATE_COMPLETED -> DownloadInfo.State.DONE
            Download.STATE_DOWNLOADING -> DownloadInfo.State.DOWNLOADING
            Download.STATE_FAILED -> DownloadInfo.State.FAILED
            Download.STATE_REMOVING -> return null
            else -> DownloadInfo.State.QUEUED
        }
        val percent = if (state == DownloadInfo.State.DONE) 100f else percentDownloaded.coerceAtLeast(0f)
        return DownloadInfo(track, state, percent)
    }

    /** The manager reports state changes, not progress, so poll while something is downloading. */
    private fun watchProgress() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive && manager.currentDownloads.any { it.state == Download.STATE_DOWNLOADING }) {
                refresh()
                delay(500)
            }
            refresh()
        }
    }
}
