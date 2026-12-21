# Sonora: ad-free YouTube player for Android (audio-first, with video)

Sonora plays YouTube and YouTube Music as **audio only**: no ads, background playback with the screen off, and no Google account or tracking.
It is a standalone app built on [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) and is **not** a modified YouTube APK.

## Features

| | |
|---|---|
| **Ad-free & private** | No ad SDKs, no sign-in. Favourites, history and search history stay on the device. |
| **Audio only** | Only the audio stream is downloaded, never video, so it uses much less data. |
| **Background play** | Media notification, lock-screen and Bluetooth/headset controls; pauses when headphones are unplugged. |
| **Best-stream picker** | Chooses the highest-bitrate audio YouTube offers (Opus ~160 kbps / 48 kHz, AAC 128–256 kbps), with a codec preference. Picks the original-language track over dubbed ones. |
| **32-bit float pipeline** | Decodes to float PCM so nothing is truncated to 16-bit before the mixer, which leaves headroom for EQ. |
| **Live format readout** | The player shows the codec, bitrate, sample rate and itag in use, plus the decoder format and the actual output format (bit depth, sample rate). |
| **Equalizer & effects** | Device band EQ with presets, bass boost, virtualizer and loudness gain, plus a shortcut to the system, Dolby or Wavelet equalizer. |
| **SponsorBlock** | Auto-skips sponsor reads, intros, outros and non-music sections. Segments show on the seek bar. Uses the privacy-preserving hash-prefix API. |
| **Radio / autoplay** | When the queue runs out, it continues with related tracks. |
| **Smart cache** | 512 MB LRU audio cache, so replays are instant and work offline. |
| **Share to Sonora** | Share or "Open with" any youtube.com, youtu.be or music.youtube.com link to play its audio. |
| **Video player** | Switch any track between **Audio** and **Video** in the player, or use "Play video" in a track's menu. HD up to 1080p (separate video and audio streams merged), H.264 preferred. Full-screen landscape mode. In the background, video keeps playing as audio and stops downloading the picture. |
| **YouTube account** | Library → YouTube → *Sign in with Google*. Shows your **watch history**, **liked videos** and **playlists**, plus "From your YouTube history" on Home. You sign in on Google's own page; only the session cookies are kept, encrypted with an Android Keystore key, sent only to youtube.com, and deleted on sign-out. |
| **Playlists** | Make your own playlists: ⋮ → *Add to playlist* on any track (or the button in the player), then Library → Playlists to play, shuffle, rename, reorder, remove tracks or download the whole playlist. Saved on the phone. |
| **Dark / light mode** | Settings → Appearance: *Dark* (black + neon, the default), *Light* (white, neon highlights, deep-green text so it stays readable) or *System* (follows the phone). |
| **Share playlists** | Open a playlist and tap **Share** to send it on WhatsApp or any chat. A friend with Sonora copies the message and taps Library → Playlists → **Import shared playlist** (or shares the message to Sonora), checks the songs, then saves or plays it. |
| **Moods** | Your songs sorted by feel: Peaceful, Romantic, Soul, Sad, Drive, Party, Fast. Sonora listens to ~1 minute of each song on the phone (tempo, energy, beat strength, bass, brightness) and reads the title for hints (English, Hindi, Urdu, Punjabi: "lofi", "sufi", "ishq", "remix", "bewafa"…). Library → Moods has a mix per mood (play, shuffle, save as playlist); every playlist gets mood filter chips; Home shows "Your moods". Fix any song with ⋮ → Mood. New songs are sorted automatically on Wi-Fi (downloaded songs anytime). |
| **Downloads** | ⋮ → *Download* on any track, the download button in the player, or *Download all* on a playlist. Audio is saved inside the app and plays with no internet; progress shows in a notification and in Library → Downloads, where you can also delete them. |
| **Queue** | Play next, add to queue, reorder, remove, shuffle, repeat one/all, speed 0.75–2×. |

### A note on "hi-res"
YouTube only serves lossy audio. The ceiling is about 160 kbps Opus (48 kHz) for most videos, and 256 kbps AAC for some YouTube Music tracks.
Sonora gets the best stream available and decodes it cleanly, but no app can make YouTube audio truly lossless or hi-res.

## Design
Black and electric neon-green theme with **Space Grotesk** headings and **Inter** body text (both under the SIL Open Font License; see `licenses/`).
Render the main screens without a phone:
```bash
./gradlew :app:testDebugUnitTest --tests '*DesignScreenshots*' -ProborazziRecord=true   # → app/build/outputs/roborazzi/
```

## Install
Copy `dist/Sonora-1.3.0.apk` to your phone and open it. You'll need to allow "Install unknown apps" for your file manager or browser.
Requires Android 8.0+. The APK is signed with a debug key, so to publish it, sign it with your own keystore.

## Build
Requires JDK 17+ and the Android SDK (platform 35).
```bash
./gradlew assembleRelease        # → app/build/outputs/apk/release/app-release.apk
./gradlew testReleaseUnitTest    # stream-selection tests
```

## Project layout
```
app/src/main/java/com/sonora/music/
├── SonoraApp.kt                 NewPipe + settings init
├── extractor/                   YouTube search, suggestions, stream info, best-audio selection
├── playback/
│   ├── PlaybackService.kt       Media3 ExoPlayer + MediaSession (background, notification, cache)
│   ├── StreamResolver.kt        video id → fresh audio URL, resolved lazily (URLs expire)
│   ├── AudioEffects.kt          EQ / bass / virtualizer / loudness
│   └── SponsorBlock.kt
├── data/                        Track model, settings, favourites/history
└── ui/                          Jetpack Compose screens (Home, Search, Library, Settings, Now Playing, EQ)
```

## When YouTube breaks things
YouTube changes its internals regularly. If search or playback stops working, bump the NewPipeExtractor
version in `app/build.gradle.kts` to the latest release from https://jitpack.io/#TeamNewPipe/NewPipeExtractor and rebuild.

## Legal
Third-party clients like this go against YouTube's Terms of Service. This is for personal use; don't redistribute it under YouTube's branding.
NewPipeExtractor is GPLv3, so if you distribute this app, its source must be GPLv3 as well.
