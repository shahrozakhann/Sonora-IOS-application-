import AVFoundation
import MediaPlayer
import Observation
import SwiftUI
import UIKit

enum RepeatMode: Sendable { case off, all, one }

/// The app's single player: queue, transport, background audio, lock screen, SponsorBlock and radio.
@MainActor
@Observable
final class PlayerModel {
    private(set) var queue: [Track] = []
    private(set) var index: Int = -1
    private(set) var isPlaying = false
    private(set) var isLoading = false
    private(set) var loadProgress: Double = 0
    private(set) var position: Double = 0
    private(set) var duration: Double = 0
    private(set) var streamInfo: StreamInfo?
    private(set) var sourceFormat: String?
    private(set) var outputFormat: String?
    private(set) var segments: [SponsorBlock.Segment] = []
    private(set) var shuffle = false
    /// The current track is playing with picture (AVPlayer) instead of through the audio engine.
    private(set) var isVideo = false
    /// How the video is being streamed, e.g. "HLS adaptive" or "720p H.264 + AAC".
    private(set) var videoSource: String?
    var repeatMode: RepeatMode = .off
    var speed: Float = 1 {
        didSet {
            engine.rate = speed
            if isVideo, isPlaying { video.play(rate: speed) }
            updateNowPlaying()
        }
    }
    var showNowPlaying = false
    var message: String?

    var current: Track? { queue.indices.contains(index) ? queue[index] : nil }
    var upNextCount: Int { max(0, queue.count - index - 1) }

    @ObservationIgnored private let engine: AudioEngine
    @ObservationIgnored private let video: VideoEngine
    /// The AVPlayer that video mode renders into.
    var videoPlayer: AVPlayer { video.player }
    @ObservationIgnored private let settings: AppSettings
    @ObservationIgnored private let library: LibraryStore
    @ObservationIgnored private let eq: EQSettings
    @ObservationIgnored private var loadTask: Task<Void, Never>?
    @ObservationIgnored private var playWhenLoaded = false
    @ObservationIgnored private var skippedSegments = Set<Double>()
    @ObservationIgnored private var consecutiveFailures = 0
    @ObservationIgnored private var artwork: (id: String, art: MPMediaItemArtwork)?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init() {
        engine = AudioEngine()
        video = VideoEngine()
        settings = AppSettings.shared
        library = LibraryStore.shared
        eq = EQSettings.shared
        configureSession()
        engine.apply(eq)
        eq.onChange = { [weak self] in
            guard let self else { return }
            self.engine.apply(self.eq)
        }
        engine.onFinished = { [weak self] in self?.trackFinished() }
        video.onFinished = { [weak self] in self?.trackFinished() }
        setupRemoteCommands()
        observeSystemEvents()
        startTicker()
    }

    // MARK: - Queue

    func play(_ tracks: [Track], startAt start: Int = 0) {
        guard tracks.indices.contains(start) else { return }
        queue = tracks
        index = start
        if shuffle { shuffleUpcoming() }
        consecutiveFailures = 0
        load(autoplay: true)
    }

    func playShuffled(_ tracks: [Track]) {
        guard !tracks.isEmpty else { return }
        play(tracks.shuffled())
    }

    /// Plays one track with picture.
    func playVideo(_ track: Track) {
        queue = [track]
        index = 0
        consecutiveFailures = 0
        loadVideo(track, startAt: 0, autoplay: true)
    }

    /// Switches the current track between audio and video, keeping the position.
    func setVideoMode(_ on: Bool) {
        guard let track = current, on != isVideo else { return }
        let at = isVideo ? video.currentTime : (engine.file != nil ? engine.currentTime : position)
        let wasPlaying = isPlaying || playWhenLoaded
        if on {
            engine.pause()
            loadVideo(track, startAt: at, autoplay: wasPlaying)
        } else {
            load(autoplay: wasPlaying, startAt: at)
        }
    }

    func playNext(_ track: Track) {
        if current == nil { play([track]); return }
        queue.insert(track, at: index + 1)
        message = "Playing next: \(track.title)"
        prefetchNext()
    }

    func addToQueue(_ track: Track) {
        if current == nil { play([track]); return }
        queue.append(track)
        message = "Added to queue"
    }

    func skip(to i: Int) {
        guard queue.indices.contains(i) else { return }
        index = i
        load(autoplay: true)
    }

    func removeFromQueue(at offsets: IndexSet) {
        guard !offsets.contains(index) else { return } // keep the playing track
        let before = offsets.filter { $0 < index }.count
        queue.remove(atOffsets: offsets)
        index -= before
    }

