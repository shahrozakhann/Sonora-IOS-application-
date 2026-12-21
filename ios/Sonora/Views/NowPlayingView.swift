import SwiftUI

struct NowPlayingView: View {
    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(Sheets.self) private var sheets
    @Environment(DownloadStore.self) private var downloads
    @Environment(\.dismiss) private var dismiss
    @State private var scrubbing = false
    @State private var scrubValue: Double = 0
    @State private var showQueue = false
    @State private var showEQ = false
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    var body: some View {
        content
            // Video may turn sideways; everything else stays portrait.
            .onAppear { OrientationLock.allowLandscape(player.isVideo) }
            .onChange(of: player.isVideo) { OrientationLock.allowLandscape(player.isVideo) }
            .onDisappear { OrientationLock.allowLandscape(false) }
            .sonoraSheets(active: true)
    }

    @ViewBuilder private var content: some View {
        if let track = player.current {
          if player.isVideo, verticalSizeClass == .compact {
            // Phone turned sideways: video fills the screen.
            VideoPlayerView(player: player.videoPlayer)
                .ignoresSafeArea()
                .background(Color.black)
          } else {
            VStack(spacing: 0) {
                Capsule().fill(.secondary).frame(width: 40, height: 5).padding(.top, 8)
                HStack {
                    Button { dismiss() } label: { Image(systemName: "chevron.down").font(.grotesk(20)) }
                    Spacer()
                    Picker("Mode", selection: Binding(get: { player.isVideo }, set: { player.setVideoMode($0) })) {
                        Text("Audio").tag(false)
                        Text("Video").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .frame(width: 180)
                    Spacer()
                    Button { showEQ = true } label: { Image(systemName: "slider.vertical.3").font(.grotesk(20)) }
                }
                .padding(.horizontal, 24)
                .padding(.vertical, 12)

                Spacer(minLength: 8)
                if player.isVideo {
                    ZStack {
                        Color.black
                        VideoPlayerView(player: player.videoPlayer)
                        if player.isLoading { ProgressView().tint(.white) }
                    }
                    .aspectRatio(16 / 9, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .padding(.horizontal, 16)
                } else {
                    ArtworkView(url: track.thumbnailURL, size: 320, cornerRadius: 20)
                        .shadow(color: .black.opacity(0.5), radius: 24, y: 12)
                        .scaleEffect(player.isPlaying ? 1 : 0.92)
                        .animation(.spring(duration: 0.4), value: player.isPlaying)
                }
                Spacer(minLength: 8)

                VStack(spacing: 16) {
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(track.title).font(.grotesk(24, bold: true)).lineLimit(2)
                            Text(track.artist).font(.inter(17)).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer()
                        Button { player.toggleFavorite() } label: {
                            Image(systemName: library.isFavorite(track) ? "heart.fill" : "heart").font(.grotesk(22))
                        }
                    }

                    QualityBadge(info: player.streamInfo, source: player.sourceFormat, output: player.outputFormat,
                                 loading: player.isLoading, progress: player.loadProgress,
                                 video: player.isVideo ? (player.videoSource ?? "") : nil)

                    seekBar
                    controls
                    bottomRow
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 16)
            }
            .background(
                LinearGradient(colors: [Color.accentColor.opacity(0.35), Color.ink, Color.ink],
                               startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
            )
            .sheet(isPresented: $showQueue) { QueueView() }
            .sheet(isPresented: $showEQ) { NavigationStack { EqualizerView() } }
          }
        } else {
            Color.clear.onAppear { dismiss() }
        }
    }

    private var seekBar: some View {
        let duration = max(player.duration, 1)
        let value = scrubbing ? scrubValue : player.position
        return VStack(spacing: 4) {
            ZStack {
                // SponsorBlock segments
                GeometryReader { geo in
                    ForEach(player.segments, id: \.self) { s in
                        Capsule().fill(Color.sonoraTeal.opacity(0.85))
                            .frame(width: max(2, geo.size.width * (s.end - s.start) / duration), height: 4)
                            .offset(x: geo.size.width * s.start / duration)
                    }
                }
                .frame(height: 4)
                .padding(.top, 22)
                Slider(value: Binding(get: { value }, set: { scrubValue = $0 }), in: 0...duration, onEditingChanged: { editing in
                    if editing { scrubValue = player.position } else { player.seek(to: scrubValue) }
                    scrubbing = editing
                })
                .disabled(player.isLoading)
            }
            HStack {
                Text(formatDuration(value)).monospacedDigit()
                Spacer()
                Text("-" + formatDuration(max(0, player.duration - value))).monospacedDigit()
            }
            .font(.inter(12))
            .foregroundStyle(.secondary)
        }
    }

    private var controls: some View {
        HStack {
            Button { player.toggleShuffle() } label: {
                Image(systemName: "shuffle").foregroundStyle(player.shuffle ? Color.accentColor : Color.secondary)
            }
            Spacer()
            Button { player.previous() } label: { Image(systemName: "backward.fill").font(.grotesk(28)) }
            Spacer()
            Button { player.togglePlayPause() } label: {
                ZStack {
                    Circle().fill(Color.neonFill).frame(width: 76, height: 76)
                        .shadow(color: Color.neonFill.opacity(0.45), radius: 16)
                    if player.isLoading { ProgressView().tint(.black) }
                    else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.grotesk(34, bold: true)).foregroundStyle(.black) }
                }
            }
            Spacer()
            Button { player.next() } label: { Image(systemName: "forward.fill").font(.grotesk(28)) }
            Spacer()
            Button { player.cycleRepeat() } label: {
                Image(systemName: player.repeatMode == .one ? "repeat.1" : "repeat")
                    .foregroundStyle(player.repeatMode == .off ? Color.secondary : Color.accentColor)
            }
        }
        .foregroundStyle(.primary)
        .font(.grotesk(20))
    }

