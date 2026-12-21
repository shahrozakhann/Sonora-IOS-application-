import SwiftUI

struct SettingsView: View {
    @Environment(AppSettings.self) private var settings
    @Environment(PlayerModel.self) private var player
    @Environment(YouTubeAccount.self) private var account
    @Environment(YouTubeLibraryModel.self) private var youtube
    @State private var cacheBytes: Int64 = 0
    @State private var showSignIn = false
    @Environment(DownloadStore.self) private var downloads
    @State private var confirmDeleteDownloads = false

    var body: some View {
        @Bindable var settings = settings
        Form {
            Section {
                Picker("Theme", selection: $settings.appearance) {
                    ForEach(Appearance.allCases) { a in
                        Text(a.label).tag(a)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
            } header: { Text("Appearance") } footer: {
                Text("System follows your iPhone's Dark Mode setting.")
            }

            Section {
                Picker("Quality", selection: $settings.quality) {
                    ForEach(AudioQuality.allCases) { q in
                        VStack(alignment: .leading) {
                            Text(q.label)
                            Text(q.detail).font(.inter(12)).foregroundStyle(.secondary)
                        }
                        .tag(q)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            } header: { Text("Audio quality") }

            Section {
                NavigationLink { EqualizerView() } label: {
                    Label("Equalizer & effects", systemImage: "slider.vertical.3")
                }
                Toggle(isOn: $settings.matchSampleRate) {
                    VStack(alignment: .leading) {
                        Text("Match output sample rate")
                        Text("Ask iOS to run the output at the track's native rate (e.g. 44.1 kHz) to avoid resampling.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
                if let out = player.outputFormat {
                    LabeledContent("Output", value: out)
                }
                if let src = player.sourceFormat {
                    LabeledContent("Decoding", value: src)
                }
            } header: { Text("Hi-res pipeline") } footer: {
                Text("Audio is decoded and processed in 32-bit float with AVAudioEngine, so EQ never truncates to 16-bit.")
            }

            Section {
                if account.isSignedIn {
                    LabeledContent(account.profile?.name ?? "Signed in", value: "Keychain, this device only")
                    Button("Sign out", role: .destructive) { youtube.signOut() }
                } else {
                    Button("Sign in with Google") { showSignIn = true }
                }
            } header: { Text("YouTube account") } footer: {
                Text("Brings your YouTube watch history, liked videos and playlists into Library → YouTube.")
            }

            Section {
                Picker("Video quality", selection: $settings.videoQuality) {
                    ForEach(VideoQuality.allCases) { Text($0.label).tag($0) }
                }
            } header: { Text("Video") } footer: {
                Text("Used when you switch a track to Video or pick \"Play video\". Videos keep playing as audio when you lock the screen or leave the app.")
            }

            Section {
                Toggle(isOn: $settings.sponsorBlock) {
                    VStack(alignment: .leading) {
                        Text("SponsorBlock")
                        Text("Skip sponsor reads, intros, outros and non-music sections (community data from sponsor.ajay.app).")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
                Toggle(isOn: $settings.autoplayRelated) {
                    VStack(alignment: .leading) {
                        Text("Autoplay radio")
                        Text("When the queue ends, continue with YouTube Music radio for the last track.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
            } header: { Text("Playback") }

            Section {
                Toggle(isOn: $settings.autoMood) {
                    VStack(alignment: .leading) {
                        Text("Sort new songs by mood automatically")
                        Text("On Wi-Fi, Sonora listens to part of each new song in your library to find its mood (downloaded songs need no data). You can also sort manually in Library → Moods.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
            } header: { Text("Moods") }

            Section {
                LabeledContent("\(downloads.doneTracks.count) songs saved for offline",
                               value: ByteCountFormatter.string(fromByteCount: downloads.bytesUsed, countStyle: .file))
                Button("Delete all downloads", role: .destructive) { confirmDeleteDownloads = true }
                    .disabled(downloads.list.isEmpty)
            } header: { Text("Downloads") } footer: { Text("Downloads stay inside Sonora and play without internet.") }
                .confirmationDialog("Delete all downloads?", isPresented: $confirmDeleteDownloads, titleVisibility: .visible) {
                    Button("Delete all", role: .destructive) { downloads.removeAll() }
                }

            Section {
                Toggle(isOn: $settings.remoteFallback) {
                    VStack(alignment: .leading) {
                        Text("Fallback extraction server")
                        Text("If on-device extraction breaks after a YouTube change, ask YouTubeKit's server (remote-production.youtubekit.dev). That server sees which video IDs you play.")
                            .font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
            } header: { Text("Reliability") }

            Section {
                LabeledContent("Audio cache", value: ByteCountFormatter.string(fromByteCount: cacheBytes, countStyle: .file))
                Button("Clear audio cache", role: .destructive) {
                    Task {
                        await AudioCache.shared.clear()
                        cacheBytes = await AudioCache.shared.sizeOnDisk()
                    }
                }
            } header: { Text("Storage") } footer: { Text("Played tracks are cached (up to 512 MB) for instant, offline replays.") }

            Section {
                Text("In Audio mode Sonora downloads only the audio of YouTube videos. No ads and no tracking. Signing in to YouTube is optional; favourites and history stay on this iPhone.\n\nAbout \"hi-res\": YouTube serves lossy audio. iOS can decode its AAC streams natively (128 kbps, and 256 kbps for some YouTube Music tracks). Sonora picks the best of those and plays it through a clean float pipeline, but it can't add detail that isn't in the source.")
                    .font(.inter(13)).foregroundStyle(.secondary)
            } header: { Text("About") }
        }
        .navigationTitle("Settings")
        .sheet(isPresented: $showSignIn) {
            SignInView { cookies in youtube.onSignedIn(cookies: cookies) }
        }
        .task { cacheBytes = await AudioCache.shared.sizeOnDisk() }
    }
}