    func moveInQueue(from source: IndexSet, to destination: Int) {
        var order = Array(queue.indices)
        order.move(fromOffsets: source, toOffset: destination)
        queue = order.map { queue[$0] }
        index = order.firstIndex(of: index) ?? index
    }

    func toggleShuffle() {
        shuffle.toggle()
        if shuffle { shuffleUpcoming() }
    }

    func cycleRepeat() {
        switch repeatMode {
        case .off: repeatMode = .all
        case .all: repeatMode = .one
        case .one: repeatMode = .off
        }
    }

    private func shuffleUpcoming() {
        guard index + 1 < queue.count else { return }
        queue[(index + 1)...].shuffle()
    }

    // MARK: - Transport

    func togglePlayPause() { isPlaying ? pause() : resume() }

    func resume() {
        guard current != nil else { return }
        if isLoading { playWhenLoaded = true; return }
        if isVideo {
            guard video.hasItem else { loadVideo(current!, startAt: position, autoplay: true); return }
            if duration > 0, position >= duration - 0.5 { video.seek(to: 0) }
            try? AVAudioSession.sharedInstance().setActive(true)
            video.play(rate: speed)
            isPlaying = true
            updateNowPlaying()
            return
        }
        if engine.file == nil { load(autoplay: true); return }
        if duration > 0, position >= duration - 0.25 { engine.seek(to: 0) }
        do {
            try AVAudioSession.sharedInstance().setActive(true)
            try engine.play()
            isPlaying = true
        } catch {
            message = "Audio output error: \(error.localizedDescription)"
        }
        updateNowPlaying()
    }

    func pause() {
        playWhenLoaded = false
        if isVideo {
            video.pause()
            position = video.currentTime
        } else {
            engine.pause()
            position = engine.currentTime
        }
        isPlaying = false
        updateNowPlaying()
    }

    func next() {
        if index + 1 < queue.count {
            index += 1
            load(autoplay: true)
        } else if repeatMode == .all, !queue.isEmpty {
            index = 0
            load(autoplay: true)
        } else {
            engine.stop()
            video.pause()
            isPlaying = false
            position = duration
            updateNowPlaying()
        }
    }

    func previous() {
        if position > 3 || index == 0 { seek(to: 0) } else { index -= 1; load(autoplay: true) }
    }

    func seek(to seconds: Double) {
        let t = min(max(0, seconds), duration)
        if isVideo { video.seek(to: t) } else { engine.seek(to: t) }
        position = t
        skippedSegments = skippedSegments.filter { $0 < t } // allow re-skipping segments ahead
        updateNowPlaying()
    }

    func toggleFavorite() {
        if let t = current { library.toggleFavorite(t) }
    }