    private var bottomRow: some View {
        HStack {
            Menu {
                ForEach([0.75, 1.0, 1.25, 1.5, 2.0], id: \.self) { s in
                    Button { player.speed = Float(s) } label: {
                        if Float(s) == player.speed { Label("\(s, specifier: "%g")×", systemImage: "checkmark") }
                        else { Text("\(s, specifier: "%g")×") }
                    }
                }
            } label: {
                Label("\(Double(player.speed), specifier: "%g")×", systemImage: "gauge.with.dots.needle.33percent")
            }
            Spacer()
            Button { if let t = player.current { sheets.addToPlaylist = t } } label: { Image(systemName: "text.badge.plus") }
                .accessibilityLabel("Add to playlist")
            Spacer()
            Button {
                guard let t = player.current else { return }
                switch downloads.state(t.id)?.state {
                case .done?: player.message = "Saved for offline. Manage it in Library → Downloads"
                case .downloading?, .queued?: player.message = "Downloading… \(Int((downloads.state(t.id)?.progress ?? 0) * 100))%"
                default: downloads.download(t); player.message = "Downloading “\(t.title)”"
                }
            } label: {
                switch player.current.flatMap({ downloads.state($0.id)?.state }) {
                case .done?: Image(systemName: "arrow.down.circle.fill").foregroundStyle(Color.neon)
                case .downloading?, .queued?: ProgressView().tint(.neon)
                default: Image(systemName: "arrow.down.circle")
                }
            }
            .accessibilityLabel("Download")
            Spacer()
            ShareLink(item: player.current?.watchURL ?? URL(string: "https://youtube.com")!) {
                Image(systemName: "square.and.arrow.up")
            }
            Spacer()
            Button { showQueue = true } label: {
                Label("Up next (\(player.upNextCount))", systemImage: "list.bullet")
            }
        }
        .font(.inter(15))
        .foregroundStyle(.secondary)
    }
}

/// Codec / bitrate / itag of the stream, what the engine decodes to, and where it's going.
struct QualityBadge: View {
    let info: StreamInfo?
    let source: String?
    let output: String?
    let loading: Bool
    let progress: Double
    /// Non-nil in video mode: how the video is streamed ("" while it's still being found).
    var video: String? = nil

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: video == nil ? "waveform" : "play.rectangle").foregroundStyle(Color.sonoraTeal)
            VStack(alignment: .leading, spacing: 2) {
                if let video {
                    Text(video.isEmpty ? "Finding the best video stream…" : "Video · \(video)").font(.inter(12, .semibold))
                    Text("Picture-in-picture and AirPlay are in the video's controls. The equalizer applies in Audio mode.")
                        .font(.inter(11)).foregroundStyle(.secondary)
                } else if let info {
                    Text("\(info.codec) · \(info.bitrateKbps) kbps · itag \(info.itag)").font(.inter(12, .semibold))
                } else if loading {
                    Text(progress > 0 ? "Buffering \(Int(progress * 100))%" : "Finding the best audio stream…")
                        .font(.inter(12, .semibold))
                }
                if video == nil, let source { Text("Decoded: \(source)").font(.inter(11)).foregroundStyle(.secondary) }
                if let output { Text("Output: \(output)").font(.inter(11)).foregroundStyle(.secondary) }
            }
            Spacer(minLength: 0)
        }
        .padding(12)
        .background(Color.primary.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
    }
}

struct QueueView: View {
    @Environment(PlayerModel.self) private var player
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(Array(player.queue.enumerated()), id: \.offset) { i, t in
                    TrackRow(track: t, isCurrent: i == player.index) { player.skip(to: i) }
                        .deleteDisabled(i == player.index)
                }
                .onDelete { player.removeFromQueue(at: $0) }
                .onMove { player.moveInQueue(from: $0, to: $1) }
            }
            .listStyle(.plain)
            .navigationTitle("Queue")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { EditButton() }
                ToolbarItem(placement: .topBarTrailing) { Button("Done") { dismiss() } }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
