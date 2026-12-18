package com.sonora.music.extractor

import com.sonora.music.data.AudioQuality
import com.sonora.music.data.CodecPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod

class StreamSelectionTest {

    private fun stream(
        itag: Int, kbps: Int, format: MediaFormat,
        type: AudioTrackType? = null,
        delivery: DeliveryMethod = DeliveryMethod.PROGRESSIVE_HTTP,
    ): AudioStream = AudioStream.Builder()
        .setId("$itag-${type ?: "orig"}")
        .setContent("https://rr1.googlevideo.com/videoplayback?itag=$itag&expire=9999999999", true)
        .setMediaFormat(format)
        .setDeliveryMethod(delivery)
        .setAverageBitrate(kbps)
        .setAudioTrackType(type)
        .setItagItem(ItagItem.getItag(itag))
        .build()

    // The audio formats YouTube typically serves for a music video.
    private val typical = listOf(
        stream(249, 50, MediaFormat.WEBMA_OPUS),
        stream(250, 70, MediaFormat.WEBMA_OPUS),
        stream(251, 160, MediaFormat.WEBMA_OPUS),
        stream(139, 48, MediaFormat.M4A),
        stream(140, 128, MediaFormat.M4A),
    )

    private fun pick(list: List<AudioStream>, q: AudioQuality, c: CodecPreference) =
        YouTubeRepository.chooseAudioStream(list, q, c)

    @Test fun bestOpusPicksItag251() {
        val s = pick(typical, AudioQuality.BEST, CodecPreference.OPUS)!!
        assertEquals(251, s.itag)
        assertEquals("Opus", s.codec)
        assertEquals(160, s.bitrateKbps)
        assertEquals(48000, s.sampleRate)
    }

    @Test fun bestAacPicksItag140() {
        assertEquals(140, pick(typical, AudioQuality.BEST, CodecPreference.AAC)!!.itag)
    }

    @Test fun bestAnyPicksHighestBitrate() {
        val with256Aac = typical + stream(141, 256, MediaFormat.M4A)
        assertEquals(141, pick(with256Aac, AudioQuality.BEST, CodecPreference.ANY)!!.itag)
        assertEquals(251, pick(typical, AudioQuality.BEST, CodecPreference.ANY)!!.itag)
    }

    @Test fun preferenceFallsBackWhenCodecMissing() {
        val opusOnly = typical.filter { it.format == MediaFormat.WEBMA_OPUS }
        assertEquals(251, pick(opusOnly, AudioQuality.BEST, CodecPreference.AAC)!!.itag)
    }

    @Test fun balancedStaysUnder135() {
        assertEquals(140, pick(typical, AudioQuality.BALANCED, CodecPreference.AAC)!!.itag)
        assertEquals(250, pick(typical, AudioQuality.BALANCED, CodecPreference.OPUS)!!.itag)
    }

    @Test fun dataSaverPicksLowest() {
        assertEquals(139, pick(typical, AudioQuality.DATA_SAVER, CodecPreference.ANY)!!.itag)
    }

    @Test fun originalTrackBeatsDubbedEvenAtLowerBitrate() {
        val dubbed = stream(251, 160, MediaFormat.WEBMA_OPUS, AudioTrackType.DUBBED)
        val original = stream(140, 128, MediaFormat.M4A, AudioTrackType.ORIGINAL)
        assertEquals(140, pick(listOf(dubbed, original), AudioQuality.BEST, CodecPreference.OPUS)!!.itag)
    }

    @Test fun ignoresNonProgressiveStreams() {
        val dashOnly = listOf(stream(251, 160, MediaFormat.WEBMA_OPUS, delivery = DeliveryMethod.DASH))
        assertNull(pick(dashOnly, AudioQuality.BEST, CodecPreference.OPUS))
    }
}

class VideoSelectionTest {
    private fun video(itag: Int, height: Int, codec: String, fps: Int = 30): org.schabi.newpipe.extractor.stream.VideoStream =
        org.schabi.newpipe.extractor.stream.VideoStream.Builder()
            .setId("v$itag")
            .setContent("https://rr1.googlevideo.com/videoplayback?itag=$itag", true)
            .setMediaFormat(if (codec.startsWith("avc")) MediaFormat.MPEG_4 else MediaFormat.WEBM)
            .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
            .setIsVideoOnly(true)
            .setResolution("${height}p")
            .setItagItem(ItagItem.getItag(itag).apply { this.codec = codec; this.height = height; this.fps = fps })
            .build()

    private val typical = listOf(
        video(160, 144, "avc1.4d400c"), video(134, 360, "avc1.4d401e"), video(243, 360, "vp9"),
        video(136, 720, "avc1.4d401f"), video(247, 720, "vp9"), video(398, 720, "av01.0.05M.08"),
        video(137, 1080, "avc1.640028"), video(248, 1080, "vp9"),
    )

    @Test fun picksH264AtTargetResolution() {
        val v = YouTubeRepository.chooseVideoStream(typical, 720)!!
        assertEquals(136, v.itag)
        assertEquals("H.264", v.codec)
        assertEquals(720, v.height)
    }

    @Test fun neverExceedsTarget() {
        assertEquals(134, YouTubeRepository.chooseVideoStream(typical, 480)!!.itag)
        assertEquals(137, YouTubeRepository.chooseVideoStream(typical, 1080)!!.itag)
    }

    @Test fun fallsBackToVp9WhenNoH264() {
        val noAvc = typical.filterNot { it.codec.startsWith("avc") }
        assertEquals(247, YouTubeRepository.chooseVideoStream(noAvc, 720)!!.itag)
    }

    @Test fun usesLowestWhenNothingFits() {
        val hdOnly = typical.filter { it.height >= 720 }
        assertEquals(720, YouTubeRepository.chooseVideoStream(hdOnly, 360)!!.height)
    }
}
