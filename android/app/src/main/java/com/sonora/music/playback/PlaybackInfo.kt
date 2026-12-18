package com.sonora.music.playback

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Live audio-pipeline facts published by the service for the UI (same process). */
object PlaybackInfo {
    /** What the decoder produces, e.g. "audio/opus · 48 kHz · 2 ch". */
    val decoderFormat = MutableStateFlow<String?>(null)
    /** What reaches the Android audio sink, e.g. "32-bit float PCM · 48 kHz". */
    val outputFormat = MutableStateFlow<String?>(null)
    /** SponsorBlock segments for the current track (drawn on the seek bar). */
    val segments = MutableStateFlow<List<SponsorBlock.Segment>>(emptyList())
    /** One-off messages: errors, "skipped intro", etc. */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
}
