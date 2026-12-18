package com.sonora.music.mood

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.sonora.music.data.Track
import com.sonora.music.playback.MediaCaches
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder

/**
 * Sorts songs by mood in the background: reads the first ~1.4 MB of each song (from downloads or
 * the playback cache when available, otherwise from YouTube), decodes ~60 s with the phone's own
 * decoder, measures it ([AudioFeatures]) and saves the result ([MoodStore]).
 */
@OptIn(UnstableApi::class)
object MoodAnalyzer {
    data class Progress(val done: Int, val total: Int, val current: String?)

    /** Bytes read per song: ~60 s of 160 kbps Opus. */
    const val EXCERPT_BYTES = 1_400_000
    private const val TAG = "MoodAnalyzer"

    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val queue = LinkedHashMap<String, Track>()
    private var worker: Job? = null
    private var done = 0

    private val _progress = MutableStateFlow<Progress?>(null)
    /** Non-null while songs are being sorted. */
    val progress: StateFlow<Progress?> = _progress

    fun init(context: Context) { appContext = context.applicationContext }

    /** Songs in [tracks] that still need sorting. */
    fun pending(tracks: List<Track>): List<Track> = tracks.filter { MoodStore.needsAnalysis(it.id) }

    /** True on Wi-Fi or another unmetered network. */
    fun onUnmeteredNetwork(): Boolean = runCatching {
        val cm = appContext.getSystemService(ConnectivityManager::class.java)
        cm.activeNetwork != null && !cm.isActiveNetworkMetered
    }.getOrDefault(false)

    /** Queues songs for sorting (already-sorted ones are skipped) and starts the worker. */
    fun analyze(tracks: List<Track>) {
        val fresh = pending(tracks).filter { it.id !in queue }
        if (fresh.isEmpty()) return
        fresh.forEach { queue[it.id] = it }
        if (worker?.isActive != true) {
            done = 0
            worker = scope.launch { drain() }
        }
        publish(null)
    }

    private suspend fun drain() {
        while (queue.isNotEmpty()) {
            val batch = queue.values.take(2).toList()
            batch.forEach { publish(it.title) }
            batch.map { track ->
                scope.async {
                    val features = withContext(Dispatchers.IO) { runCatching { analyzeOne(track) } }
                    features.onSuccess { MoodStore.setFeatures(track.id, it) }
                        .onFailure { e -> Log.w(TAG, "Couldn't analyse ${track.id}: ${e.message}"); MoodStore.markFailed(track.id) }
                    queue.remove(track.id)
                    done++
                }
            }.awaitAll()
        }
        _progress.value = null
    }

    private fun publish(current: String?) {
        _progress.value = Progress(done, done + queue.size, current ?: _progress.value?.current)
    }

    private fun analyzeOne(track: Track): Features {
        val file = File(appContext.cacheDir, "mood-${track.id}.part")
        try {
            fetchExcerpt(track.id, file)
            val (mono, rate) = decodeMono(file, maxSeconds = 65.0)
            // Skip the intro: analyse from ~20 s in when there is enough audio.
            val skip = (minOf(20.0, mono.size / rate / 3.0) * rate).toInt()
            val excerpt = mono.copyOfRange(skip, mono.size)
            return AudioFeatures.analyze(excerpt, rate)
        } finally {
            file.delete()
        }
    }

    /** Reads the start of the audio through the player's cache chain (downloads → cache → network). */
    private fun fetchExcerpt(id: String, file: File) {
        val source = MediaCaches.playbackFactory(appContext).createDataSource()
        try {
            source.open(DataSpec.Builder().setUri(Uri.parse("${Track.SCHEME}://$id")).setKey(id).build())
            val buffer = ByteArray(64 * 1024)
            var total = 0
            FileOutputStream(file).use { out ->
                while (total < EXCERPT_BYTES) {
                    val n = source.read(buffer, 0, buffer.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    out.write(buffer, 0, n)
                    total += n
                }
            }
        } finally {
            runCatching { source.close() }
        }
    }

    /**
     * Decodes up to [maxSeconds] with MediaCodec into mono samples, downsampled on the fly to about
     * [AudioFeatures.TARGET_RATE]. The excerpt is truncated, so decoding simply stops where the data ends.
     */
    private fun decodeMono(file: File, maxSeconds: Double): Pair<FloatArray, Int> {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.path)
        val trackIndex = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("no audio track")
        extractor.selectTrack(trackIndex)
        val format = extractor.getTrackFormat(trackIndex)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()

        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floatPcm = false
        var factor = maxOf(1, sampleRate / AudioFeatures.TARGET_RATE)
        val out = FloatList()
        var acc = 0f
        var accCount = 0
        val endUs = (maxSeconds * 1_000_000).toLong()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buf = codec.getInputBuffer(inIndex)!!
                        val size = runCatching { extractor.readSampleData(buf, 0) }.getOrDefault(-1)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = of.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        factor = maxOf(1, sampleRate / AudioFeatures.TARGET_RATE)
                    }
                    outIndex >= 0 -> {
                        if (info.size > 0) {
                            val buf = codec.getOutputBuffer(outIndex)!!.order(ByteOrder.nativeOrder())
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val frames = info.size / ((if (floatPcm) 4 else 2) * channels)
                            repeat(frames) {
                                var sum = 0f
                                repeat(channels) { sum += if (floatPcm) buf.getFloat() else buf.getShort() / 32768f }
                                acc += sum / channels
                                if (++accCount == factor) { out.add(acc / factor); acc = 0f; accCount = 0 }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }
        return out.toArray() to sampleRate / factor
    }

    /** Growable float array without boxing. */
    private class FloatList {
        private var data = FloatArray(1 shl 16)
        var size = 0
            private set
        fun add(v: Float) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = v
        }
        fun toArray(): FloatArray = data.copyOf(size)
    }
}