    /// Plays a YouTube / YouTube Music link (from the clipboard, search field or a sonora:// URL).
    func playFromLink(_ text: String) {
        // A shared playlist opens the import sheet instead of playing one song.
        if let shared = PlaylistShare.parse(text) { Sheets.shared.importPlaylist = shared; return }
        guard let id = YouTubeLink.videoID(in: text) else { message = SonoraError.notAYouTubeLink.localizedDescription; return }
        message = "Loading…"
        Task {
            let radio = (try? await InnerTube.radio(for: id)) ?? []
            let seed = radio.first { $0.id == id }
                ?? Track(id: id, title: "YouTube audio", artist: "", durationSec: 0,
                         thumbnailURL: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"))
            play([seed] + radio.filter { $0.id != id })
            message = nil
        }
    }

    // MARK: - Loading

    private func load(autoplay: Bool, startAt: Double = 0) {
        loadTask?.cancel()
        guard let track = current else { return }
        if isVideo { video.stop(); isVideo = false; videoSource = nil }
        engine.stop()
        isPlaying = false
        isLoading = true
        playWhenLoaded = autoplay
        loadProgress = 0
        position = startAt
        duration = Double(track.durationSec)
        if startAt == 0 { segments = [] }
        skippedSegments = []
        streamInfo = nil
        sourceFormat = nil
        updateNowPlaying()
        loadArtwork(for: track)

        let quality = settings.quality, remote = settings.remoteFallback
        // The player lives for the whole app, so tasks capture it strongly.
        loadTask = Task {
            do {
                let audio = try await AudioCache.shared.audio(for: track.id, quality: quality, allowRemote: remote) { p in
                    Task { @MainActor in
                        if self.current?.id == track.id { self.loadProgress = p }
                    }
                }
                guard !Task.isCancelled, self.current?.id == track.id else { return }
                try self.engine.load(url: audio.fileURL)
                if startAt > 0 { self.engine.seek(to: startAt) }
                if self.settings.matchSampleRate, let rate = self.engine.file?.fileFormat.sampleRate {
                    try? AVAudioSession.sharedInstance().setPreferredSampleRate(rate)
                }
                self.streamInfo = audio.info
                self.duration = self.engine.duration
                self.sourceFormat = self.engine.sourceDescription
                self.isLoading = false
                self.consecutiveFailures = 0
                if self.playWhenLoaded { self.resume() } else { self.updateNowPlaying() }
                self.refreshOutputFormat()
                self.library.addToHistory(track)
                self.afterLoad(track)
            } catch {
                guard !Task.isCancelled, self.current?.id == track.id else { return }
                self.isLoading = false
                self.consecutiveFailures += 1
                self.message = "Couldn't play “\(track.title)”: \(error.localizedDescription)"
                if self.consecutiveFailures < 3, self.index + 1 < self.queue.count { self.next() }
            }
        }
    }

    /// Loads the current track with picture: HLS first, then merged H.264 + AAC, then the combined stream.
    private func loadVideo(_ track: Track, startAt: Double, autoplay: Bool) {
        loadTask?.cancel()
        engine.stop()
        video.stop()
        isVideo = true
        videoSource = nil
        isPlaying = false
        isLoading = true
        playWhenLoaded = autoplay
        loadProgress = 0
        position = startAt
        duration = Double(track.durationSec)
        if startAt == 0 { segments = [] }
        skippedSegments = []
        updateNowPlaying()
        loadArtwork(for: track)

        let maxHeight = settings.videoQuality.rawValue, remote = settings.remoteFallback
        loadTask = Task {
            do {
                let sources = try await VideoStreamService.sources(videoID: track.id, maxHeight: maxHeight, allowRemote: remote)
                var lastError: Error = SonoraError.noVideoStream
                for source in sources {
                    guard !Task.isCancelled, self.current?.id == track.id, self.isVideo else { return }
                    do {
                        let item = try await VideoStreamService.makeItem(source, maxHeight: maxHeight)
                        self.video.replace(with: item)
                        guard await self.video.waitUntilReady(timeout: 20) else {
                            lastError = SonoraError.videoFailed(self.video.errorDescription)
                            continue
                        }
                    } catch {
                        lastError = error
                        continue
                    }
                    guard !Task.isCancelled, self.current?.id == track.id, self.isVideo else { return }
                    if startAt > 1 { self.video.seek(to: startAt) }
                    self.videoSource = source.label
                    self.duration = self.video.duration ?? self.duration
                    self.isLoading = false
                    self.consecutiveFailures = 0
                    if self.playWhenLoaded { self.resume() } else { self.updateNowPlaying() }
                    self.library.addToHistory(track)
                    self.afterLoad(track)
                    return
                }
                throw lastError
            } catch {
                guard !Task.isCancelled, self.current?.id == track.id else { return }
                // Fall back to audio so the music keeps going.
                self.message = "Video unavailable (\(error.localizedDescription)). Playing audio."
                self.load(autoplay: self.playWhenLoaded, startAt: startAt)
            }
        }
    }

    private func afterLoad(_ track: Track) {
        if settings.sponsorBlock {
            Task {
                let segs = await SponsorBlock.segments(for: track.id)
                if self.current?.id == track.id { self.segments = segs }
            }
        }
        prefetchNext()
        fillRadioIfNeeded(seed: track)
    }

    private func prefetchNext() {
        guard index + 1 < queue.count else { return }
        let id = queue[index + 1].id, quality = settings.quality, remote = settings.remoteFallback
        Task { await AudioCache.shared.prefetch(id, quality: quality, allowRemote: remote) }
    }

    /// When the last queued track starts, append YouTube Music radio for it.
    private func fillRadioIfNeeded(seed: Track) {
        guard settings.autoplayRelated, repeatMode == .off, index == queue.count - 1 else { return }
        Task {
            let related = (try? await InnerTube.radio(for: seed.id)) ?? []
            guard self.current?.id == seed.id else { return }
            let queued = Set(self.queue.map(\.id))
            let recent = Set(self.library.history.prefix(30).map(\.id))
            var fresh = related.filter { !queued.contains($0.id) && !recent.contains($0.id) }
            if fresh.isEmpty { fresh = related.filter { !queued.contains($0.id) } }
            self.queue.append(contentsOf: fresh.prefix(15))
            self.prefetchNext()
        }
    }

    private func trackFinished() {
        if repeatMode == .one {
            if isVideo {
                video.seek(to: 0)
                video.play(rate: speed)
            } else {
                engine.seek(to: 0)
                try? engine.play()
            }
        } else {
            next()
        }
    }

    // MARK: - Ticker (seek bar + SponsorBlock)

    private func startTicker() {
        Task {
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(250))
                self.tick()
            }
        }
    }

    private func tick() {
        if isVideo, !isLoading {
            // The native video controls can play/pause directly; follow them.
            let playing = video.isPlaying
            if playing != isPlaying { isPlaying = playing; updateNowPlaying() }
        }
        guard isPlaying else { return }
        position = isVideo ? video.currentTime : engine.currentTime
        guard settings.sponsorBlock,
              let seg = segments.first(where: { position >= $0.start && position < $0.end - 0.3 }),
              !skippedSegments.contains(seg.start) else { return }
        skippedSegments.insert(seg.start)
        if isVideo { video.seek(to: seg.end) } else { engine.seek(to: seg.end) }
        position = seg.end
        message = "Skipped \(seg.label)"
        updateNowPlaying()
    }

    // MARK: - Audio session, interruptions, routes

    private func configureSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .default, policy: .longFormAudio, options: [])
        try? session.setActive(true)
        refreshOutputFormat()
    }

    private func refreshOutputFormat() {
        let s = AVAudioSession.sharedInstance()
        let port = s.currentRoute.outputs.first?.portName ?? "Speaker"
        let rate = String(format: "%.1f", s.sampleRate / 1000)
        outputFormat = "\(rate) kHz · \(s.outputNumberOfChannels) ch · \(port)"
    }

    private func observeSystemEvents() {
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  let type = AVAudioSession.InterruptionType(rawValue: raw) else { return }
            let optionsRaw = note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0
            let shouldResume = AVAudioSession.InterruptionOptions(rawValue: optionsRaw).contains(.shouldResume)
            guard let self else { return }
            Task { @MainActor in
                if type == .began, self.isPlaying {
                    self.pause()
                    self.playWhenLoaded = true // remember to resume
                } else if type == .ended, shouldResume, self.playWhenLoaded {
                    self.resume()
                }
            }
        })
        observers.append(center.addObserver(forName: AVAudioSession.routeChangeNotification, object: nil, queue: .main) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt ?? 0
            let reason = AVAudioSession.RouteChangeReason(rawValue: raw)
            guard let self else { return }
            Task { @MainActor in
                if reason == .oldDeviceUnavailable, self.isPlaying { self.pause() } // headphones unplugged
                self.refreshOutputFormat()
            }
        })
        observers.append(center.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine.engine, queue: .main) { [weak self] _ in
            guard let self else { return }
            Task { @MainActor in
                guard !self.isVideo else { return }
                self.engine.recover(at: self.position, resume: self.isPlaying)
                self.refreshOutputFormat()
            }
        })
    }

    // MARK: - Lock screen / Control Center

    private func setupRemoteCommands() {
        let c = MPRemoteCommandCenter.shared()
        // Handlers run on the main thread; hop explicitly so the compiler knows.
        func on(_ command: MPRemoteCommand, _ action: @escaping @MainActor @Sendable (PlayerModel) -> Void) {
            command.addTarget { [weak self] _ in
                guard let self else { return .commandFailed }
                Task { @MainActor in action(self) }
                return .success
            }
        }
        on(c.playCommand) { $0.resume() }
        on(c.pauseCommand) { $0.pause() }
        on(c.togglePlayPauseCommand) { $0.togglePlayPause() }
        on(c.nextTrackCommand) { $0.next() }
        on(c.previousTrackCommand) { $0.previous() }
        c.changePlaybackPositionCommand.addTarget { [weak self] event in
            guard let self, let e = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let t = e.positionTime
            Task { @MainActor in self.seek(to: t) }
            return .success
        }
    }

    private func updateNowPlaying() {
        guard let t = current else {
            MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: t.title,
            MPMediaItemPropertyArtist: t.artist,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: position,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(speed) : 0.0,
            MPNowPlayingInfoPropertyDefaultPlaybackRate: 1.0,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue,
        ]
        if let artwork, artwork.id == t.id { info[MPMediaItemPropertyArtwork] = artwork.art }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private func loadArtwork(for track: Track) {
        guard let url = track.thumbnailURL, artwork?.id != track.id else { return }
        Task {
            guard let result = try? await URLSession.shared.data(from: url),
                  let image = UIImage(data: result.0) else { return }
            let art = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            guard self.current?.id == track.id else { return }
            self.artwork = (track.id, art)
            self.updateNowPlaying()
        }
    }
}
