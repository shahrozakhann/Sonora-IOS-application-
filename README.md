# Sonora: ad-free YouTube player for Android and iOS (audio-first, with video)

Sonora plays YouTube and YouTube Music as **audio**, or as **video** when you switch it on: no ads, background playback with the screen locked, no Google account needed (signing in is optional) and no tracking.
It's a standalone app, not a modified YouTube app.

| | Android (`android/`) | iOS (`ios/`) |
|---|---|---|
| Language / UI | Kotlin, Jetpack Compose | Swift, SwiftUI (iOS 17+) |
| YouTube access | NewPipeExtractor | YouTubeKit (streams) + own InnerTube client (search, radio) |
| Audio engine | Media3 ExoPlayer, 32-bit float output | AVAudioEngine, 32-bit float throughout |
| Best stream | Opus ~160 kbps / 48 kHz, or AAC up to 256 kbps | AAC 128 kbps (256 kbps when offered); iOS can't decode YouTube's WebM/Opus |
| Equalizer | Device EQ bands + presets, bass boost, virtualizer, loudness gain | 10-band EQ (±12 dB) + 12 presets, pre-gain, auto headroom, peak limiter |
| Background, lock screen, headset controls | ✅ | ✅ |
| SponsorBlock (skip intros, sponsors, non-music) | ✅ | ✅ |
| Autoplay radio when the queue ends | ✅ | ✅ (YouTube Music radio) |
| Offline cache of played tracks | 512 MB | 512 MB |
| Open YouTube links | Share sheet / "Open with" | Paste button, typing a link in Search, `sonora://play?v=ID` |
| Live format readout (codec, bitrate, sample rate, output) | ✅ | ✅ |
| Video player (up to 1080p, full screen, keeps playing as audio in background) | ✅ ExoPlayer | ✅ AVPlayer (HLS), plus picture-in-picture and AirPlay |
| Your own playlists | ✅ | ✅ |
| Share a whole playlist with another Sonora user | ✅ Share button, then the friend taps *Import* or shares the message to Sonora | ✅ Share button, then the friend taps *Paste* on Playlists |
| Mood sorting (Peaceful, Romantic, Soul, Sad, Drive, Party, Fast) | ✅ on-device audio analysis + title hints | ✅ same analysis, ported to Swift |
| Offline downloads | ✅ (saved inside the app) | ✅ (saved inside the app, not backed up) |
| Look | black + neon green, Space Grotesk / Inter | same |
| Dark mode / light mode | ✅ Settings → Appearance: System, Dark or Light | ✅ same |
| YouTube sign-in: watch history, liked videos, playlists | ✅ session encrypted with Android Keystore | ✅ session in the iOS Keychain (this device only) |

**About "hi-res":** YouTube only serves lossy audio. Sonora picks the best stream available and decodes it through a clean float pipeline,
but it can't make YouTube audio lossless.

## Download links
Run **Actions → Release** (or push a tag such as `v1.4.0`). GitHub builds the iPhone app and publishes it at
`https://github.com/<you>/<repo>/releases/latest` as `Sonora-iPhone-unsigned.ipa` (install with Sideloadly or AltStore).
Without a tag, the release is named after `CFBundleShortVersionString` in `ios/project.yml`.
The Android APK is built by the **Android** workflow (artifact on each run) or locally with `./gradlew assembleRelease`.

## Sharing a playlist
Open one of your playlists and tap **Share**. Sonora writes a message with the playlist name, the first songs, and
YouTube links that hold the whole list (50 songs per link; bigger playlists get "Part 1, Part 2…" links). Send it on
WhatsApp or any chat. Your friend copies the message and taps **Import shared playlist** in Library → Playlists
(on Android they can also share the message straight to Sonora). Sonora shows the songs and lets them save the
playlist or play it. No account or server is involved, and someone without Sonora can open the links on YouTube.

## Android
See [`android/README.md`](android/README.md). In short: install `android/dist/Sonora-1.3.0.apk`, or build it with `cd android && ./gradlew assembleRelease`.

## iOS
Apple only lets you install apps that are signed, so there's no simple APK-style file. Choose one of these:

**A. With a Mac (Xcode 16+)**
```bash
brew install xcodegen
```
```bash
cd ios && xcodegen generate && open Sonora.xcodeproj
```
In Xcode, select the **Sonora** target → *Signing & Capabilities*, then pick your Apple ID team (and change the bundle ID if Xcode asks).
Connect your iPhone, enable Developer Mode on it, and press Run.
With a free Apple ID the app stops opening after 7 days until you run it again from Xcode. A paid developer account lasts a year.

**B. Without a Mac**
Push this repo to GitHub. The **iOS** workflow builds `Sonora-unsigned.ipa`; download it from the run's *Artifacts*.
Install it with [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io), which sign it with your Apple ID. The same 7-day limit applies with a free ID.

It can't go on the App Store: Apple rejects apps that download YouTube content.

### iOS project layout
```
ios/
├── project.yml                  XcodeGen spec (generates Sonora.xcodeproj)
├── Sonora/
│   ├── App/SonoraApp.swift
│   ├── App/Theme.swift          neon colors, Space Grotesk / Inter, bar styling
│   ├── Fonts/                   Space Grotesk + Inter (SIL Open Font License)
│   ├── Models/                  Track, settings, favourites/history, playlists, downloads
│   ├── Mood/                    audio analysis, mood rules, mood store, background sorter
│   ├── Services/
│   │   ├── InnerTube.swift      search, suggestions, YouTube Music radio
│   │   ├── StreamService.swift  YouTubeKit → best AAC audio-only stream
│   │   ├── AudioCache.swift     ranged download + 512 MB LRU cache
│   │   ├── VideoStreamService.swift  HLS → merged H.264+AAC → combined-stream fallbacks
│   │   ├── YouTubeAuthAPI.swift      signed-in history, liked videos, playlists
│   │   └── SponsorBlock.swift
│   ├── Playback/
│   │   ├── VideoEngine.swift    AVPlayer for video mode (background audio, PiP, AirPlay)
│   │   ├── AudioEngine.swift    AVAudioEngine: player → speed → 10-band EQ → limiter
│   │   ├── PlayerModel.swift    queue, background audio, lock screen, radio, SponsorBlock
│   │   └── EQSettings.swift
│   └── Views/                   Home, Search, Library (playlists, moods, downloads), Settings, Now Playing, Queue, Equalizer
└── SonoraTests/                 moods, playlists, stream/video selection, InnerTube + signed-in parsing, auth header, links, SponsorBlock
```

## When YouTube breaks things
- **Android:** bump NewPipeExtractor in `android/app/build.gradle.kts`.
- **iOS:** bump YouTubeKit in `ios/project.yml`. If search breaks, update the client versions at the top of `InnerTube.swift`
  (NewPipeExtractor's `ClientsConstants` has current values). Turning on Settings → *Fallback extraction server* also keeps playback
  working while YouTubeKit catches up.

## Legal
Third-party YouTube clients go against YouTube's Terms of Service. This is for personal use.
The Android app uses NewPipeExtractor (GPLv3), so if you distribute it, its source must be GPLv3 too. YouTubeKit is MIT-licensed.
